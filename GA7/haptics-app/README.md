# WasherBug Haptics

washerbug haptics is an offline android app that replays recorded washer and dryer traces from the arduino nano 33 iot node on a phone's vibration motor. it was built, installed, and run on a pixel 10 pro with no observed crashes. hands-on evaluation of vibration feel is pending.

## requirements

- android 12 or newer on the phone (min sdk 31).
- android sdk platform 36 and android sdk platform-tools.
- a java 17+ runtime for gradle and a java 17 toolchain for compilation. android studio can use its bundled runtime for gradle.
- the app requests the vibration permission.

## build and install

open this directory in android studio, or configure `JAVA_HOME` and `ANDROID_HOME` for your sdk and java installation. run the wrapper from `GA7/haptics-app/`.

```sh
./gradlew assembleDebug testDebugUnitTest
```

on windows, use `.\gradlew.bat assembleDebug testDebugUnitTest`. the debug apk is written to `app/build/outputs/apk/debug/app-debug.apk`.

with usb debugging enabled on a connected android phone and `adb` available on your path, install and launch the app.

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.washerbug.haptics/.MainActivity
```

## Logged data segments and cleaning

Bundled traces in `app/src/main/assets/traces/` are generated reproducibly from the raw Arduino serial-monitor logs by running:

```powershell
python tools\extract_traces.py
```

| Simulation | Source log | Time window | Samples | Duration | Total mg range | Logged classifier label |
| --- | --- | --- | --- | --- | --- | --- |
| Washer (wash agitation only) | `GA5/data/raw/testing_1.txt` | `11:27:43` to `11:29:24` | 102 | 100.97 s | 4.78 to 21.54 mg | `washing` |
| Dryer (drying stack) | `GA6/data/raw/test1.txt` | `19:26:28` to `19:27:39` | 72 | 71.00 s | 16.85 to 23.29 mg | `drying` |

Cleaning rules applied in `tools/extract_traces.py`:

- Exclude calibration windows (`Calibrating ...` through `Saved ...`).
- Exclude firmware bump-skipped windows (`CLASS, bump, skipped`).
- Reject any `DATA` sample above the firmware's `BUMP_MG` threshold of `150.0 mg`.
- For the washer trace, keep only the wash agitation window (before rinse calibration started at `11:35:19` and spin started at `11:51:31`), starting after the sensor settled from remounting at `11:27:41`.
- For the dryer trace, start at `19:26:28` when the classifier entered steady `drying` on the drying stack after the movement bump at `19:26:19` and settling window.

## Vibration mapping

Each logged sample is a 1 Hz vibration magnitude in milli-g (`x`, `y`, `z`, and `total`). Motor intensity is relative to each recording. The graph retains the measured milli-g values.

1. **Per-trace normalization.** Each trace maps its quietest `total_mg` sample to `0.0` and its strongest sample to `1.0`. The washer trace has a stronger 36-second stretch (15 to 22 mg) followed by a quieter 66-second stretch (5 to 9 mg), both logged as `washing`. The dryer trace stays between 17 and 23 mg.
2. **50 ms linear interpolation.** Adjacent 1 Hz samples are linearly interpolated every 50 ms so vibration transitions continuously instead of stepping once a second. Speed options (`1x`, `2x`, `5x`, `10x`) compress the trace timeline while keeping 50 ms motor steps and looping back to the start of the trace automatically.
3. **Haptic mode.** Streams 1100 ms chunks of 50 ms interpolated steps via `VibrationEffect.createWaveform(timings, amplitudes, -1)` (refreshed every 950 ms so every call stays within Android Vibrator HAL single-segment duration limits), with amplitudes mapped from 0 (motor off below 1.5% normalized intensity) and 20 to 255 across the active range when `Vibrator.hasAmplitudeControl()` is true. On API 36 devices where `Vibrator.areEnvelopeEffectsSupported()` is true, single-shot pulses in Manual mode use `VibrationEffect.BasicEnvelopeBuilder` for ramped attack and release.
4. **Buzzer mode.** Streams 1000 ms chunks of plain on/off `VibrationEffect.createWaveform(timings, -1)` with no amplitude control. Each 50 ms slice conveys intensity through on/off duty cycle (PWM), with a minimum active kick of 8 ms.
5. **Safety and demo ergonomics.** All vibration stops in `MainActivity.onStop()` when the app moves to the background or the screen locks, and when navigating back to Home. The screen stays awake while the app is in the foreground.

## 60-second demo script

1. **Home (0:00–0:10).** Hold the phone upright so the board sees the WasherBug wordmark and the `Haptic` / `Buzzer` toggle. Explain that the app replays logged sensor runs from the laundry room.
2. **Washer at 1x in Haptic mode (0:10–0:25).** Tap **Washer**, then tap **Play washer cycle**. Hold the phone up and point to the scrolling `x / y / z / total` trace, the `Washing` classifier label, and the `Replaying logged data · GA5 test 1` source line. Switch speed to `5x` briefly to reach the drop from the stronger stretch to the quieter one.
3. **Compare Haptic vs Buzzer (0:25–0:35).** While the washer is playing, tap **Buzzer** in the top bar. Point out that Buzzer varies pulse duty cycle while Haptic varies motor amplitude on supported devices. Switch back to **Haptic**.
4. **Dryer (0:35–0:48).** Tap **Home**, tap **Dryer**, and tap **Play dryer cycle**. Note the `GA6 test 1` source line and how the dryer holds a steadier level than the washer trace.
5. **Manual hold pad (0:48–1:00).** Tap **Home**, tap **Manual**, drag the intensity slider, and press and hold the **Hold to vibrate** pad. Optionally tap **Start pulse pattern** to demonstrate timed on/off pulses.

## screenshots

[home](shots/01-home.png) · [washer replay](shots/02-washer-playing.png) · [dryer replay](shots/03-dryer-playing.png) · [manual controls](shots/04-manual.png)

## Fonts

Geist and Geist Mono are bundled in `app/src/main/res/font/` under the SIL Open Font License 1.1. The license texts are in `licenses/`.
