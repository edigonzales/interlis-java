#!/usr/bin/env python3
"""Run only P4 direct geometry and P5 phase diagnostics against P6 installations."""

import argparse
import csv
import os
from pathlib import Path
import shlex
import subprocess

from benchmark import INSTALL, TOOLS, VM, interval, original_root, relocate, root, sha256, spread
from replay import manifest

ROOT = root()
P4 = ROOT / "p4/p44"
P4_CASES = (
    ("strips", 1024, 360, 720, 2, 4, "VALID"),
    ("combs", 128, 240, 360, 2, 4, "VALID"),
    ("neighbours", 16, 600, 2200, 2, 34, "VALID"),
    ("disjoint-multi", 256, 90, 90, 0, 0, "VALID"),
    ("gap", 256, 160, 240, 2, 514, "INVALID"),
)
PHASE_CASES = ("so-buildings-mvstore", "so-geology-mvstore", "fff-ag-complete-mvstore")
PHASES = ("start", "headers", "plan", "session", "ingest", "finish", "report", "closed", "cleanup")


def pairs():
    for pair in range(1, 11):
        for lane in "BC" if pair % 2 else "CB":
            yield pair, lane, pair > 2


def summarize(writer, cell, metrics, values):
    for name, offset in metrics:
        b, c = ([row[offset] for row in values[lane]] for lane in "BC")
        if min(b + c) <= 0 or len(b) != 8 or len(c) != 8:
            raise ValueError(f"Invalid or incomplete metric {name} for {cell}")
        stats = [value for lane in (b, c) for value in spread(lane)]
        writer.writerow((cell, name, *stats, *interval(list(zip(b, c)))))


def java_probe(sample, clazz_and_args, classpath, java, env, wrapper=None):
    sample.mkdir(parents=True)
    direct = [str(java / "java"), *VM, "-cp", classpath, *clazz_and_args]
    timed = ([str(wrapper), str(sample), "300", "java", *direct[1:]] if wrapper else
             ["perl", "-e", "alarm shift; exec @ARGV or die $!", "300", *direct])
    (sample / "command.txt").write_text(shlex.join(timed) + "\n")
    raw = sample / "out.tsv"
    with raw.open("xb") as out, (sample / "stderr.log").open("xb") as err:
        subprocess.run(timed, env=env, stdout=out, stderr=err, check=True, timeout=330)
    return raw.read_text()


def direct(out, classpaths, java, env, wrapper):
    with (out / "runs.tsv").open("x") as raw, (out / "ratios.tsv").open("x") as ratios:
        records = csv.writer(raw, delimiter="\t", lineterminator="\n")
        stats = csv.writer(ratios, delimiter="\t", lineterminator="\n")
        records.writerow(("cell", "pair", "lane", "scored", "operations", "elapsed_ns", "allocated_bytes",
                          "opens", "delivered", "visits", "status"))
        stats.writerow(("cell", "metric", "B_median", "B_min", "B_max", "C_median", "C_min", "C_max", "R", "L", "U"))
        for case, size, warmups, ops, opens, delivered, status in P4_CASES:
            cell = f"{case}-{size}"
            argv = ["ValidatorAreaProbe", case, str(size), str(warmups), str(ops)]
            archived = (P4 / "direct" / cell / "01-C.out").read_text().split()
            values = {"B": [], "C": []}
            for pair, lane, scored in pairs():
                sample = out / cell / f"{pair:02d}-{lane}"
                fields = java_probe(sample, argv, classpaths[lane], java, env, wrapper).split()
                if len(fields) != 9 or fields[:3] != [case, str(size), str(ops)] or fields[-1] != status:
                    raise ValueError(f"Unexpected direct result: {sample}: {fields}")
                elapsed, allocated, observed_opens, observed_delivered, visits = map(int, fields[3:8])
                if min(elapsed, allocated, visits) <= 0 or (observed_opens, observed_delivered) != (opens * ops, delivered * ops):
                    raise ValueError(f"Invalid direct counters: {sample}: {fields}")
                if visits != int(archived[7]):
                    raise ValueError(f"Direct visit count differs from P4: {sample}: {visits} vs {archived[7]}")
                records.writerow((cell, pair, lane, scored, *fields[2:]))
                raw.flush()
                if scored:
                    values[lane].append((elapsed / ops, allocated / ops))
            summarize(stats, cell, (("ns_per_op", 0), ("allocated_bytes_per_op", 1)), values)
            ratios.flush()
            print(cell, flush=True)


