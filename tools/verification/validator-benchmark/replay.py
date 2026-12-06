#!/usr/bin/env python3
"""Replay frozen P4 commands against P6 installations, with optional untimed pair counters."""

import argparse
import csv
import json
import os
from pathlib import Path
import shlex
import subprocess

from benchmark import INSTALL, TOOLS, original_root, relocate, sha256

CURVE = Path("interlis-validation-jts/src/main/java/guru/interlis/validation/jts/internal/CurveValidity.java")
PROBE = Path("tools/verification/ValidatorStoreProbe.java")
MAIN_GEO = {"geometry", "area-23", "area-24", "without-gaps-24", "fff-ag-complete", "so-buildings", "so-geology"}


def replace_once(source, old, new):
    if source.count(old) != 1:
        raise ValueError(f"Expected exactly one source marker: {old}")
    return source.replace(old, new)


def manifest(directory, files):
    return "".join(f"{sha256(path)}  {path.relative_to(directory)}\n" for path in files)


def shadow(tree, out, java, lib, lane, env):
    source = (tree / CURVE).read_text()
    (out / "CurveValidity.original.java").write_text(source)
    body_start = source.index("    private void selfIntersections(")
    body_end = source.index("        contacts.forEach", body_start)
    body = source[body_start:body_end]
    body = replace_once(body, "                var b = segments.get(j);",
                        """                var b = segments.get(j);
                var probeJoint = P6PairCounts.visit(a.curve(), b.curve(), j == i + 1,
                        closed && i == 0 && j == segments.size() - 1);""")
    kernel = "                var result = CurveIntersections.betweenOverlappingBounds(a.curve(), b.curve(), control.visit());"
    if lane == "C":
        marker = """                    continue;
                }
                // STRtree tests each leaf"""
        body = replace_once(body, marker, "                    P6PairCounts.skipped(probeJoint);\n" + marker)
    body = replace_once(body, kernel, kernel + f"\n                P6PairCounts.kernel(probeJoint, result, {str(lane == 'C').lower()});")
    curve_file = out / CURVE.name
    curve_file.write_text(source[:body_start] + body + source[body_end:])

    probe = (tree / PROBE).read_text()
    (out / "ValidatorStoreProbe.original.java").write_text(probe)
    for phase in ("ingest", "finish"):
        marker = f'            if (observation != null) observation.measure("{phase}", temp);'
        probe = replace_once(probe, marker, f"            guru.interlis.validation.jts.internal.P6PairCounts.report(\"{phase}\");\n" + marker)
    probe_file = out / PROBE.name
    probe_file.write_text(probe)
    classes = out / "classes"
    classes.mkdir()
    count_file = TOOLS / "P6PairCounts.java"
    command = [str(java / "javac"), "-cp", f"{lib}/*", "-d", str(classes),
               str(curve_file), str(probe_file), str(count_file)]
    (out / "javac.command").write_text(shlex.join(command) + "\n")
    (out / "sources.sha256").write_text(manifest(out, sorted(out.glob("*.java"))) +
                                         manifest(TOOLS, [Path(__file__).resolve(), count_file]))
    with (out / "javac.log").open("xb") as log:
        subprocess.run(command, env=env, stdout=log, stderr=subprocess.STDOUT, check=True, timeout=60)
    return f"{classes}:{lib}/*"


def check_cli_report(new, old, root, archived_root, new_root=None):
    def read(path, source_root):
        report = json.loads(relocate(path.read_text(), source_root, root))
        report.pop("version")
        return report
    if read(new, new_root or root) != read(old, archived_root):
        raise ValueError(f"CLI report differs from frozen P4 report: {new}")


def cells(p4, requested, geometry_only):
    with (p4 / "main/timing.tsv").open() as handle:
        rows = [row for row in csv.DictReader(handle, delimiter="\t") if row["pair"] == "1" and row["lane"] == "C"]
    if len(rows) != 31:
        raise ValueError(f"Expected 31 archived cells, got {len(rows)}")
    names = set()
    for row in rows:
        cell = f'{row["workload"]}-{row["backend"]}'
        if requested and cell not in requested or geometry_only and row["workload"] not in MAIN_GEO:
            continue
        names.add(cell)
        yield cell, row
    if requested and names != set(requested):
        raise ValueError(f"Missing archived cells: {set(requested) - names}")


