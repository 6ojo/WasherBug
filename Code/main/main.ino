// laundry status sensor (egr 186 gore project), v2: three labels
// one node on the side of a washer/dryer stack reports idle, washing, or drying.
// ASSUMPTIONS TO VERIFY: board is an arduino nano 33 iot (arduino:samd:nano_33_iot)
// and the onboard lsm6ds3 imu works with the Arduino_LSM6DS3 library (about 104 hz, reads in g).
// no eeprom on this board, so calibration is lost on reset. use the N command to
// print the profiles as C lines and paste them into profiles[] below as defaults.
//
// changes from v1 (ga5):
// - five cycle labels (idle, wash, rinse, spin, drying) became three: idle, washing, drying.
//   wash, rinse, and spin are still recorded as separate profiles, but all count as washing.
//   averaging them into one washing profile would not work (issue #9).
// - each calibration adds a new profile slot instead of overwriting the last one (issue #5).
// - idle by rejection radius: a reading far from every running profile is idle,
//   instead of being forced into the nearest cycle (issue #7).
// - bump guard: a 3 s group with any very loud window (door slam, someone moving the
//   board) is skipped instead of classified (issue #6, option b).
// - debounce: the reported label only changes when it wins 2 of the last 3 checks.
// - one running/done timer for the washer and one for the dryer.
//
// KNOWN LIMITATION: the node reports one label at a time, so it cannot say "both running".
// if the dryer starts while the washer runs, the label will likely switch to drying,
// and the washer's done timer starts early. see GA6/both-running-limitation.md.
//
// Code/tools/replay.py runs the same classifier on saved logs. keep the two in step.
#include <Arduino_LSM6DS3.h>

// constants
const char FIRMWARE_VERSION[] = "gore-vib v2";
const unsigned long WINDOW_MS = 1000;  // one feature window
const int CAL_WINDOWS = 30;            // 30 windows = 30 s per calibration
const int CAL_PROGRESS_EVERY = 5;      // print progress every 5 windows
const int CLASSIFY_EVERY = 3;          // classify every 3 windows = 3 s
const int DONE_HOLD_S = 120;           // not active this long = done. must exceed the longest mid-cycle pause seen in calibration
const int RUN_CONFIRM_S = 10;          // active this long = running. stops one bump from counting
const int MAX_SAMPLES = 150;           // buffer per axis per window (sensor gives about 104 per 1 s)
const bool PRINT_DATA = true;          // machine-readable DATA and CLASS lines for the serial log

// classifier settings. tune on calibration data with Code/tools/replay.py,
// then freeze before scored trials.
const float IDLE_RADIUS_MG = 15.0;  // farther than this from the nearest running profile = idle. PLACEHOLDER, tune
const float BUMP_MG = 150.0;        // any window with total above this skips the 3 s group. PLACEHOLDER, tune

// labels
const int IDLE = 0, WASHING = 1, DRYING = 2, NUM_LABELS = 3;
const char* const LABEL_NAME[NUM_LABELS] = { "idle", "washing", "drying" };

// profiles: average per-axis rms vibration in mg plus the label it counts as.
// all zeros = unset slot (skipped). slots fill in order.
struct Profile {
  float x, y, z;
  int label;
};
const int MAX_SLOTS = 10;
Profile profiles[MAX_SLOTS] = {
  // paste lines printed by N here, for example:
  // { 1.16, 4.95, 1.61, WASHING },  // slot 0
};

// one running/done tracker per machine
enum State { ST_IDLE, ST_RUNNING, ST_DONE };
const char* const STATE_NAME[] = { "IDLE", "RUNNING", "DONE" };
struct Machine {
  const char* name;
  int label;                     // the label that means this machine is running
  State state;
  unsigned long inactiveSinceMs;  // when its label first stopped showing (0 = showing now)
  unsigned long activeSinceMs;    // when its label first showed (0 = not showing now)
};
Machine machines[2] = {
  { "WASHER", WASHING, ST_IDLE, 0, 0 },
  { "DRYER", DRYING, ST_IDLE, 0, 0 },
};

// current window. loop() keeps draining the imu so sampling never stops.
float bufX[MAX_SAMPLES], bufY[MAX_SAMPLES], bufZ[MAX_SAMPLES];
int sampleCount = 0;
int overflowCount = 0;
unsigned long windowStartMs = 0;

// last 3 windows' rms (mg) for classification, and whether any was a bump
float histX[CLASSIFY_EVERY], histY[CLASSIFY_EVERY], histZ[CLASSIFY_EVERY];
bool histBump[CLASSIFY_EVERY];
int windowCount = 0;

