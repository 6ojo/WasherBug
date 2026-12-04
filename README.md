# washerbug

a magnet-mounted laundry status sensor and a web demo for northern arizona university's honors living community. an arduino nano 33 iot reads vibration from a washer/dryer stack so residents could check availability before making a trip. in four physical idle-versus-drying trials, the prototype averaged **85.6% correct classifications** and a **7.5 s response time**. the web demo shows how those readings could become room status, completion alerts, and private reminders.

[try the simulated demo](https://washerbug.vercel.app/) · [android haptics demo](#android-haptics-demo) · [watch the physical prototype](media/idle-vs-drying.mp4) · [open the firmware](Code/main/main.ino) · [see the test results](#physical-test-results) · [development timeline](#development-timeline)

<p>
  <img src="media/washerbug-node.png" height="300" alt="the physical washerbug prototype in its 3d-printed enclosure with googly eyes">
  <img src="GA7/demo-site/shots/sms-done-banner-390.png" height="300" alt="the simulated web app showing a washer completion alert">
</p>

## project highlights

- built a removable sensor node with the nano's onboard accelerometer, a 3d-printed pla case, and craft magnets. the second mount lined up the magnets on one side so the team could reposition the node while testing.
- simplified the classifier from five cycle labels to three stack states: idle, washing, and drying. added a bump guard to skip spikes from handling or door slams.
- built a static html, css, and javascript demo covering **8 laundry rooms, 16 stacks, and 32 machines**, with room-level availability, elapsed timers, and offline states.
- prototyped the resident workflow from claiming a load to seeing a simulated completion text or sending a private nudge with a 10-minute cooldown.
- built a kotlin and jetpack compose app that pairs recorded washer and dryer traces with distinct phone vibration patterns.

## design and hardware

the team narrowed 20 ideas to five concepts and scored them on size, cost, ease of use, turnover, and installation. vibration sensing and storage cubbies tied at **4.1/5**. the team chose sensing because it fit the goal of checking availability before making a trip. [decision matrix](GA7/decision-matrix/decision-matrix.png)

the nano measures acceleration along three axes. the sketch removes each axis's one-second mean, calculates its rms vibration in milli-g, then compares the latest three windows with calibrated profiles. wash, rinse, and spin can have separate profiles under the same washing label. readings far from the active profiles count as idle, large spikes skip a check, and a new label needs two votes from the last three checks. the sketch prints the classification and machine events over usb serial. [firmware](Code/main/main.ino)

the final design review valued the prototype parts at **$35.00**, including hardware and materials already available to the team. the magnets and googly eyes accounted for **$6.47** in purchases. [magnet mount photo](media/washerbug-mount.png) · [cost breakdown](GA7/prototype-costs/prototype-costs.png) · [original case design](https://www.tinkercad.com/things/5ZGZwNxSNZ8-arduino-nano-case)

## development timeline

the original project repo recorded **22 commits** from the first sensor sketch through the final design review materials and haptics app (nov 20 to dec 4, 2026). the chart groups commits in the private repo's main-branch history by day in arizona time.

![daily washerbug git activity from november 20 to december 4, 2026. 14 non-merge commits and 8 merge commits, with activity peaking at 5 commits on november 29 and december 4.](media/development-timeline.svg)

## physical test results

| test | setup | result |
| --- | --- | --- |
| [test 1](GA7/test-results/test-1-results.png) | five labels spanning idle, wash, rinse, spin, and drying | 7 of 10 correct (70%), below the 75% target |
| [test 2](GA7/test-results/test-2-results.png) | four moves between an idle stack and a stack with a running dryer | 85.6% mean per-trial accuracy, 95.2% in the best trial, and 7.5 s mean classifier response (9 s maximum) |

test 2 exceeded the accuracy target and stayed within the 10-second classifier response target in that setup. across the full plotted segment, the classifier reported **73 of 80** states correctly and skipped **13** checks through the bump guard. the firmware uses a separate two-minute hold before declaring a cycle done. washer-only performance still needs a scored test, and the shared node currently reports one label at a time. [simultaneous-operation limitation](GA6/both-running-limitation.md)

[![test 2 timeline showing vibration spikes during moves and the classifier reports before and after each move](GA6/figures/figure1_move_trials.png)](GA6/figures/figure1_move_trials.svg)

## try the web demo

the hosted demo simulates the data feed and shows sms-style banners in the browser. use a sample number such as `2025550142` to try a claim. the hardware prototype was tested separately over usb. connecting live sensor data and delivering real texts are future work.

1. open [floor 4 east](https://washerbug.vercel.app/#/room/4-east) and select the free **washer a**.
2. claim the machine with the sample number. on a keyboard, press `D` to finish the simulated cycle and show the completion alert.
3. open **dryer a**, which starts with a finished load, and try sending a private nudge.

run the same demo locally from the repository root with python 3, then open `http://localhost:8080`.

```sh
python -m http.server 8080 --directory GA7/demo-site
```

## android haptics demo

washerbug haptics replays the arduino node's recorded washer and dryer data on android. the motor patterns are designed for the demo and use android's alarm vibration setting. the graph and readouts show the original logged measurements.

- **washer.** light haptic taps get faster and stronger as logged vibration increases. the app uses android tick primitives where supported.
- **dryer.** a steady buzz runs at full requested strength while the recorded dryer trace scrolls.
- **trace replay.** scrolls the x, y, z, and total vibration samples at their logged timestamps, alongside the classifier label. both cycles loop at 1x, 2x, 5x, or 10x.
- **manual controls.** set intensity, hold the vibration pad, or program an on/off pulse pattern.

<p>
  <img src="GA7/haptics-app/shots/01-home.png" height="260" alt="washerbug haptics home with washer, dryer, and manual controls">
  <img src="GA7/haptics-app/shots/02-washer-playing.png" height="260" alt="washer replay showing the logged washing label, vibration trace, and tap rate">
  <img src="GA7/haptics-app/shots/03-dryer-playing.png" height="260" alt="dryer replay showing the logged drying label, vibration trace, and steady buzz status">
</p>

the screenshots are from the android emulator. the team checked the tap and buzz commands in the pixel 10 pro's vibration log. hands-on evaluation of vibration feel is pending. [android source, build instructions, and trace extraction](GA7/haptics-app/README.md) · [manual controls screenshot](GA7/haptics-app/shots/04-manual.png)

## build and replay

the sketch compiles for the **arduino nano 33 iot** with arduino samd boards **1.8.14** and `Arduino_LSM6DS3` **1.1.0**. use the arduino ide or arduino cli.

```sh
arduino-cli core install arduino:samd@1.8.14
arduino-cli lib install Arduino_LSM6DS3@1.1.0
arduino-cli compile --fqbn arduino:samd:nano_33_iot Code/main
```

after uploading to a nano 33 iot, open the serial monitor at **115200 baud**. send `I`, `W`, or `D` to capture a 30-second idle, washing, or drying profile. keep the mount and orientation fixed during calibration. send `N` to print the profiles for reuse after a reset.

```sh
python Code/tools/replay.py segments GA6/data/raw/test1.txt
python Code/tools/plot_moves.py --out washerbug-move-trials.svg
```

## possible next steps

- run scored washer-only and simultaneous washer/dryer trials across loads and neighboring machines. compare frequency features with a separate sensor per machine.
- improve the enclosure and mount so the sensor can tolerate bumps, protect exposed pins, and avoid scratching the machine.
- connect the node to a live status feed with an offline fallback, then test opt-in notifications and the nudge cooldown end to end.
- seek building management approval for a small pilot and measure whether it reduces wasted trips and the time finished loads occupy machines.

## repository guide

| location | contents |
| --- | --- |
| [`Code/`](Code/) | nano firmware, serial-log replay, and the move-trial plot generator |
| [`GA2/concept-map/`](GA2/concept-map/) | concept-mapping tool from the design phase |
| [`GA5/data/`](GA5/data/) and [`GA6/`](GA6/) | original serial logs, trial figure, and classifier limitation notes |
| [`GA7/`](GA7/) | final design review figures, branding, web demo, and android haptics app |
| [`media/`](media/) | prototype photos and a silent, cropped clip of the first sensor prototype |

built by **team 1** for the egr 186 gore design project at northern arizona university. this public snapshot contains selected project assets and uses fresh git history. the results and design story come from the december 2026 ga7 final design review.
