/*
  WasherBug live machine state feed (simulated).
  Kept in its own module so a real Wi-Fi / WebSocket / HTTP feed from the
  16 Arduino Nano 33 IoT WasherBug nodes can replace it without changing app.js.
*/

const ROOM_LAYOUT = [
  { floor: 1, wings: [{ id: 'west', label: 'West' }] },
  { floor: 2, wings: [{ id: 'east', label: 'East' }, { id: 'west', label: 'West' }] },
  { floor: 3, wings: [{ id: 'east', label: 'East' }, { id: 'west', label: 'West' }] },
  { floor: 4, wings: [{ id: 'east', label: 'East' }, { id: 'west', label: 'West' }] },
  { floor: 5, wings: [{ id: 'east', label: 'East' }] },
];

const STACKS = ['A', 'B'];
const NUDGE_COOLDOWN_MS = 10 * 60 * 1000;
const MINUTE_MS = 60 * 1000;

/*
  Late-afternoon seed across 8 rooms (16 stacks / nodes, 32 machines):
    - Floor 1: West only; Floor 5: East only; Floors 2–4: East and West
    - 12 free (37.5%): 6 washers, 6 dryers
    - 11 running (34.4%): 6 washers, 5 dryers (never two running in the same stack)
    - 7 done (21.9%): 3 loads waiting over 30 min (42, 34, 31 min)
    - 2 offline (6.25%): 1 node (Floor 1 West Stack B) silent for 9 min
*/
const SEED_MAP = {
  '1-west': {
    A: { dryer: { status: 'running', elapsedMin: 31, durationMin: 52 }, washer: { status: 'free' } },
    B: { offlineMin: 9, dryer: { status: 'offline', elapsedMin: 9 }, washer: { status: 'offline', elapsedMin: 9 } },
  },
  '2-east': {
    A: { dryer: { status: 'running', elapsedMin: 12, durationMin: 48 }, washer: { status: 'done', elapsedMin: 7 } },
    B: { dryer: { status: 'free' }, washer: { status: 'running', elapsedMin: 29, durationMin: 38 } },
  },
  '2-west': {
    A: { dryer: { status: 'done', elapsedMin: 19 }, washer: { status: 'running', elapsedMin: 16, durationMin: 35 } },
    B: { dryer: { status: 'free' }, washer: { status: 'running', elapsedMin: 6, durationMin: 34 } },
  },
  '3-east': {
    A: { dryer: { status: 'running', elapsedMin: 41, durationMin: 55 }, washer: { status: 'free' } },
    B: { dryer: { status: 'free' }, washer: { status: 'done', elapsedMin: 11 } },
  },
  '3-west': {
    A: { dryer: { status: 'free' }, washer: { status: 'done', elapsedMin: 42 } },
    B: { dryer: { status: 'running', elapsedMin: 17, durationMin: 50 }, washer: { status: 'free' } },
  },
  '4-east': {
    A: { dryer: { status: 'done', elapsedMin: 34 }, washer: { status: 'free' } },
    B: { dryer: { status: 'running', elapsedMin: 22, durationMin: 54 }, washer: { status: 'free' } },
  },
  '4-west': {
    A: { dryer: { status: 'free' }, washer: { status: 'running', elapsedMin: 25, durationMin: 35 } },
    B: { dryer: { status: 'done', elapsedMin: 5 }, washer: { status: 'running', elapsedMin: 19, durationMin: 36 } },
  },
  '5-east': {
    A: { dryer: { status: 'free' }, washer: { status: 'running', elapsedMin: 14, durationMin: 32 } },
    B: { dryer: { status: 'done', elapsedMin: 31 }, washer: { status: 'free' } },
  },
};

export function getWingsForFloor(floorNum) {
  const entry = ROOM_LAYOUT.find((f) => f.floor === Number(floorNum));
  return entry ? entry.wings.map((w) => w.id) : [];
}

function randomInt(min, max) {
  return Math.floor(Math.random() * (max - min + 1)) + min;
}