// last 3 raw labels for the debounce, and the label currently reported
int rawHist[3] = { IDLE, IDLE, IDLE };
int rawCount = 0;
int reportedLabel = IDLE;

// calibration
int calLabel = -1;  // -1 = not calibrating
int calSlot = -1;
int calDone = 0;
float calSumX, calSumY, calSumZ;

bool isSet(int i) { return profiles[i].x + profiles[i].y + profiles[i].z > 0; }

int firstFreeSlot() {
  for (int i = 0; i < MAX_SLOTS; i++)
    if (!isSet(i)) return i;
  return -1;
}

void printMenu() {
  Serial.println(F("I idle (both machines off), W washing, D drying: record a 30 s profile into the next free slot"));
  Serial.println(F("U remove the last profile, N print profiles, H or ? this menu"));
}

void setup() {
  Serial.begin(115200);
  unsigned long t0 = millis();
  while (!Serial && millis() - t0 < 3000) {}  // wait up to 3 s for the usb serial monitor
  Serial.print(F("# firmware version "));
  Serial.println(FIRMWARE_VERSION);
  Serial.print(F("# settings: IDLE_RADIUS_MG "));
  Serial.print(IDLE_RADIUS_MG, 1);
  Serial.print(F(", BUMP_MG "));
  Serial.print(BUMP_MG, 1);
  Serial.print(F(", RUN_CONFIRM_S "));
  Serial.print(RUN_CONFIRM_S);
  Serial.print(F(", DONE_HOLD_S "));
  Serial.println(DONE_HOLD_S);
  Serial.println(F("# DATA: x_mg,y_mg,z_mg,total_mg,samples,washer_state,dryer_state"));
  Serial.println(F("# CLASS: raw_label,reported_label,nearest_dist_mg"));
  if (!IMU.begin()) {
    Serial.println(F("ERROR: imu failed to start"));
    while (true) {}  // halt
  }
  printMenu();
  windowStartMs = millis();
}

// std deviation of one axis over the window, in mg.
// pass 1 finds the mean (gravity + tilt), pass 2 sums squared differences from it.
// (sum and sum-of-squares would lose the ~1 mg signal in float rounding.)
float rmsAfterMean(const float* b, int n) {
  if (n < 2) return 0;
  float mean = 0;
  for (int i = 0; i < n; i++) mean += b[i];
  mean /= n;
  float sumSq = 0;
  for (int i = 0; i < n; i++) {
    float d = b[i] - mean;
    sumSq += d * d;
  }
  return sqrt(sumSq / n) * 1000.0;  // g to mg
}

void readImu() {
  float x, y, z;
  while (IMU.accelerationAvailable()) {
    IMU.readAcceleration(x, y, z);
    if (sampleCount < MAX_SAMPLES) {
      bufX[sampleCount] = x;
      bufY[sampleCount] = y;
      bufZ[sampleCount] = z;
      sampleCount++;
    } else {
      overflowCount++;  // buffer full: ignore sample but count it
    }
  }
}

void setMachineState(Machine& m, State s) {
  m.state = s;
  m.inactiveSinceMs = 0;
  m.activeSinceMs = 0;
  Serial.print(F("*** "));
  Serial.print(m.name);
  Serial.print(F(": "));
  Serial.print(STATE_NAME[s]);
  Serial.print(F(" at "));
  Serial.print(millis() / 1000.0, 1);
  Serial.println(F(" s"));
}

// idle or done -> running after the machine's label shows for RUN_CONFIRM_S straight seconds.
// running -> done after the label has not shown for DONE_HOLD_S straight seconds,
// so a short mid-cycle pause does not count.
// checked every 3 s, so each hold really takes the next multiple of 3 s (10 s -> 12 s).
void updateMachine(Machine& m, int label) {
  bool active = (label == m.label);
  unsigned long now = millis();
  if (m.state == ST_RUNNING) {
    if (active) {
      m.inactiveSinceMs = 0;
    } else {
      if (m.inactiveSinceMs == 0) m.inactiveSinceMs = now;
      if (now - m.inactiveSinceMs >= (unsigned long)DONE_HOLD_S * 1000UL) setMachineState(m, ST_DONE);
    }
  } else {  // ST_IDLE or ST_DONE
    if (active) {
      if (m.activeSinceMs == 0) m.activeSinceMs = now;
      if (now - m.activeSinceMs >= (unsigned long)RUN_CONFIRM_S * 1000UL) setMachineState(m, ST_RUNNING);
    } else {
      m.activeSinceMs = 0;
    }
  }
}

