#!/usr/bin/env python3
"""Report quantitative P6 screening or Linux main-matrix gates from retained evidence."""

import argparse
import csv
import math
from pathlib import Path
import sys

from benchmark import cgroup_sections, interval, root

BENCH = root()
P4_TIMING = BENCH / "p4/p44/main/timing.tsv"
B_PAIRS = BENCH / "p6/mac-b/pairs/summary.tsv"
TARGETS = (("so-buildings", "mvstore"), ("so-geology", "mvstore"), ("fff-ag-complete", "mvstore"))
SCREEN = set(TARGETS) | {("scalar-23", "memory"), ("area-24", "mvstore"), ("geometry", "memory")}
SINGLEPASS = {("scalar-23", "local"), ("scalar-24", "local")}


def rows(path):
    with Path(path).open() as source:
        return list(csv.DictReader(source, delimiter="\t"))


def ratio(row):
    if any(not row.get(key) for key in ("R", "L", "U")):
        raise ValueError("Paired P6 summary with R, L and U required")
    result = tuple(float(row[key]) for key in ("R", "L", "U"))
    if not all(math.isfinite(x) and x > 0 for x in result) or not result[1] <= result[0] <= result[2]:
        raise ValueError(f"Invalid ratio: {row}")
    return result


def decision(data, point, upper):
    r, l, u = data
    if r <= point and u <= upper:
        return "PASS"
    if l > upper or r > point and u <= upper:
        return "FAIL"
    return "OFFEN"


def collective(statuses, minimum):
    if statuses.count("PASS") >= minimum:
        return "PASS"
    return "FAIL" if len(statuses) - statuses.count("FAIL") < minimum else "OFFEN"


def cgroup_snapshot(path):
    sections = cgroup_sections(path)
    peak = int(sections["memory.peak"][0])
    groups = {
        section: {key: int(value) for key, value in map(str.split, sections[section])}
        for section in ("memory.events", "cpu.stat")
    }
    return peak, sum(groups["memory.events"].get(name, 0) for name in ("oom", "oom_kill", "oom_group_kill")), groups["cpu.stat"]["nr_throttled"]


def cgroup_status(directory, cell, pairs):
    if not directory:
        return "OFFEN", None, "cgroup evidence not supplied"
    peaks = {"B": [], "C": []}
    oom = {"B": 0, "C": 0}
    throttle = {"B": 0, "C": 0}
    scored_throttle = {"B": 0, "C": 0}
    try:
        for pair in range(1, pairs + 3):
            for lane in oom:
                sample = directory / "-".join(cell) / f"{pair}-{lane}"
                before = cgroup_snapshot(sample / "cgroup-before.txt")
                after = cgroup_snapshot(sample / "cgroup-after.txt")
                if any(end < start for start, end in zip(before, after)):
                    raise ValueError(f"cgroup counters decreased within {sample}")
                oom[lane] += after[1] - before[1]
                throttle[lane] += after[2] - before[2]
                if pair > 2:
                    peaks[lane].append(after[0])
                    scored_throttle[lane] += after[2] - before[2]
    except FileNotFoundError as problem:
        return "OFFEN", None, f"cgroup snapshot missing: {problem.filename}"
    data = interval(list(zip(peaks["B"], peaks["C"])))
    finding = f'OOM deltas B/C={oom["B"]}/{oom["C"]}; throttled periods B/C={throttle["B"]}/{throttle["C"]}'
    finding += f'; scored B/C={scored_throttle["B"]}/{scored_throttle["C"]}'
    candidate_only_throttle = scored_throttle["C"] > 0 and scored_throttle["B"] == 0
    if oom["B"] or oom["C"] or candidate_only_throttle or data[1] > 1.05:
        return "OFFEN", data, finding
    if data[0] > 1.05:
        finding += "; elevated peak point estimate with unresolved interval"
    return "PASS", data, finding


