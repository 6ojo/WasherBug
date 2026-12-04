#!/usr/bin/env python3
"""Extract clean, artifact-free WasherBug vibration traces from raw Arduino logs.

Reads immutable raw serial logs under GA5/data/raw/ and GA6/data/raw/ and writes
compact JSON traces bundled into GA7/haptics-app/app/src/main/assets/traces/.

Cleaning rules:
- Excludes calibration periods ("Calibrating ..." through "Saved ...").
- Excludes firmware bump-skipped windows ("CLASS, bump, skipped").
- Excludes any DATA sample with total_mg > BUMP_MG (150.0 mg).
- Keeps only continuous, verified machine-only segments:
  - Washer: GA5/data/raw/testing_1.txt, 11:27:43..11:29:24 (wash/agitate only;
    no rinse or spin).
  - Dryer:  GA6/data/raw/test1.txt, 19:26:28..19:27:39 (drying stack only,
    after settling and hysteresis transition).
"""

from __future__ import annotations

import json
import pathlib
import re
from dataclasses import dataclass

BUMP_MG = 150.0

LINE_RE = re.compile(r"^(\d{2}:\d{2}:\d{2})\.(\d+)\s*->\s*(.*)$")


@dataclass
class SegmentSpec:
    trace_id: str
    title: str
    phase: str
    source_relpath: str
    source_label: str
    start_hms: str
    end_hms: str
    output_filename: str


SEGMENTS = [
    SegmentSpec(
        trace_id="washer",
        title="Washer",
        phase="Wash agitation",
        source_relpath="GA5/data/raw/testing_1.txt",
        source_label="GA5 test 1",
        start_hms="11:27:43",
        end_hms="11:29:24",
        output_filename="washer_trace.json",
    ),
    SegmentSpec(
        trace_id="dryer",
        title="Dryer",
        phase="Drying",
        source_relpath="GA6/data/raw/test1.txt",
        source_label="GA6 test 1",
        start_hms="19:26:28",
        end_hms="19:27:39",
        output_filename="dryer_trace.json",
    ),
]


def hms_to_seconds(hms: str, ms_str: str = "0") -> float:
    h, m, s = (int(p) for p in hms.split(":"))
    ms = int(ms_str) / (10 ** len(ms_str)) if ms_str else 0.0
    return h * 3600 + m * 60 + s + ms


def normalize_label(raw: str) -> str:
    lowered = raw.strip().lower()
    if "wash" in lowered:
        return "washing"
    if "dry" in lowered:
        return "drying"
    if "idle" in lowered:
        return "idle"
    if "rinse" in lowered:
        return "rinsing"
    if "spin" in lowered:
        return "spinning"
    return lowered


