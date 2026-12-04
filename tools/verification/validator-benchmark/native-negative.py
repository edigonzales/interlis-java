"""Replay the four archived P4 native AREA/Gap negative CLI controls."""

import argparse
from pathlib import Path
import subprocess

from benchmark import TOOLS, original_root, relocate, root

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("launcher", type=Path)
parser.add_argument("output", type=Path)
args = parser.parse_args()
bench = root()
original = original_root(bench)
output = args.output.resolve()
output.mkdir()
for case in ("area-23-Parcel-overlap", "area-24-MultiParcel-overlap", "without-gaps-missing", "without-gaps-where"):
    sample = output / case
    sample.mkdir()
    frozen = bench / "p4/p44/reference/controls" / case / "control-C"
    command = relocate((frozen / "command.txt").read_text(), original, bench).splitlines()
    launcher = next(i for i, arg in enumerate(command) if arg.endswith("/bin/interlis-validator"))
    observed = sample / "report.json"
    with observed.open("xb") as out, (sample / "stderr.log").open("xb") as err:
        result = subprocess.run([TOOLS / "run-process.sh", sample, "300", args.launcher.resolve(),
                                 *command[launcher + 1:]], stdout=out, stderr=err, timeout=330)
    (sample / "exit.txt").write_text(f"{result.returncode}\n")
    if result.returncode != 1 or observed.read_text() != relocate((frozen / "stdout.log").read_text(), original, bench):
        raise ValueError(f"Native negative report differs from the frozen result: {case}")
    print(f"{case}\tcompleted\tP4 report matches")
