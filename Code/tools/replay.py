"""Replay saved serial logs through the v2 three-label classifier (idle, washing, drying).

This runs the same rules as Code/main/main.ino, on a laptop, so settings can be
tuned and scored without the board. Keep the two in step.

Log format: the Arduino IDE serial monitor with timestamps on, for example
    11:31:08.705 -> DATA, 1.16, 4.95, 1.61, 5.31, 105, IDLE
Works with v1 (ga5) and v2 logs. Raw logs are only read, never written.

Commands (run from the Gore Project folder):
    python Code/tools/replay.py segments LOG
        list the calibration recordings in a log, numbered
    python Code/tools/replay.py holdout LOG [--skip 0 1] [--both 9 10] [--radius 10 15 20] [--bump 150]
        leave one recording out at a time, build profiles from the rest,
        classify the left-out one, and print a confusion table
    python Code/tools/replay.py timeline LOG [--cal CAL_LOG] [--skip ...] [--truth TRUTH.csv]
        classify a whole log (every 3 s, with the 2-of-3 debounce) using profiles
        from the calibration recordings, and score it against true times if given

TRUTH.csv has a header row "start,end,label" and one row per known period,
with clock times as HH:MM:SS from the trial log, for example
    start,end,label
    14:02:00,14:48:30,washing
    14:48:30,14:55:00,idle
"""

import argparse
import math
import re
import sys

LABELS = ["idle", "washing", "drying"]
# names used in calibration messages -> label. v1 recorded wash stages separately.
NAME_TO_LABEL = {
    "idle": "idle",
    "wash": "washing",
    "rinse": "washing",
    "spin": "washing",
    "washing": "washing",
    "drying": "drying",
}
CLASSIFY_EVERY = 3  # windows per classification, same as the sketch

LINE_RE = re.compile(r"^(\d\d:\d\d:\d\d)(?:\.\d+)?\s*->\s*(.*)$")


def clock_to_s(clock):
    h, m, s = clock.split(":")
    return int(h) * 3600 + int(m) * 60 + float(s)


def parse_log(path):
    """Return (windows, segments, bad).

    windows: list of dicts with time, x, y, z, total, cal (index of the calibration
    recording the window belongs to, or None).
    segments: list of dicts with index, time, name, label, windows.
    bad: number of DATA lines that failed the checks (garbled serial text).
    """
    windows, segments, bad = [], [], 0
    current = None
    with open(path, encoding="utf-8", errors="replace") as f:
        for raw in f:
            m = LINE_RE.match(raw.strip())
            if not m:
                continue
            clock, text = m.group(1), m.group(2).strip()
            cal = re.match(r"Calibrating (\w+)", text)
            if cal:
                name = cal.group(1).lower()
                current = {
                    "index": len(segments),
                    "time": clock,
                    "name": name,
                    "label": NAME_TO_LABEL.get(name),
                    "windows": [],
                }
                segments.append(current)
                continue
            if text.startswith("Saved "):
                current = None
                continue
            if not text.startswith("DATA,"):
                continue
            parts = [p.strip() for p in text.split(",")[1:]]
            try:
                x, y, z, total = (float(p) for p in parts[:4])
            except ValueError:
                bad += 1
                continue
            # the sketch prints total = sqrt(x^2 + y^2 + z^2). if that does not hold,
            # a digit or a comma was lost on the serial line, so drop the window.
            if abs(math.sqrt(x * x + y * y + z * z) - total) > 0.02 * total + 0.05:
                bad += 1
                continue
            w = {"time": clock, "t": clock_to_s(clock), "x": x, "y": y, "z": z,
                 "total": total, "cal": None}
            if current is not None:
                w["cal"] = current["index"]
                current["windows"].append(w)
            windows.append(w)
    # a recording cut short by a reset has no "Saved" line and fewer windows; keep it
    # but it is flagged in the segment listing.
    return windows, segments, bad


def mean_profile(seg):
    n = len(seg["windows"])
    return (
        sum(w["x"] for w in seg["windows"]) / n,
        sum(w["y"] for w in seg["windows"]) / n,
        sum(w["z"] for w in seg["windows"]) / n,
    )


def build_profiles(segments, use):
    """Profiles (x, y, z, label, index) from the recordings whose index is in use."""
    profiles = []
    for seg in segments:
        if seg["index"] in use and seg["label"] and seg["windows"]:
            x, y, z = mean_profile(seg)
            profiles.append((x, y, z, seg["label"], seg["index"]))
    return profiles