def parse_segment(repo_root: pathlib.Path, spec: SegmentSpec) -> dict:
    log_path = repo_root / spec.source_relpath
    lines = log_path.read_text(encoding="utf-8", errors="replace").splitlines()

    start_sec = hms_to_seconds(spec.start_hms)
    end_sec = hms_to_seconds(spec.end_hms) + 0.999

    in_calibration = False
    raw_samples: list[dict] = []
    # Pending samples waiting for the 3-second classifier decision at window end
    pending_indices: list[int] = []
    last_known_label: str | None = None

    for line_no, line in enumerate(lines, start=1):
        match = LINE_RE.match(line)
        if not match:
            continue
        hms, ms_str, body = match.group(1), match.group(2), match.group(3).strip()
        sec = hms_to_seconds(hms, ms_str)

        if body.startswith("Calibrating "):
            in_calibration = True
            continue
        if body.startswith("Saved "):
            in_calibration = False
            continue

        in_window = start_sec <= sec <= end_sec

        if body.startswith("CLASS,"):
            parts = [p.strip() for p in body.split(",")]
            if len(parts) >= 2 and parts[1].lower() == "bump":
                if in_window:
                    raise ValueError(
                        f"Unexpected bump skip inside {spec.trace_id} window at L{line_no}: {line}"
                    )
                pending_indices.clear()
                continue
            if len(parts) >= 3:
                label = normalize_label(parts[2])
                if sec <= end_sec:
                    last_known_label = label
                if in_window:
                    for idx in pending_indices:
                        raw_samples[idx]["label"] = label
                    pending_indices.clear()
            continue

        if body.startswith("Likely "):
            raw_lbl = body.split("(")[0].replace("Likely ", "").strip()
            label = normalize_label(raw_lbl)
            if sec <= end_sec:
                last_known_label = label
            if in_window:
                for idx in pending_indices:
                    raw_samples[idx]["label"] = label
                pending_indices.clear()
            continue

        if not in_window:
            continue

        if in_calibration:
            raise ValueError(
                f"Calibration active inside {spec.trace_id} window at L{line_no}: {line}"
            )

        if body.startswith("DATA,"):
            parts = [p.strip() for p in body.split(",")]
            if len(parts) < 6:
                continue
            x = round(float(parts[1]), 2)
            y = round(float(parts[2]), 2)
            z = round(float(parts[3]), 2)
            total = round(float(parts[4]), 2)
            if total > BUMP_MG:
                raise ValueError(
                    f"Sample exceeds BUMP_MG ({BUMP_MG} mg) in {spec.trace_id} at L{line_no}: {total}"
                )
            sample = {
                "abs_sec": sec,
                "timestamp": hms,
                "x": x,
                "y": y,
                "z": z,
                "total": total,
                "label": None,
            }
            pending_indices.append(len(raw_samples))
            raw_samples.append(sample)

    if not raw_samples:
        raise ValueError(f"No DATA samples extracted for {spec.trace_id}")

    # Any trailing 1-2 samples after the final 3-second CLASS/Likely line take the last reported label
    fallback = last_known_label or ("washing" if spec.trace_id == "washer" else "drying")
    for sample in raw_samples:
        if sample["label"] is None:
            sample["label"] = fallback

    t0 = raw_samples[0]["abs_sec"]
    samples_out = []
    for sample in raw_samples:
        samples_out.append(
            {
                "t": round(sample["abs_sec"] - t0, 2),
                "timestamp": sample["timestamp"],
                "x": sample["x"],
                "y": sample["y"],
                "z": sample["z"],
                "total": sample["total"],
                "label": sample["label"],
            }
        )

    totals = [s["total"] for s in samples_out]
    duration_s = round(samples_out[-1]["t"], 2)
    avg_rate = round((len(samples_out) - 1) / duration_s, 3) if duration_s > 0 else 1.0

    return {
        "id": spec.trace_id,
        "title": spec.title,
        "phase": spec.phase,
        "sourceFile": spec.source_relpath,
        "sourceLabel": spec.source_label,
        "startTimestamp": samples_out[0]["timestamp"],
        "endTimestamp": samples_out[-1]["timestamp"],
        "durationSeconds": duration_s,
        "sampleCount": len(samples_out),
        "sampleRateHz": avg_rate,
        "bumpThresholdMg": BUMP_MG,
        "minTotalMg": round(min(totals), 2),
        "maxTotalMg": round(max(totals), 2),
        "samples": samples_out,
    }


def main() -> None:
    script_dir = pathlib.Path(__file__).resolve().parent
    app_root = script_dir.parent
    repo_root = app_root.parent.parent
    out_dir = app_root / "app" / "src" / "main" / "assets" / "traces"
    out_dir.mkdir(parents=True, exist_ok=True)

    for spec in SEGMENTS:
        trace = parse_segment(repo_root, spec)
        out_path = out_dir / spec.output_filename
        out_path.write_text(json.dumps(trace, indent=2) + "\n", encoding="utf-8")
        labels = sorted({s["label"] for s in trace["samples"]})
        print(
            f"Wrote {out_path.relative_to(repo_root)}: "
            f"{trace['sampleCount']} samples ({trace['startTimestamp']}..{trace['endTimestamp']}, "
            f"{trace['durationSeconds']} s), total_mg {trace['minTotalMg']}..{trace['maxTotalMg']}, "
            f"labels={labels}"
        )


if __name__ == "__main__":
    main()
