#!/usr/bin/env python3
"""Export compact per-process and per-operation raw benchmark evidence."""
import argparse
import csv
import json
from pathlib import Path

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("kind", choices=("process", "detail"))
parser.add_argument("output", type=Path)
parser.add_argument("series", type=Path, nargs="+")
args = parser.parse_args()

with args.output.open("w", newline="") as output:
    writer = csv.writer(output, lineterminator="\n")
    if args.kind == "process":
        writer.writerow(("series", "scenario", "variant", "trial", "warmup", "wallNanos",
                         "userMillis", "systemMillis", "peakRssBytes", "exit", "httpRequests"))
    else:
        writer.writerow(("series", "scenario", "variant", "trial", "warmup", "operation",
                         "count", "inputBytes", "allocatedBytes", "cpuNanos", "wallNanos"))
    for directory in args.series:
        for line in (directory / "runs.jsonl").read_text().splitlines():
            row = json.loads(line)
            case, variant, trial, warmup = (row[key] for key in ("case", "compiler", "trial", "warmup"))
            prefix = (directory.name, case, variant, trial, warmup)
            if args.kind == "process":
                writer.writerow((*prefix, round(row["seconds"] * 10**9), round(row["user"] * 1000),
                                 round(row["system"] * 1000), row["peakRssBytes"], row["exit"],
                                 len(row["http"])))
            elif variant != "ili2c":
                mode = "warmup" if warmup else "run"
                log = directory / variant / f"{case}-{mode}-{trial}.log"
                for entry in log.read_text().splitlines():
                    if entry.startswith("CONTENT,"):
                        writer.writerow((*prefix, *entry.split(",")[1:]))