export function createLaundryFeed() {
  let timeOffsetMs = 0;
  let rooms = [];
  let machineById = new Map();
  let roomById = new Map();
  let lastAutoCheckMs = 0;
  let tickTimer = null;
  const listeners = new Set();

  function simNow() {
    return Date.now() + timeOffsetMs;
  }

  function emit(event) {
    listeners.forEach((fn) => {
      try {
        fn(event);
      } catch (_err) {
        // Isolate subscriber errors.
      }
    });
  }

  function buildSeed() {
    const now = simNow();
    rooms = [];
    machineById = new Map();
    roomById = new Map();

    let roomIndex = 0;
    for (const floorEntry of ROOM_LAYOUT) {
      const floor = floorEntry.floor;
      for (const wing of floorEntry.wings) {
        const roomId = `${floor}-${wing.id}`;
        const roomSeed = SEED_MAP[roomId];
        const room = {
          id: roomId,
          floor,
          wing: wing.id,
          wingLabel: wing.label,
          label: `Floor ${floor} · ${wing.label}`,
          shortLabel: `Floor ${floor} ${wing.label}`,
          heartbeatOffsetSec: roomIndex % 3,
          stacks: [],
        };

        for (const stackCode of STACKS) {
          const stackSeed = roomSeed[stackCode];
          const nodeId = `F${floor}${wing.label[0]}-${stackCode}`;
          const stack = {
            code: stackCode,
            label: `Stack ${stackCode}`,
            nodeId,
            roomId,
            offline: Boolean(stackSeed.offlineMin),
            machines: [],
          };

          // Dryer sits on top, washer on bottom.
          for (const type of ['dryer', 'washer']) {
            const mSeed = stackSeed[type];
            const id = `${roomId}-${type}-${stackCode.toLowerCase()}`;
            const typeLabel = type === 'washer' ? 'Washer' : 'Dryer';
            const elapsedMs = (mSeed.elapsedMin || 0) * MINUTE_MS;
            const machine = {
              id,
              roomId,
              floor,
              wing: wing.id,
              wingLabel: wing.label,
              roomLabel: room.label,
              roomShortLabel: room.shortLabel,
              stackCode,
              stackLabel: stack.label,
              nodeId,
              type,
              name: `${typeLabel} ${stackCode}`,
              status: mSeed.status,
              stateStartedAtMs: now - elapsedMs,
              cycleDurationMin: mSeed.durationMin || (type === 'washer' ? 35 : 52),
              claimedByYou: false,
              claimedPhone: null,
              nudgeCooldownUntilMs: null,
              lastNudgedAtMs: null,
              nudgeCount: 0,
            };
            stack.machines.push(machine);
            machineById.set(id, machine);
          }

          room.stacks.push(stack);
        }

        rooms.push(room);
        roomById.set(roomId, room);
        roomIndex += 1;
      }
    }

    lastAutoCheckMs = now;
  }

  function getStackMate(machine) {
    const room = roomById.get(machine.roomId);
    if (!room) return null;
    const stack = room.stacks.find((s) => s.code === machine.stackCode);
    if (!stack) return null;
    return stack.machines.find((m) => m.id !== machine.id) || null;
  }

  function getElapsedMinutes(machine, now = simNow()) {
    if (machine.status === 'free') return 0;
    return Math.max(0, Math.floor((now - machine.stateStartedAtMs) / MINUTE_MS));
  }

  function getNudgeCooldownRemainingMin(machine, now = simNow()) {
    if (!machine.nudgeCooldownUntilMs) return 0;
    const remMs = machine.nudgeCooldownUntilMs - now;
    if (remMs <= 0) return 0;
    return Math.ceil(remMs / MINUTE_MS);
  }

  function getRoomFreshnessSec(room, now = simNow()) {
    const totalSec = Math.floor(now / 1000);
    return ((totalSec + room.heartbeatOffsetSec) % 3) + 1;
  }

  function transitionToDone(machine, whenMs) {
    machine.status = 'done';
    machine.stateStartedAtMs = whenMs;
    machine.nudgeCooldownUntilMs = null;
    machine.lastNudgedAtMs = null;
    if (machine.claimedByYou) {
      emit({ type: 'claimed-done', machine: snapshotMachine(machine) });
    }
  }

  function evaluateTransitions() {
    const now = simNow();
    let changed = false;

    for (const machine of machineById.values()) {
      if (machine.status === 'running') {
        const endAtMs = machine.stateStartedAtMs + machine.cycleDurationMin * MINUTE_MS;
        if (now >= endAtMs) {
          transitionToDone(machine, endAtMs);
          changed = true;
        }
      }
      if (machine.nudgeCooldownUntilMs && now >= machine.nudgeCooldownUntilMs) {
        machine.nudgeCooldownUntilMs = null;
        changed = true;
      }
    }

    if (now - lastAutoCheckMs >= 2 * MINUTE_MS) {
      const steps = Math.min(4, Math.floor((now - lastAutoCheckMs) / (2 * MINUTE_MS)));
      lastAutoCheckMs = now;

      for (let i = 0; i < steps; i += 1) {
        const pickupCandidates = [];
        for (const m of machineById.values()) {
          if (m.status === 'done' && !m.claimedByYou && m.id !== '4-east-dryer-a') {
            const elapsed = getElapsedMinutes(m, now);
            if (elapsed >= 52) {
              pickupCandidates.push(m);
            }
          }
        }
        if (pickupCandidates.length > 0 && Math.random() < 0.35) {
          const picked = pickupCandidates[randomInt(0, pickupCandidates.length - 1)];
          picked.status = 'free';
          picked.stateStartedAtMs = now;
          picked.nudgeCooldownUntilMs = null;
          changed = true;
        }

        const startCandidates = [];
        for (const m of machineById.values()) {
          if (m.status === 'free' && m.id !== '4-east-washer-a') {
            const mate = getStackMate(m);
            if (!mate || (mate.status !== 'running' && mate.status !== 'offline')) {
              startCandidates.push(m);
            }
          }
        }
        const runningCount = [...machineById.values()].filter((m) => m.status === 'running').length;
        if (startCandidates.length > 0 && runningCount < 13 && Math.random() < 0.22) {
          const chosen = startCandidates[randomInt(0, startCandidates.length - 1)];
          chosen.status = 'running';
          chosen.stateStartedAtMs = now;
          chosen.cycleDurationMin = chosen.type === 'washer' ? randomInt(30, 40) : randomInt(45, 60);
          chosen.claimedByYou = false;
          changed = true;
        }
      }
    }

    return changed;
  }

  function snapshotMachine(machine, now = simNow()) {
    const mate = getStackMate(machine);
    const cooldownMin = getNudgeCooldownRemainingMin(machine, now);
    return {
      ...machine,
      elapsedMin: getElapsedMinutes(machine, now),
      nudgeCooldownMin: cooldownMin,
      canNudge: machine.status === 'done' && !machine.claimedByYou && cooldownMin === 0,
      stackMate: mate
        ? {
            id: mate.id,
            name: mate.name,
            type: mate.type,
            status: mate.status,
            elapsedMin: getElapsedMinutes(mate, now),
          }
        : null,
    };
  }

  function snapshotRoom(room, now = simNow()) {
    let freeWashers = 0;
    let freeDryers = 0;
    let runningCount = 0;
    let doneCount = 0;
    let longDoneCount = 0;
    let offlineStacks = 0;

    const stacks = room.stacks.map((stack) => {
      if (stack.offline) offlineStacks += 1;
      const machines = stack.machines.map((m) => {
        const snap = snapshotMachine(m, now);
        if (snap.status === 'free') {
          if (snap.type === 'washer') freeWashers += 1;
          else freeDryers += 1;
        } else if (snap.status === 'running') {
          runningCount += 1;
        } else if (snap.status === 'done') {
          doneCount += 1;
          if (snap.elapsedMin >= 30) longDoneCount += 1;
        }
        return snap;
      });
      return {
        ...stack,
        machines,
      };
    });

    return {
      ...room,
      freshnessSec: getRoomFreshnessSec(room, now),
      freeWashers,
      freeDryers,
      runningCount,
      doneCount,
      longDoneCount,
      offlineStacks,
      stacks,
    };
  }

  function getSnapshot() {
    const now = simNow();
    const roomSnaps = rooms.map((r) => snapshotRoom(r, now));
    let freeWashers = 0;
    let freeDryers = 0;
    let runningCount = 0;
    let doneCount = 0;
    let offlineNodes = 0;
    const claimed = [];

    for (const r of roomSnaps) {
      freeWashers += r.freeWashers;
      freeDryers += r.freeDryers;
      runningCount += r.runningCount;
      doneCount += r.doneCount;
      offlineNodes += r.offlineStacks;
      for (const s of r.stacks) {
        for (const m of s.machines) {
          if (m.claimedByYou) claimed.push(m);
        }
      }
    }

    return {
      now,
      summary: {
        freeWashers,
        freeDryers,
        runningCount,
        doneCount,
        offlineNodes,
        totalMachines: machineById.size,
      },
      rooms: roomSnaps,
      claimed,
    };
  }

  function getRoom(roomId) {
    const room = roomById.get(roomId);
    return room ? snapshotRoom(room) : null;
  }

  function getMachine(machineId) {
    const machine = machineById.get(machineId);
    return machine ? snapshotMachine(machine) : null;
  }

  function claimAndStart(machineId, phone) {
    const machine = machineById.get(machineId);
    if (!machine || machine.status !== 'free') {
      return { ok: false, error: 'This machine is not free right now.' };
    }
    const mate = getStackMate(machine);
    if (mate && mate.status === 'running') {
      return {
        ok: false,
        error: `${mate.name} in ${machine.stackLabel} is running right now. One WasherBug node monitors each stack at a time.`,
      };
    }
    const now = simNow();
    machine.status = 'running';
    machine.stateStartedAtMs = now;
    machine.cycleDurationMin = machine.type === 'washer' ? randomInt(32, 38) : randomInt(46, 56);
    machine.claimedByYou = true;
    machine.claimedPhone = phone;
    machine.nudgeCooldownUntilMs = null;
    machine.lastNudgedAtMs = null;
    emit({ type: 'update' });
    return { ok: true, machine: snapshotMachine(machine, now) };
  }

  function claimRunning(machineId, phone) {
    const machine = machineById.get(machineId);
    if (!machine || machine.status !== 'running') {
      return { ok: false, error: 'This machine is not running right now.' };
    }
    machine.claimedByYou = true;
    machine.claimedPhone = phone;
    emit({ type: 'update' });
    return { ok: true, machine: snapshotMachine(machine) };
  }

  function cancelClaim(machineId) {
    const machine = machineById.get(machineId);
    if (!machine) return { ok: false };
    machine.claimedByYou = false;
    machine.claimedPhone = null;
    emit({ type: 'update' });
    return { ok: true };
  }

  function markPickedUp(machineId) {
    const machine = machineById.get(machineId);
    if (!machine || machine.status !== 'done') return { ok: false };
    const now = simNow();
    machine.status = 'free';
    machine.stateStartedAtMs = now;
    machine.claimedByYou = false;
    machine.claimedPhone = null;
    machine.nudgeCooldownUntilMs = null;
    machine.lastNudgedAtMs = null;
    emit({ type: 'update' });
    return { ok: true };
  }

  function nudgeOwner(machineId) {
    const machine = machineById.get(machineId);
    if (!machine || machine.status !== 'done' || machine.claimedByYou) {
      return { ok: false, error: 'This machine cannot be nudged right now.' };
    }
    const now = simNow();
    const rem = getNudgeCooldownRemainingMin(machine, now);
    if (rem > 0) {
      return { ok: false, cooldownMin: rem };
    }
    machine.nudgeCooldownUntilMs = now + NUDGE_COOLDOWN_MS;
    machine.lastNudgedAtMs = now;
    machine.nudgeCount += 1;
    emit({ type: 'update' });
    return { ok: true, cooldownMin: 10, machine: snapshotMachine(machine, now) };
  }

  // Hidden recording helpers
  function advanceTimeMinutes(minutes) {
    timeOffsetMs += minutes * MINUTE_MS;
    evaluateTransitions();
    emit({ type: 'update' });
  }

  function forceFinishMachine(machineId) {
    const machine = machineById.get(machineId);
    if (!machine || machine.status !== 'running') return false;
    transitionToDone(machine, simNow());
    emit({ type: 'update' });
    return true;
  }

  function reset() {
    timeOffsetMs = 0;
    buildSeed();
    emit({ type: 'reset' });
    emit({ type: 'update' });
  }

  function subscribe(fn) {
    listeners.add(fn);
    return () => listeners.delete(fn);
  }

  function start() {
    if (tickTimer) return;
    tickTimer = window.setInterval(() => {
      evaluateTransitions();
      emit({ type: 'tick' });
    }, 1000);
  }

  buildSeed();
  start();

  return {
    getSnapshot,
    getRoom,
    getMachine,
    claimAndStart,
    claimRunning,
    cancelClaim,
    markPickedUp,
    nudgeOwner,
    advanceTimeMinutes,
    forceFinishMachine,
    reset,
    subscribe,
  };
}
