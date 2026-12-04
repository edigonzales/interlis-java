"""Observe store sizes in separate, unscored Linux replays of the six real disk cells."""
import csv
import json
import os
from pathlib import Path
import subprocess
import sys

from benchmark import TOOLS, original_root, relocate
from capacity import INSTALL, P6


archive = P6.parent / "p4/p44/main"
if len(sys.argv) != 2:
    raise SystemExit("expected a new evidence directory under p6")
output = Path(sys.argv[1]).resolve()
if P6 not in output.parents:
    raise SystemExit("expected a new evidence directory under p6")
output.mkdir()
env = dict(os.environ, VALIDATOR_BENCHMARK_OBSERVE_STORE="1")
launcher = INSTALL / "bin/interlis-validator"
with (output / "summary.tsv").open("x") as summary:
    rows = csv.writer(summary, delimiter="\t", lineterminator="\n")
    rows.writerow(("cell", "samples", "logical_peak_bytes", "allocated_peak_bytes"))
    for workload in ("so-buildings", "so-geology", "fff-ag-complete"):
        for backend in ("mvstore", "file-pool"):
            cell = f"{workload}-{backend}"
            archived = archive / cell / "1-C"
            sample = output / cell
            sample.mkdir()
            args = relocate((archived / "command.txt").read_text(), original_root(P6.parent), P6.parent).splitlines()[1:]
            args[args.index("--temp-dir") + 1] = str(sample / "temp")
            expected = relocate((archived / "report.json").read_text(), original_root(P6.parent), P6.parent)
            with (sample / "report.json").open("xb") as stdout, (sample / "stderr.log").open("xb") as stderr:
                completed = subprocess.run(
                    [TOOLS / "run-process.sh", sample, "300", launcher, *args],
                    env=env, stdout=stdout, stderr=stderr, timeout=330,
                )
            if (completed.returncode != json.loads(expected)["exitCode"]
                    or (sample / "report.json").read_text() != expected):
                raise RuntimeError(f"{cell} did not match its full archived report")
            with (sample / "store-observations.tsv").open() as trace:
                values = list(csv.DictReader(trace, delimiter="\t"))
            rows.writerow((cell, len(values),
                           max(int(value["logical_bytes"]) for value in values),
                           max(int(value["allocated_bytes"]) for value in values)))