def run(args):
    root, tree, out = (getattr(args, item).resolve() for item in ("root", "tree", "output"))
    p4 = (args.archive or root / "p4/p44").resolve()
    archive_root = args.archive_root.resolve() if args.archive_root else original_root(root)
    install = tree / INSTALL
    launcher = install / "bin/interlis-validator"
    lib = install / "lib"
    java = Path(os.environ["JAVA_HOME"]).resolve() / "bin"
    runtime = ["-Xms256m", "-Xmx2g", "-XX:+UseG1GC"]
    env = {key: value for key, value in os.environ.items() if key not in
           ("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS", "INTERLIS_VALIDATOR_OPTS")}
    env.update(LC_ALL="C", TZ="UTC", JAVA_OPTS=" ".join(runtime))
    env["JAVA_HOME"] = str(java.parent)
    artifact_files = [launcher, *sorted(lib.glob("*.jar"))]
    artifact_hashes = manifest(install, artifact_files)
    out.mkdir()
    (out / "artifacts.sha256").write_text(artifact_hashes)
    (out / "revision.txt").write_text(subprocess.check_output(
        ["git", "-C", tree, "rev-parse", "HEAD"], text=True))
    (out / "working.diff").write_bytes(subprocess.check_output(["git", "-C", tree, "diff", "--binary", "HEAD"]))
    if args.pairs:
        classpath = shadow(tree, out, java, lib, args.lane, env)
    with (out / "checks.tsv").open("x") as checks:
        checks.write("cell\texit\tobjects\tviolations\tcli_report\tsdk_report\tsdk_pair_counts\n")
        for cell, row in cells(p4, args.cells, args.geometry_only):
            sample = out / cell
            sample.mkdir()
            frozen = p4 / "main" / cell / "1-C"
            options = [relocate(option, archive_root, root) for option in
                       (frozen / "command.txt").read_text().splitlines()[1:]]
            if "--temp-dir" in options:
                options[options.index("--temp-dir") + 1] = str(sample / "cli-temp")

            cli_report = "-"
            if args.cli:
                temp = sample / "cli-temp"
                temp.mkdir()
                command = [str(launcher), *options]
                (sample / "cli.command").write_text(shlex.join(command) + "\n")
                report_path = sample / "cli-report.json"
                with report_path.open("xb") as report, (sample / "cli.err").open("xb") as err:
                    result = subprocess.run(command, env=env, stdout=report, stderr=err, timeout=300)
                if result.returncode != int(row["expected_exit"]):
                    raise ValueError(f"CLI exit {result.returncode} for {cell}")
                temp.rmdir()
                check_cli_report(report_path, frozen / "report.json", root, archive_root)
                cli_report = "matches"

            sdk_report = "-"
            pair_counts = "-"
            if args.pairs:
                sdk = [row["expected_objects"], row["expected_violations"], str(sample / "sdk-temp")]
                if row["expected_exit"] == "5":
                    sdk.extend(["--expected-unchecked",
                                "NO_VIOLATION_IN_AVAILABLE_SCOPE predefined:ILI23:METAOBJECT.NameUnique"])
                command = [str(java / "java"), *runtime, "-cp", classpath,
                           "guru.interlis.validator.cli.ValidatorStoreProbe", "coverage", *sdk, *options]
                (sample / "sdk.command").write_text(shlex.join(command) + "\n")
                raw_path = sample / "sdk-raw.tsv"
                with raw_path.open("xb") as raw, (sample / "sdk.err").open("xb") as err:
                    subprocess.run(command, env=env, stdout=raw, stderr=err, timeout=300, check=True)
                (sample / "sdk-temp").rmdir()
                lines = raw_path.read_text().splitlines(keepends=True)
                reports = [line for line in lines if line.startswith(("report\t", "unchecked\t"))]
                expected = relocate((p4 / "sdk-all" / cell / "C-report.tsv").read_text(), archive_root, root)
                if "".join(reports) != expected:
                    raise ValueError(f"SDK report differs from frozen P4 report: {raw_path}")
                sdk_report = "matches"
                pair_rows = [line for line in lines if line.startswith("pairs\t")]
                if [line.split("\t")[1] for line in pair_rows] != ["ingest", "finish"]:
                    raise ValueError(f"Missing pair counters: {raw_path}")
                (sample / "pairs.tsv").write_text("marker\tphase\tvisited\teligible\tskipped\tkernel\n" + "".join(pair_rows))
                pair_counts = "present"
            checks.write(f'{cell}\t{row["expected_exit"]}\t{row["expected_objects"]}\t{row["expected_violations"]}'
                         f"\t{cli_report}\t{sdk_report}\t{pair_counts}\n")
            checks.flush()
            print(f"{cell}\t{cli_report}\t{sdk_report}\t{pair_counts}", flush=True)
    if manifest(install, artifact_files) != artifact_hashes:
        raise ValueError("Installed distribution changed during replay")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("lane", choices=("B", "C"))
    parser.add_argument("root", type=Path, help="benchmark input root on the execution host")
    parser.add_argument("tree", type=Path, help="product worktree with its installed distribution")
    parser.add_argument("output", type=Path)
    parser.add_argument("--archive", type=Path, help="P4.4 evidence directory, defaults to ROOT/p4/p44")
    parser.add_argument("--archive-root", type=Path,
                        help="original benchmark root recorded in archived commands")
    parser.add_argument("--geometry-only", action="store_true")
    parser.add_argument("--cells", nargs="+")
    parser.add_argument("--cli", action="store_true", help="check the unmodified launcher against the P4 report")
    parser.add_argument("--pairs", action="store_true", help="use SDK shadow classes and count eligible pairs")
    options = parser.parse_args()
    if not (options.cli or options.pairs):
        parser.error("select --cli, --pairs, or both")
    run(options)
