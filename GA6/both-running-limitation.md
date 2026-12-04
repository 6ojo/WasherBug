# GA6 known limitation: washer and dryer running at the same time

The GA6 prototype uses **one shared node** on the side of the washer/dryer stack. The node reports **one label at a time: idle, washing, or drying** (`Code/main/main.ino`, firmware `gore-vib v2`). There is no "both running" label. This is a documented limitation, not a solved problem.

## What goes wrong

Each machine has its own running/done timer in the sketch. The washer timer follows the `washing` label and the dryer timer follows `drying`.

If the dryer starts while the washer is running, the reported label will most likely switch to `drying`. The washer's timer then sees no `washing` label. After `DONE_HOLD_S` (120 s), it declares the washer **DONE** while the washer is still running. The nudge would fire early, which is the core feature failing.

How likely that is, from GA5 test 1. These are estimates from one mount and orientation, not GA6 measurements:

- The dryer's leak at the washer node was about 16.5 mg total. Washer wash and rinse read only about 5 mg. So the dryer drowns out a washing washer.
- Washer fast spin (about 51 mg total) is louder than the dryer's leak, so spin over a running dryer may still read as washing.
- Replay check (`Code/tools/replay.py holdout`) used the two test 1 recordings that were most likely taken with the dryer running above: rinse at 11:45 and the start of spin at 11:51. None of their 20 classifications came out "both", because the sketch has no such label. They were read as idle at a 5 to 10 mg idle radius, and mostly as washing at 15 mg or more. That rerun used five-label-era recordings without a re-recorded dryer profile, so it shows the problem exists. It does not tell us how GA6 will behave.

## How GA6 handles it

1. **Scored trials run one machine at a time.** In the trial log, record which machines were running (theirs and the neighbors') with clock times for every trial. If the other machine in the stack starts during a scored trial, mark the trial contaminated. Report it; do not silently re-run it.
2. **Record "both running" once, unscored.** Make one 30 s recording at the final mount with the washer and dryer both running (ideally one during wash/rinse and one during spin). Then run `replay.py timeline` on it to show what the node reports. That turns this limitation into a measured number for the memo.
3. **Memo wording.** State plainly that the node cannot report both machines at once. Give the measured behavior from step 2 and list the fixes below as FDR work. Don't imply the four-state problem from issue #9 is solved.

## Calibration recordings needed at the final mount (30 s each, clock time written next to each)

Record each one **at least twice**. With only one recording of a state, the hold-out check can't test that state: leaving it out removes the only profile with that label. Test 1 had exactly this problem with idle and with each spin stage.

- idle: both machines off
- drying: dryer only
- washing: washer only, during wash, rinse, and spin (start, middle, fast), each saved as its own `W` recording
- both: unscored, see step 2 above

Then run, from the Gore Project folder:

```
python Code/tools/replay.py segments <log>
python Code/tools/replay.py holdout <log> --both <numbers of the both recordings> --radius 5 10 15 20 25
```

Choose `IDLE_RADIUS_MG` and `BUMP_MG` from the hold-out table, and write the values and the date into the sketch **before** trial 1. They are frozen after that. In test 1, the loudest calibrated window was 55 mg (fast spin), while knocks and handling read 250 to 720 mg. That's why `BUMP_MG` starts at 150 mg.

## Fixes for the Final Design Review (not built, not tested)

- **No-gap rule:** if the label goes straight from `washing` to `drying` with no idle in between, assume the dryer started on top of a running washer, and keep the washer RUNNING. Moving a load from the washer to the dryer should leave an idle gap while the doors are open. Whether that gap is long enough has to be measured. It is simple to explain and needs no new hardware.
- **Fourth "both" label** with its own profiles. Test 1 estimates say "dryer alone" and "both with the washer in wash or rinse" are only about 1 mg apart. That would need recordings at the final mount to confirm.
- **One node per machine**: each node only decides running vs. idle. That costs a second board and case per stack, and it still has to reject the other machine's vibration.
- **Frequency features (FFT):** the dryer tumbles slowly and steadily, while a front-loader alternates tumbling with fast spin. This is a timing difference that the per-axis rms ignores. It's kept out of the GA6 scored path so the classifier stays explainable.
