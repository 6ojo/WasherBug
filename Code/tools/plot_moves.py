"""Make GA6 Figure 1: vibration and reported state during the move trials.

Reads the raw log (never writes to it) and writes a vector SVG for the memo.
Standard library only, so no plotting package is needed.

    python Code/tools/plot_moves.py
    python Code/tools/plot_moves.py --log GA6/data/raw/test1.txt --out GA6/figures/figure1_move_trials.svg

Where the node was at each moment (TRUTH below) comes from the operator's account.
Move times come from the handling spikes in the log:
any noise between the periods below was the node being carried or set on a table.
"""

import argparse
import math
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import replay  # noqa: E402  (same log parser as the replay tool)

START, END = "19:25:00", "19:30:06"

# (start, end, where the node was). "handling" = being moved or set down.
TRUTH = [
    ("19:24:52", "19:25:33", "idle"),
    ("19:25:33", "19:25:38", "handling"),
    ("19:25:38", "19:25:53", "drying"),
    ("19:25:53", "19:25:56", "handling"),
    ("19:25:56", "19:26:08", "idle"),
    ("19:26:08", "19:26:20", "handling"),
    ("19:26:20", "19:27:38", "drying"),
    ("19:27:38", "19:27:47", "handling"),
    ("19:27:47", "19:30:02", "idle"),
    ("19:30:02", "19:30:06", "handling"),
]
DELIBERATE_BUMPS = ["19:27:58", "19:28:08"]
BUMP_MG = 150.0

# palette (light, print): reference categorical slot 1 and 2, status critical, neutral inks
INK, INK2, MUTED = "#0b0b0b", "#52514e", "#8a8985"
GRID = "#e4e3df"
LINE = "#2a78d6"
DRY_FILL, DRY_OPACITY = "#eb6834", 0.16
HANDLE_FILL = "#d9d8d3"
WRONG = "#d03b3b"

W, H = 900, 520
LEFT, RIGHT = 150, 22
TOP_Y0, TOP_Y1 = 64, 268     # vibration panel
BOT_Y0, BOT_Y1 = 296, 430    # state panel
FONT = "Arial, Helvetica, sans-serif"


def t(clock):
    return replay.clock_to_s(clock)


T0, T1 = t(START), t(END)


def x(sec):
    return LEFT + (sec - T0) / (T1 - T0) * (W - LEFT - RIGHT)


def y_log(mg, lo=1.0, hi=2000.0):
    mg = min(max(mg, lo), hi)
    f = (math.log10(mg) - math.log10(lo)) / (math.log10(hi) - math.log10(lo))
    return TOP_Y1 - f * (TOP_Y1 - TOP_Y0)


ROWS = ["drying", "washing", "idle", "skipped"]
ROW_LABEL = {"drying": "drying", "washing": "washing", "idle": "idle", "skipped": "skipped (bump)"}


def y_row(name):
    step = (BOT_Y1 - BOT_Y0) / len(ROWS)
    return BOT_Y0 + step * (ROWS.index(name) + 0.5)


def text(px, py, s, size=15, fill=INK2, anchor="start", weight="normal"):
    return (f'<text x="{px:.1f}" y="{py:.1f}" font-family="{FONT}" font-size="{size}" '
            f'fill="{fill}" text-anchor="{anchor}" font-weight="{weight}">{s}</text>')


def truth_at(sec):
    for s, e, where in TRUTH:
        if t(s) <= sec <= t(e):
            return where
    return None


def read_class_lines(path):
    out = []
    with open(path, encoding="utf-8", errors="replace") as f:
        for line in f:
            m = re.match(r"(\d\d:\d\d:\d\d)\.\d+ -> CLASS, (.*)$", line.strip())
            if not m:
                continue
            sec = t(m.group(1))
            if not (T0 <= sec <= T1):
                continue
            parts = [p.strip() for p in m.group(2).split(",")]
            if parts[0] == "bump":
                out.append((sec, "skipped", None))
            elif len(parts) >= 2 and parts[1] in ("idle", "washing", "drying"):
                out.append((sec, parts[1], None))
    return out