def classify_group(group, profiles, radius, bump):
    """Raw label for one 3-window group, same rules as classify() in the sketch.

    Returns (label, nearest distance) or ("bump", None) or (None, None) if no profiles.
    """
    if any(w["total"] > bump for w in group):
        return "bump", None
    x = sum(w["x"] for w in group) / len(group)
    y = sum(w["y"] for w in group) / len(group)
    z = sum(w["z"] for w in group) / len(group)
    best, best_d = None, None
    for px, py, pz, label, _ in profiles:
        d = math.sqrt((x - px) ** 2 + (y - py) ** 2 + (z - pz) ** 2)
        if best is None or d < best_d:
            best, best_d = label, d
    if best is None:
        return None, None
    if best != "idle" and best_d > radius:
        best = "idle"  # too far from every running profile
    return best, best_d


def groups_of(windows):
    """Consecutive 3-window groups. A partial group at the end is dropped, like the sketch."""
    return [windows[i:i + CLASSIFY_EVERY]
            for i in range(0, len(windows) - CLASSIFY_EVERY + 1, CLASSIFY_EVERY)]


def print_table(counts, rows, cols):
    width = 9
    print("true \\ predicted".ljust(18) + "".join(c.rjust(width) for c in cols) + "   correct")
    for r in rows:
        line = counts.get(r, {})
        n = sum(line.values())
        if n == 0:
            continue
        right = line.get(r, 0)
        cells = "".join(str(line.get(c, 0)).rjust(width) for c in cols)
        print(r.ljust(18) + cells + f"   {right}/{n} = {100 * right / n:.0f}%")


def cmd_segments(args):
    windows, segments, bad = parse_log(args.log)
    print(f"{args.log}: {len(windows)} DATA windows, {bad} garbled lines dropped")
    print(" #  time      name      counts as  windows  mean x, y, z (mg)")
    for seg in segments:
        n = len(seg["windows"])
        flag = "" if n >= 25 else "  (short)"
        if n:
            x, y, z = mean_profile(seg)
            xyz = f"{x:6.2f} {y:6.2f} {z:6.2f}"
        else:
            xyz = "  no windows"
        print(f"{seg['index']:2d}  {seg['time']}  {seg['name']:<8}  {str(seg['label']):<9}  {n:5d}    {xyz}{flag}")


def cmd_holdout(args):
    _, segments, bad = parse_log(args.log)
    skip, both = set(args.skip), set(args.both)
    usable = [s for s in segments if s["index"] not in skip and s["label"] and s["windows"]]
    print(f"{args.log}: {len(segments)} recordings, using {len(usable)}"
          f" (skipped {sorted(skip) or 'none'}, scored as both-running {sorted(both) or 'none'});"
          f" {bad} garbled lines dropped")
    print("raw labels only (no debounce), one label per 3 s group.")
    print("note: a recording is only checked against profiles built from the OTHER recordings.")
    for radius in args.radius:
        print(f"\n=== IDLE_RADIUS_MG {radius:g}, BUMP_MG {args.bump:g} ===")
        counts = {}
        for seg in usable:
            # both-running recordings are never used as profiles: the sketch has no "both" label.
            use = {s["index"] for s in usable if s["index"] != seg["index"] and s["index"] not in both}
            profiles = build_profiles(segments, use)
            true = "both" if seg["index"] in both else seg["label"]
            if not any(p[3] == true for p in profiles) and true != "both":
                print(f"  note: #{seg['index']} ({seg['name']}) is the only {true} recording,"
                      f" so it cannot be classified {true} when left out")
            row = counts.setdefault(true, {})
            for g in groups_of(seg["windows"]):
                label, _ = classify_group(g, profiles, radius, args.bump)
                row[label] = row.get(label, 0) + 1
        print_table(counts, LABELS + ["both"], LABELS + ["bump"])


def debounced(raw_labels, start="idle"):
    """2-of-3 debounce, same as debounce() in the sketch. Bumps keep the old label."""
    hist, reported, out = [start] * 3, start, []
    count = 0
    for raw in raw_labels:
        if raw in ("bump", None):
            out.append(reported)
            continue
        hist[count % 3] = raw
        count += 1
        for lab in LABELS:
            if hist.count(lab) >= 2:
                reported = lab
                break
        out.append(reported)
    return out