def phase(out, classpaths, java, env, wrapper, mode, selected):
    with (out / "runs.tsv").open("x") as raw, (out / "ratios.tsv").open("x") as ratios:
        records = csv.writer(raw, delimiter="\t", lineterminator="\n")
        stats = csv.writer(ratios, delimiter="\t", lineterminator="\n")
        records.writerow(("cell", "pair", "lane", "scored", "phase", "elapsed_ns", "allocated_bytes", "heap_used",
                          "heap_committed", "live_heap_bytes", "store_entries", "store_bytes", "disk_bytes", "peak_disk_bytes"))
        stats.writerow(("cell", "metric", "B_median", "B_min", "B_max", "C_median", "C_min", "C_max", "R", "L", "U"))
        for cell in selected:
            values = {"B": [], "C": []}
            stores = {}
            phase_dir = ROOT / "p5/profiles" / cell / "natural"
            frozen = shlex.split(relocate((phase_dir / "command.txt").read_text(), original_root(ROOT), ROOT))
            argv = frozen[frozen.index("guru.interlis.validation.PhaseMemoryProbe"):]
            sdk_report = relocate((P4 / "sdk-all" / cell / "C-report.tsv").read_text(), original_root(ROOT), ROOT)
            for pair, lane, scored in pairs():
                if mode == "live" and pair > 2:
                    break
                sample = out / cell / f"{pair:02d}-{lane}"
                temp = Path("/tmp/validator-store") if wrapper else sample / "temp"
                args = [*argv[:4], str(temp), *argv[5:]]
                if mode == "live":
                    args.insert(0, "-DmeasureLive=true")
                text = java_probe(sample, args, classpaths[lane], java, env, wrapper)
                if not wrapper:
                    temp.rmdir()
                lines = text.splitlines(keepends=True)
                if "".join(line for line in lines if line.startswith(("report\t", "unchecked\t"))) != sdk_report:
                    raise ValueError(f"Unexpected full SDK report: {sample}")
                stages = {fields[1]: tuple(map(int, fields[3:12])) for line in lines if line.startswith("phase\t")
                          for fields in (line.split("\t"),)}
                if tuple(stages) != PHASES:
                    raise ValueError(f"Missing or unordered phases: {sample}: {list(stages)}")
                names = ("ingest", "finish", "cleanup")
                key = tuple(stages[name][5:7] for name in names)
                if key != stores.setdefault(cell, key):
                    raise ValueError(f"Logical store use changed: {sample}: {key} vs {stores[cell]}")
                if mode == "live" and not all(stages[name][4] > 0 for name in names):
                    raise ValueError(f"No measured live heap: {sample}")
                records.writerows((cell, pair, lane, scored, stage, *data) for stage, data in stages.items())
                raw.flush()
                if scored:
                    ingest = stages["ingest"][1]
                    finish = stages["finish"][1]
                    values[lane].append((ingest, finish, ingest + finish))
            if mode == "phase":
                summarize(stats, cell, (("ingest_bytes", 0), ("finish_bytes", 1), ("ingest_finish_bytes", 2)), values)
                ratios.flush()
            print(cell, flush=True)


def state(tree, install):
    revision = subprocess.check_output(["git", "-C", tree, "rev-parse", "HEAD"], text=True)
    changes = subprocess.check_output(["git", "-C", tree, "diff", "--binary", "HEAD"], text=True)
    files = [install / "bin/interlis-validator", *sorted((install / "lib").glob("*.jar"))]
    hashes = manifest(install, files)
    return revision, changes, hashes


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("mode", choices=("direct", "phase", "live"))
    cli.add_argument("output", type=Path)
    cli.add_argument("baseline", type=Path)
    cli.add_argument("candidate", type=Path)
    cli.add_argument("--wrapper", type=Path)
    cli.add_argument("--cases", choices=PHASE_CASES, nargs="+", default=PHASE_CASES)
    args = cli.parse_args()
    out = args.output.resolve()
    out.mkdir()
    java = Path(os.environ["JAVA_HOME"]).resolve() / "bin"
    env = {key: value for key, value in os.environ.items() if key not in
           ("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS", "INTERLIS_VALIDATOR_OPTS")}
    env.update(LC_ALL="C", TZ="UTC")
    wrapper = args.wrapper.resolve() if args.wrapper else None
    sources = ([TOOLS.parent / "ValidatorAreaProbe.java"] if args.mode == "direct" else
               [TOOLS / "PhaseMemoryProbe.java", TOOLS.parent / "ValidatorStoreProbe.java"])
    (out / "probe.sha256").write_text("".join(f"{sha256(path)}  {path}\n"
                                            for path in [*sources, Path(__file__).resolve()]))
    trees = {"B": args.baseline.resolve(), "C": args.candidate.resolve()}
    if trees["B"] == trees["C"]:
        raise ValueError("Separate B and C worktrees required")
    classpaths, states = {}, {}
    for lane, tree in trees.items():
        install = tree / INSTALL
        states[lane] = state(tree, install)
        revision, changes, hashes = states[lane]
        (out / f"artifacts-{lane}.sha256").write_text(hashes)
        (out / f"revision-{lane}.txt").write_text(revision)
        (out / f"source-{lane}.diff").write_text(changes)
        classes = out / f"classes-{lane}"
        classes.mkdir()
        libs = f"{install}/lib/*"
        command = [str(java / "javac"), "-cp", libs, "-d", str(classes), *map(str, sources)]
        (out / f"compile-{lane}.command").write_text(shlex.join(command) + "\n")
        with (out / f"compile-{lane}.log").open("xb") as log:
            subprocess.run(command, env=env, check=True, stdout=log, stderr=subprocess.STDOUT, timeout=60)
        classpaths[lane] = f"{classes}:{libs}"
    if args.mode == "direct":
        direct(out, classpaths, java, env, wrapper)
    else:
        phase(out, classpaths, java, env, wrapper, args.mode, args.cases)
    for lane, tree in trees.items():
        if state(tree, tree / INSTALL) != states[lane]:
            raise ValueError(f"Product sources or installed distribution changed in {lane}")


if __name__ == "__main__":
    main()
