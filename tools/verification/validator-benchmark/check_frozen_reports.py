#!/usr/bin/env python3
"""Check retained P6 CLI, SDK and Singlepass reports against P4.4 without rerunning Java."""

import argparse
import csv
from pathlib import Path

from benchmark import original_root, relocate, root
from replay import check_cli_report


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("main", type=Path, help="P6 timing directory with validated runs.tsv")
    cli.add_argument("sdk", type=Path, help="P6 validator-coverage.sh replay directory")
    cli.add_argument("--paired", action="store_true")
    cli.add_argument("--archived-p4-layout", action="store_true", help=argparse.SUPPRESS)
    cli.add_argument("--p4", type=Path)
    cli.add_argument("--report-root", type=Path,
                     help="input root in new reports (default: original recorded root)")
    options = cli.parse_args()
    if options.archived_p4_layout and not options.paired:
        cli.error("--archived-p4-layout requires --paired")
    bench = root()
    historical = original_root(bench)
    report_root = options.report_root.resolve() if options.report_root else historical
    main, sdk, frozen = options.main, options.sdk, options.p4 or bench / "p4/p44"
    with (frozen / "main/timing.tsv").open() as stream:
        workloads = {f'{row["workload"]}-{row["backend"]}' for row in csv.DictReader(stream, delimiter="\t")
                     if row["pair"] == "1" and row["lane"] == "C"}
    if len(workloads) != 31:
        raise ValueError(f"Expected 31 frozen workloads, got {len(workloads)}")
    lanes = "BC" if options.paired else "B"
    total_pairs = 22 if options.paired else 4
    expected = {(cell, lane, pair) for cell in workloads for lane in lanes for pair in range(1, total_pairs + 1)}
    with (main / "runs.tsv").open() as stream:
        for row in csv.DictReader(stream, delimiter="\t"):
            cell = f'{row["workload"]}-{row["backend"]}'
            lane, pair = row["lane"], int(row["pair"])
            expected.remove((cell, lane, pair))
            if row["valid"] != "true":
                raise ValueError(f"Invalid sample: {row}")
            check_cli_report(main / cell / f"{pair}-{lane}/report.json",
                             frozen / "main" / cell / "1-C/report.json", bench, historical, report_root)
    if expected:
        raise ValueError(f"Missing CLI results: {sorted(expected)}")

    for cell in sorted(workloads):
        reference = relocate((frozen / "sdk-all" / cell / "C-report.tsv").read_text(), historical, bench)
        for lane in lanes:
            actual = sdk / cell / f"{lane}-report.tsv"
            if relocate(actual.read_text(), report_root, bench) != reference:
                raise ValueError(f"SDK report differs from P4: {actual}")
        print(f"{cell}\tCLI/SDK match\t{total_pairs * len(lanes)} CLI reports\t{len(lanes)} SDK reports")

    for version in ("23", "24"):
        reference = relocate((frozen / "main/singlepass" / f"{version}-C.report").read_text(), historical, bench)
        if options.archived_p4_layout:
            names = [f"{version}-{lane}.report" for lane in lanes]
        else:
            names = [f"{version}-{pair}-{lane}.report"
                     for pair in range(1, total_pairs + 1) for lane in lanes]
        for name in names:
            actual = main / "singlepass" / name
            if relocate(actual.read_text(), report_root, bench) != reference:
                raise ValueError(f"Singlepass report differs from P4: {actual}")
        print(f"scalar-{version}-local\tSinglepass matches\t{len(names)} reports")


if __name__ == "__main__":
    main()