def cmd_timeline(args):
    windows, segments, bad = parse_log(args.log)
    cal_segments = parse_log(args.cal)[1] if args.cal else segments
    skip = set(args.skip)
    profiles = build_profiles(cal_segments, {s["index"] for s in cal_segments} - skip)
    if not profiles:
        sys.exit("no calibration recordings to build profiles from (use --cal)")
    print(f"profiles from {args.cal or args.log}, IDLE_RADIUS_MG {args.radius:g}, BUMP_MG {args.bump:g}:")
    for x, y, z, label, idx in profiles:
        print(f"  #{idx:<2d} {label:<8} x {x:6.2f}  y {y:6.2f}  z {z:6.2f}")
    print(f"{bad} garbled lines dropped")

    # the sketch does not classify during calibration and restarts its groups after it
    runs, run = [], []
    for w in windows:
        if w["cal"] is None:
            run.append(w)
        elif run:
            runs.append(run)
            run = []
    if run:
        runs.append(run)

    results = []  # (time of last window in group, raw, reported, dist)
    for run in runs:
        groups = groups_of(run)
        raw = [classify_group(g, profiles, args.radius, args.bump) for g in groups]
        rep = debounced([r[0] for r in raw])
        for g, (lab, d), r in zip(groups, raw, rep):
            results.append((g[-1], lab, r, d))

    if args.out:
        with open(args.out, "w", encoding="utf-8") as f:
            f.write("time,raw_label,reported_label,nearest_dist_mg\n")
            for w, lab, r, d in results:
                f.write(f"{w['time']},{lab},{r},{'' if d is None else f'{d:.1f}'}\n")
        print(f"wrote {len(results)} classifications to {args.out}")

    # label changes, for reading alongside the trial log
    print("\nreported label changes:")
    last = None
    for w, _, r, _ in results:
        if r != last:
            print(f"  {w['time']}  {r}")
            last = r

    if args.truth:
        score_truth(args.truth, results)


def score_truth(path, results):
    rows = []
    with open(path, encoding="utf-8") as f:
        header = f.readline()
        if "start" not in header:
            sys.exit("truth file needs a header row: start,end,label")
        for line in f:
            if line.strip():
                start, end, label = (p.strip() for p in line.split(","))
                rows.append((clock_to_s(start), clock_to_s(end), label.lower(), start, end))
    print("\nscore against true times (reported label, after debounce; skipped bump groups not counted):")
    counts = {}
    for s, e, label, start, end in rows:
        # the sketch prints no label for a skipped bump group, so it is not scored
        inside = [r for w, raw, r, _ in results if s <= w["t"] <= e and raw not in ("bump", None)]
        right = sum(1 for r in inside if r == label)
        row = counts.setdefault(label, {})
        for r in inside:
            row[r] = row.get(r, 0) + 1
        pct = f"{100 * right / len(inside):.0f}%" if inside else "no data"
        print(f"  {start}-{end}  {label:<8} {right}/{len(inside)} correct = {pct}")
    print()
    print_table(counts, LABELS, LABELS)


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = p.add_subparsers(dest="cmd", required=True)

    s = sub.add_parser("segments")
    s.add_argument("log")
    s.set_defaults(func=cmd_segments)

    h = sub.add_parser("holdout")
    h.add_argument("log")
    h.add_argument("--skip", type=int, nargs="*", default=[], help="recording numbers to leave out entirely")
    h.add_argument("--both", type=int, nargs="*", default=[], help="recordings taken with both machines running")
    h.add_argument("--radius", type=float, nargs="+", default=[15.0], help="IDLE_RADIUS_MG values to try")
    h.add_argument("--bump", type=float, default=150.0, help="BUMP_MG")
    h.set_defaults(func=cmd_holdout)

    t = sub.add_parser("timeline")
    t.add_argument("log")
    t.add_argument("--cal", help="log with the calibration recordings (default: the same log)")
    t.add_argument("--skip", type=int, nargs="*", default=[], help="calibration recordings not to use")
    t.add_argument("--radius", type=float, default=15.0, help="IDLE_RADIUS_MG")
    t.add_argument("--bump", type=float, default=150.0, help="BUMP_MG")
    t.add_argument("--truth", help="csv of true periods: start,end,label")
    t.add_argument("--out", help="write every classification to this csv (not into data/raw)")
    t.set_defaults(func=cmd_timeline)

    args = p.parse_args()
    args.func(args)


if __name__ == "__main__":
    main()
