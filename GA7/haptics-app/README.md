# WasherBug Haptics

washerbug haptics is an offline android app that replays recorded washer and dryer data from the arduino nano 33 iot node and drives the phone's vibration motor with patterns designed for the demo. the app was installed and run on a pixel 10 pro, where the team checked both motor commands in the vibration log. hands-on evaluation of vibration feel is pending.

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

## vibration mapping

the chart plots the logged x, y, z, and total acceleration in milli-g at the original sample times, so the trace keeps its shape as the window scrolls. the washer and dryer replays loop at 1x, 2x, 5x, or 10x. the graph and readouts use the logged measurements. the phone plays motor patterns shaped for the demo.

- **washer.** the app normalizes the washer's logged `total_mg` to adjust the strength and rate of light taps. it uses `PRIMITIVE_LOW_TICK` and `PRIMITIVE_TICK` on supported devices. the fallback uses short pulses with gaps.
- **dryer.** the app requests a steady buzz at full amplitude through a repeating 60-second waveform step. the speed selector changes the trace playback rate while the motor stays steady.
- **manual.** the intensity slider controls motor amplitude. the hold pad and adjustable on/off pattern provide two ways to start vibration.
- **android output.** the app uses `VibrationAttributes.USAGE_ALARM` to request output at the device's alarm vibration setting. actual strength depends on the phone and its settings. playback stops on return to the app's home screen or when the app leaves the foreground.

## 60-second demo

1. **home.** open the app and introduce the three screens. the washer and dryer use recordings from the arduino node.
2. **washer.** tap **play washer cycle**. point out the logged washing label and the x, y, z, and total traces. switch to 5x to reach the transition between the stronger and quieter portions of the recording.
3. **dryer.** tap **play dryer cycle**. the graph replays the dryer recording as the motor plays a steady buzz.
4. **manual.** adjust intensity, hold the vibration pad, or start a timed pulse pattern.

## screenshots

these screenshots were captured on the android emulator.

[home](shots/01-home.png) · [washer replay](shots/02-washer-playing.png) · [dryer replay](shots/03-dryer-playing.png) · [manual controls](shots/04-manual.png)

## Fonts

Geist and Geist Mono are bundled in `app/src/main/res/font/` under the SIL Open Font License 1.1. The license texts are in `licenses/`.