def build(log):
    windows, _, _ = replay.parse_log(log)
    windows = [w for w in windows if T0 <= w["t"] <= T1]
    reports = read_class_lines(log)

    s = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}">',
         f'<rect width="{W}" height="{H}" fill="#ffffff"/>',
         '<defs><pattern id="hatch" width="6" height="6" patternUnits="userSpaceOnUse" '
         'patternTransform="rotate(45)"><rect width="6" height="6" fill="#efeeea"/>'
         f'<line x1="0" y1="0" x2="0" y2="6" stroke="{HANDLE_FILL}" stroke-width="3"/></pattern></defs>']

    # background bands for where the node was, across both panels
    for st, en, where in TRUTH:
        a, b = max(t(st), T0), min(t(en), T1)
        if b <= a or where == "idle":
            continue
        for y0, y1 in ((TOP_Y0, TOP_Y1), (BOT_Y0, BOT_Y1)):
            if where == "drying":
                s.append(f'<rect x="{x(a):.1f}" y="{y0}" width="{x(b) - x(a):.1f}" height="{y1 - y0}" '
                         f'fill="{DRY_FILL}" fill-opacity="{DRY_OPACITY}"/>')
            else:
                s.append(f'<rect x="{x(a):.1f}" y="{y0}" width="{x(b) - x(a):.1f}" height="{y1 - y0}" '
                         f'fill="url(#hatch)"/>')


    # top panel: grid, axis, bump limit, vibration line
    for mg in (1, 10, 100, 1000):
        yy = y_log(mg)
        s.append(f'<line x1="{LEFT}" y1="{yy:.1f}" x2="{W - RIGHT}" y2="{yy:.1f}" stroke="{GRID}" stroke-width="1"/>')
        s.append(text(LEFT - 8, yy + 5, f"{mg:,}", 14, MUTED, "end"))
    yb = y_log(BUMP_MG)
    s.append(f'<line x1="{LEFT}" y1="{yb:.1f}" x2="{W - RIGHT}" y2="{yb:.1f}" stroke="{INK2}" '
             f'stroke-width="1.5" stroke-dasharray="6 4"/>')
    s.append(text(x(t("19:29:00")), yb - 6, "bump limit, 150 mg", 13, INK2, "middle"))
    pts = " ".join(f"{x(w['t']):.1f},{y_log(w['total']):.1f}" for w in windows)
    s.append(f'<polyline points="{pts}" fill="none" stroke="{LINE}" stroke-width="2" '
             f'stroke-linejoin="round" stroke-linecap="round"/>')
    s.append(f'<text transform="translate(20,{(TOP_Y0 + TOP_Y1) / 2:.1f}) rotate(-90)" font-family="{FONT}" '
             f'font-size="15" fill="{INK2}" text-anchor="middle">Total vibration (mg, log scale)</text>')

    # deliberate bumps
    for c in DELIBERATE_BUMPS:
        xx = x(t(c))
        s.append(f'<line x1="{xx:.1f}" y1="{TOP_Y0 + 22}" x2="{xx:.1f}" y2="{y_log(300):.1f}" '
                 f'stroke="{INK2}" stroke-width="1"/>')
    s.append(text((x(t(DELIBERATE_BUMPS[0])) + x(t(DELIBERATE_BUMPS[1]))) / 2, TOP_Y0 + 16,
                  "deliberate bumps", 13, INK2, "middle"))

    # bottom panel: rows, reports
    for r in ROWS:
        yy = y_row(r)
        s.append(f'<line x1="{LEFT}" y1="{yy:.1f}" x2="{W - RIGHT}" y2="{yy:.1f}" stroke="{GRID}" stroke-width="1"/>')
        s.append(text(LEFT - 8, yy + 5, ROW_LABEL[r], 14, MUTED, "end"))
    s.append(f'<text transform="translate(20,{(BOT_Y0 + BOT_Y1) / 2:.1f}) rotate(-90)" font-family="{FONT}" '
             f'font-size="15" fill="{INK2}" text-anchor="middle">Reported state</text>')

    wrong = right = 0
    for sec, rep, _ in reports:
        xx, yy = x(sec), y_row(rep)
        if rep == "skipped":
            s.append(f'<line x1="{xx:.1f}" y1="{yy - 6:.1f}" x2="{xx:.1f}" y2="{yy + 6:.1f}" '
                     f'stroke="{MUTED}" stroke-width="2" stroke-linecap="round"/>')
            continue
        truth = truth_at(sec)
        if truth in ("idle", "drying") and rep != truth:
            wrong += 1
            d = 6
            s.append(f'<path d="M{xx - d:.1f},{yy - d:.1f} L{xx + d:.1f},{yy + d:.1f} M{xx - d:.1f},{yy + d:.1f} '
                     f'L{xx + d:.1f},{yy - d:.1f}" stroke="#ffffff" stroke-width="6" stroke-linecap="round"/>')
            s.append(f'<path d="M{xx - d:.1f},{yy - d:.1f} L{xx + d:.1f},{yy + d:.1f} M{xx - d:.1f},{yy + d:.1f} '
                     f'L{xx + d:.1f},{yy - d:.1f}" stroke="{WRONG}" stroke-width="2.5" stroke-linecap="round"/>')
        else:
            right += 1
            s.append(f'<circle cx="{xx:.1f}" cy="{yy:.1f}" r="4" fill="{INK2}" stroke="#ffffff" stroke-width="1.5"/>')

    # dryer done marker
    xd = x(t("19:29:55"))
    s.append(f'<line x1="{xd:.1f}" y1="{BOT_Y0}" x2="{xd:.1f}" y2="{BOT_Y1}" stroke="{INK}" '
             f'stroke-width="1.5" stroke-dasharray="2 3"/>')
    s.append(text(xd - 5, BOT_Y0 + 14, "dryer reported DONE", 13, INK, "end"))

    # shared time axis
    for clock in ("19:25:00", "19:26:00", "19:27:00", "19:28:00", "19:29:00", "19:30:00"):
        xx = x(t(clock))
        for y0, y1 in ((TOP_Y0, TOP_Y1), (BOT_Y0, BOT_Y1)):
            s.append(f'<line x1="{xx:.1f}" y1="{y1}" x2="{xx:.1f}" y2="{y1 + 5}" stroke="{MUTED}" stroke-width="1"/>')
        label = f"{int(clock[:2]) - 12}:{clock[3:5]} p.m."
        s.append(text(xx, BOT_Y1 + 22, label, 14, MUTED, "middle"))
    s.append(f'<line x1="{LEFT}" y1="{TOP_Y1}" x2="{W - RIGHT}" y2="{TOP_Y1}" stroke="{MUTED}" stroke-width="1"/>')
    s.append(f'<line x1="{LEFT}" y1="{BOT_Y1}" x2="{W - RIGHT}" y2="{BOT_Y1}" stroke="{MUTED}" stroke-width="1"/>')

    # legend (one row, above the plot)
    lx, ly = LEFT, 22
    items = [
        ("swatch", "#ffffff", "on idle stack"),
        ("swatch", DRY_FILL, "on stack with dryer running"),
        ("hatch", None, "being moved or set down"),
        ("line", LINE, "vibration, 1 s windows"),
    ]
    for kind, color, label in items:
        if kind == "swatch":
            op = DRY_OPACITY * 2 if color == DRY_FILL else 1
            s.append(f'<rect x="{lx}" y="{ly - 11}" width="16" height="14" fill="{color}" fill-opacity="{op}" '
                     f'stroke="{MUTED}" stroke-width="1"/>')
            lx += 22
        elif kind == "hatch":
            s.append(f'<rect x="{lx}" y="{ly - 11}" width="16" height="14" fill="url(#hatch)" stroke="{MUTED}" stroke-width="1"/>')
            lx += 22
        else:
            s.append(f'<line x1="{lx}" y1="{ly - 4}" x2="{lx + 18}" y2="{ly - 4}" stroke="{color}" stroke-width="2"/>')
            lx += 24
        s.append(text(lx, ly, label, 13, INK2))
        lx += len(label) * 6.2 + 22

    # bottom legend for report marks
    ly2 = H - 18
    lx = LEFT
    s.append(f'<circle cx="{lx + 6}" cy="{ly2 - 5}" r="4" fill="{INK2}"/>')
    s.append(text(lx + 16, ly2, "correct report (every 3 s)", 13, INK2))
    lx += 210
    d = 5
    s.append(f'<path d="M{lx + 6 - d},{ly2 - 5 - d} L{lx + 6 + d},{ly2 - 5 + d} M{lx + 6 - d},{ly2 - 5 + d} '
             f'L{lx + 6 + d},{ly2 - 5 - d}" stroke="{WRONG}" stroke-width="2.5" stroke-linecap="round"/>')
    s.append(text(lx + 16, ly2, "incorrect report", 13, INK2))
    lx += 140
    s.append(f'<line x1="{lx + 6}" y1="{ly2 - 11}" x2="{lx + 6}" y2="{ly2 + 1}" stroke="{MUTED}" stroke-width="2" stroke-linecap="round"/>')
    s.append(text(lx + 16, ly2, "check skipped by bump guard", 13, INK2))

    s.append("</svg>")
    return "\n".join(s), right, wrong


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--log", default="GA6/data/raw/test1.txt")
    p.add_argument("--out", default="GA6/figures/figure1_move_trials.svg")
    a = p.parse_args()
    svg, right, wrong = build(a.log)
    os.makedirs(os.path.dirname(a.out), exist_ok=True)
    with open(a.out, "w", encoding="utf-8") as f:
        f.write(svg)
    print(f"wrote {a.out}: {right} correct and {wrong} incorrect reports plotted")


if __name__ == "__main__":
    main()