def basic_dataset(path):
    data = {}
    for row in rows(path):
        key = ((row["workload"], row["backend"]), row["metric"])
        if key in data:
            raise ValueError(f"Duplicate summary row: {key}")
        data[key] = ratio(row)
    return data


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("mode", choices=("screen", "main"))
    cli.add_argument("summary", type=Path, help="P6 results.py TSV")
    cli.add_argument("--ring", type=Path, help="P5.3-style ring summary.tsv")
    cli.add_argument("--phase", type=Path, help="support_samples.py phase ratios.tsv")
    cli.add_argument("--cgroup", type=Path, help="P6 dataset timing directory")
    args = cli.parse_args()
    score = basic_dataset(args.summary)
    screen = args.mode == "screen"
    matrix = {tuple((row["workload"], row["backend"])) for row in rows(P4_TIMING)
              if row["pair"] == "1" and row["lane"] == "C"}
    if len(matrix) != 31:
        raise ValueError("Unexpected frozen P4 matrix")
    expected = {(cell, metric) for cell in (SCREEN if screen else matrix)
                for metric in ("seconds", "rss_mib")}
    singlepass = {(cell, "seconds") for cell in SINGLEPASS}
    if screen and singlepass <= score.keys():
        for key in singlepass:
            del score[key]
    if not screen:
        expected |= singlepass
    if score.keys() != expected:
        raise ValueError(f"Missing score rows {expected - score.keys()}, unexpected {score.keys() - expected}")
    eligible = {row["cell"] for row in rows(B_PAIRS) if int(row["eligible"]) > 0}
    phase = ({row["cell"]: ratio(row) for row in rows(args.phase) if row["metric"] == "ingest_finish_bytes"}
             if args.phase else {})
    if args.phase and phase.keys() != {"-".join(cell) for cell in TARGETS}:
        raise ValueError("M2 requires phase allocation in all three frozen MVStore target cells")

    output = csv.writer(sys.stdout, delimiter="\t", lineterminator="\n")
    output.writerow(("gate", "cell", "decision", "R", "L", "U", "evidence"))
    final = []

    def say(gate, cell, status, data=None, note="", overall=True):
        output.writerow((gate, "/".join(cell) if isinstance(cell, tuple) else cell, status,
                         *(data if data else ("", "", "")), note))
        if overall:
            final.append(status)

    if screen:
        ring = {(row["shape"], row["metric"]): ratio(row) for row in rows(args.ring)} if args.ring else {}
        required_rings = {(shape, metric) for shape in ("footprint", "outline")
                          for metric in ("elapsed_ns", "allocated_bytes")}
        if args.ring and ring.keys() != required_rings:
            raise ValueError("Screen requires both ring timings and both ring allocation samples")
        for shape, metric in sorted(required_rings):
            time = metric == "elapsed_ns"
            data = ring.get((shape, metric))
            limits = (0.80, 0.95) if time else (0.75, 0.90)
            say("T1" if time else "A1", shape, decision(data, *limits) if data else "OFFEN", data)
        points = [score[cell, "seconds"][0] for cell in TARGETS]
        early = points and sum(value <= 0.95 for value in points) >= 2 and max(points) <= 1.02
        say("Screen_time_goal", "three MVStore targets", "PASS" if early else "FAIL", note=f"C/B points: {points}")
        regressions = []
        for (cell, metric), data in score.items():
            if metric == "rss_mib":
                point, upper = (1.00 if cell in TARGETS else 1.02), 1.05
            else:
                point, upper = (1.02 if cell == ("scalar-23", "memory") else 1.00), 1.02
            status = decision(data, point, upper)
            if data[1] > 1.02:
                regressions.append((cell, metric))
                status = "FAIL"
            say(f"Screen_{metric}", cell, status, data,
                f"8-pair indication against R<={point:.2f} and U<={upper:.2f}; full gate requires its specified series",
                overall=False)
        say("Screen_regression", "all six cells", "FAIL" if regressions else "PASS",
            note=f"Interval entirely above R=1.02: {regressions}")
    else:
        qualifications = [decision(score[cell, "seconds"], 0.95, 1.0) for cell in TARGETS]
        say("T2_improvement", "three MVStore targets", collective(qualifications, 2), note=str(qualifications))
        for (cell, metric), data in score.items():
            if metric == "rss_mib":
                say("M1", cell, decision(data, 1.0 if cell in TARGETS else 1.02, 1.05), data,
                    "measured RSS increase" if data[1] > 1 else "")
            else:
                group = "T2" if cell in TARGETS else "T3" if "-".join(cell) in eligible else "T4"
                say(group, cell, decision(data, 1.02 if group == "T4" else 1.0, 1.02), data)

    rss = [score[cell, "rss_mib"] for cell in TARGETS]
    allocation = [phase["-".join(cell)] for cell in TARGETS] if phase else []
    for metric, values, count in (("RSS", rss, 1), ("allocation", allocation, 2)):
        if not values:
            say("M2_" + metric, "three MVStore targets", "OFFEN", note="allocation evidence unavailable")
            continue
        if screen:
            support = sum(value[0] <= 0.95 for value in values)
            possible = sum(value[1] <= 0.95 for value in values)
            status = "PASS" if support >= count else "OFFEN" if possible >= count else "FAIL"
            say("Screen_M2_" + metric, "three MVStore targets", status,
                note=f"{support} point estimates at or below 0.95; {possible} intervals admit 0.95; requires {count}")
        else:
            confirmations = [decision(value, 0.95, 1.0) for value in values]
            say("M2_" + metric, "three MVStore targets", collective(confirmations, count), note=str(confirmations))

    for cell in sorted(SCREEN if screen else matrix):
        status, data, note = cgroup_status(args.cgroup, cell, 8 if screen else 20)
        say("cgroup", cell, status, data, note)
    verdict = collective(final, len(final))
    say("Screen_quantitative" if screen else "Main_quantitative", "all evaluated", verdict,
        note="Numerical result only; the applicable independent review, functional/structural and remaining measurement gates are separate.")
    return {"PASS": 0, "FAIL": 1, "OFFEN": 2}[verdict]


if __name__ == "__main__":
    sys.exit(main())