// nearest set profile by euclidean distance in (x, y, z) mg. returns the slot, or -1 if none set.
int nearestSlot(float x, float y, float z, float& bestDist) {
  int best = -1;
  bestDist = 0;
  for (int i = 0; i < MAX_SLOTS; i++) {
    if (!isSet(i)) continue;
    float dx = x - profiles[i].x, dy = y - profiles[i].y, dz = z - profiles[i].z;
    float d = sqrt(dx * dx + dy * dy + dz * dz);
    if (best < 0 || d < bestDist) {
      best = i;
      bestDist = d;
    }
  }
  return best;
}

// label wins if it is at least 2 of the last 3 raw labels. with no majority, keep the old one.
int debounce(int raw) {
  rawHist[rawCount % 3] = raw;
  rawCount++;
  for (int lab = 0; lab < NUM_LABELS; lab++) {
    int votes = 0;
    for (int i = 0; i < 3; i++)
      if (rawHist[i] == lab) votes++;
    if (votes >= 2) return lab;
  }
  return reportedLabel;
}

void classify() {
  for (int i = 0; i < CLASSIFY_EVERY; i++) {
    if (histBump[i]) {
      Serial.println(F("CLASS, bump, skipped"));  // labels and timers stay as they were
      return;
    }
  }
  float x = 0, y = 0, z = 0;
  for (int i = 0; i < CLASSIFY_EVERY; i++) {
    x += histX[i];
    y += histY[i];
    z += histZ[i];
  }
  x /= CLASSIFY_EVERY;
  y /= CLASSIFY_EVERY;
  z /= CLASSIFY_EVERY;
  float dist;
  int best = nearestSlot(x, y, z, dist);
  if (best < 0) {
    Serial.println(F("No profiles set. Calibrate with I, W, D first."));
    return;
  }
  int raw = profiles[best].label;
  if (raw != IDLE && dist > IDLE_RADIUS_MG) raw = IDLE;  // too far from every running profile
  int label = debounce(raw);
  if (label != reportedLabel) {
    Serial.print(F("Now "));
    Serial.println(LABEL_NAME[label]);
  }
  reportedLabel = label;
  if (PRINT_DATA) {
    Serial.print(F("CLASS, "));
    Serial.print(LABEL_NAME[raw]);
    Serial.print(F(", "));
    Serial.print(LABEL_NAME[label]);
    Serial.print(F(", "));
    Serial.println(dist, 1);
  }
  updateMachine(machines[0], label);
  updateMachine(machines[1], label);
}

void resetClassifier() {
  windowCount = 0;  // start classification fresh
  rawCount = 0;
  for (int i = 0; i < 3; i++) rawHist[i] = reportedLabel;
  for (int m = 0; m < 2; m++) {
    machines[m].inactiveSinceMs = 0;
    machines[m].activeSinceMs = 0;
  }
}

void finishCalibration() {
  profiles[calSlot].x = calSumX / CAL_WINDOWS;
  profiles[calSlot].y = calSumY / CAL_WINDOWS;
  profiles[calSlot].z = calSumZ / CAL_WINDOWS;
  profiles[calSlot].label = calLabel;
  Serial.print(F("Saved "));
  Serial.print(LABEL_NAME[calLabel]);
  Serial.print(F(" profile in slot "));
  Serial.print(calSlot);
  Serial.print(F(" (mg): x "));
  Serial.print(profiles[calSlot].x, 2);
  Serial.print(F(", y "));
  Serial.print(profiles[calSlot].y, 2);
  Serial.print(F(", z "));
  Serial.println(profiles[calSlot].z, 2);
  calLabel = -1;
  calSlot = -1;
  resetClassifier();
}

void startCalibration(int label) {
  int slot = firstFreeSlot();
  if (slot < 0) {
    Serial.println(F("All slots full. Use U to remove the last one, or reset."));
    return;
  }
  calLabel = label;
  calSlot = slot;
  calDone = 0;
  calSumX = calSumY = calSumZ = 0;
  sampleCount = 0;  // throw away the partial window so every calibration window is full
  overflowCount = 0;
  windowStartMs = millis();
  Serial.print(F("Calibrating "));
  Serial.print(LABEL_NAME[label]);
  Serial.print(F(" into slot "));
  Serial.print(slot);
  Serial.println(F(" for 30 s. Keep the machines in that state."));
}

void removeLastSlot() {
  for (int i = MAX_SLOTS - 1; i >= 0; i--) {
    if (!isSet(i)) continue;
    Serial.print(F("Removed slot "));
    Serial.print(i);
    Serial.print(F(" ("));
    Serial.print(LABEL_NAME[profiles[i].label]);
    Serial.println(F(")"));
    profiles[i] = { 0, 0, 0, IDLE };
    resetClassifier();
    return;
  }
  Serial.println(F("No profiles to remove."));
}

// called once per 1 s window
void closeWindow() {
  float x = rmsAfterMean(bufX, sampleCount);  // gravity removed by subtracting the mean
  float y = rmsAfterMean(bufY, sampleCount);
  float z = rmsAfterMean(bufZ, sampleCount);
  float total = sqrt(x * x + y * y + z * z);
  if (PRINT_DATA) {
    Serial.print(F("DATA, "));
    Serial.print(x, 2);
    Serial.print(", ");
    Serial.print(y, 2);
    Serial.print(", ");
    Serial.print(z, 2);
    Serial.print(", ");
    Serial.print(total, 2);
    Serial.print(", ");
    Serial.print(sampleCount + overflowCount);
    Serial.print(", ");
    Serial.print(STATE_NAME[machines[0].state]);
    Serial.print(", ");
    Serial.println(STATE_NAME[machines[1].state]);
  }
  if (overflowCount > 0) {
    Serial.print(F("# warning: buffer overflow, ignored samples: "));
    Serial.println(overflowCount);
  }
  sampleCount = 0;
  overflowCount = 0;

  if (calLabel >= 0) {  // calibrating: monitoring is paused
    calSumX += x;
    calSumY += y;
    calSumZ += z;
    calDone++;
    if (calDone % CAL_PROGRESS_EVERY == 0 && calDone < CAL_WINDOWS) {
      Serial.print(F("  calibrating... "));
      Serial.print(calDone);
      Serial.print(F(" / "));
      Serial.print(CAL_WINDOWS);
      Serial.println(F(" s"));
    }
    if (calDone >= CAL_WINDOWS) finishCalibration();
    return;
  }

  int slot = windowCount % CLASSIFY_EVERY;
  histX[slot] = x;
  histY[slot] = y;
  histZ[slot] = z;
  histBump[slot] = (total > BUMP_MG);
  windowCount++;
  if (windowCount % CLASSIFY_EVERY == 0) classify();
}

void printProfiles() {
  int count = 0;
  for (int i = 0; i < MAX_SLOTS; i++) {
    if (!isSet(i)) continue;
    count++;
    Serial.print(F("slot "));
    Serial.print(i);
    Serial.print(F(" "));
    Serial.print(LABEL_NAME[profiles[i].label]);
    Serial.print(F(": x "));
    Serial.print(profiles[i].x, 2);
    Serial.print(F(", y "));
    Serial.print(profiles[i].y, 2);
    Serial.print(F(", z "));
    Serial.println(profiles[i].z, 2);
  }
  if (count == 0) {
    Serial.println(F("No profiles set."));
    return;
  }
  Serial.println(F("// paste these lines into profiles[] to keep them after a reset:"));
  const char* const LABEL_CONST[NUM_LABELS] = { "IDLE", "WASHING", "DRYING" };
  for (int i = 0; i < MAX_SLOTS; i++) {
    if (!isSet(i)) continue;
    Serial.print(F("  { "));
    Serial.print(profiles[i].x, 2);
    Serial.print(F(", "));
    Serial.print(profiles[i].y, 2);
    Serial.print(F(", "));
    Serial.print(profiles[i].z, 2);
    Serial.print(F(", "));
    Serial.print(LABEL_CONST[profiles[i].label]);
    Serial.print(F(" },  // slot "));
    Serial.println(i);
  }
}

void handleCommand(char c) {
  if (c == '\r' || c == '\n' || c == ' ') return;
  c = toupper(c);
  if (c == 'H' || c == '?') { printMenu(); return; }
  if (c == 'N') { printProfiles(); return; }
  if (calLabel >= 0) {
    Serial.println(F("Busy calibrating, wait for it to finish."));
    return;
  }
  if (c == 'I') startCalibration(IDLE);
  else if (c == 'W') startCalibration(WASHING);
  else if (c == 'D') startCalibration(DRYING);
  else if (c == 'U') removeLastSlot();
  else Serial.println(F("Unknown command. H for menu."));
}

void loop() {
  readImu();
  unsigned long now = millis();
  if (now - windowStartMs >= WINDOW_MS) {
    windowStartMs += WINDOW_MS;  // add instead of reset so windows do not drift
    closeWindow();
  }
  while (Serial.available()) handleCommand(Serial.read());  // never blocks
}
