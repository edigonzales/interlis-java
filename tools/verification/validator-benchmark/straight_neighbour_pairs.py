"""Compare the same direct local topology operations on two frozen installations."""
import argparse
import csv
import json
import os
from pathlib import Path
import shlex
import subprocess
import sys

from benchmark import INSTALL, TOOLS, VM, interval, manifest, rows, sha256, spread

ALARM = ("perl", "-e", "alarm shift; exec @ARGV or die $!", "300")


def java_home():
    return Path(os.environ["JAVA_HOME"]).resolve()


def environment():
    env = {key: value for key, value in os.environ.items()
           if key not in {"JAVA_OPTS", "INTERLIS_VALIDATOR_OPTS", "JAVA_TOOL_OPTIONS",
                          "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS"}}
    return dict(env, LC_ALL="C", TZ="UTC")


def require(condition, message):
    if not condition:
        raise ValueError(message)


def source_state(tree):
    def git(*args):
        return subprocess.check_output(["git", "-C", tree, *args], text=True).strip()
    return {"path": str(tree), "head": git("rev-parse", "HEAD"), "tree": git("rev-parse", "HEAD^{tree}"),
            "diff": git("diff", "--binary", "HEAD"), "status": git("status", "--porcelain")}


def installed_manifest(tree):
    install = tree / INSTALL
    jars = sorted((install / "lib").glob("*.jar"))
    require(jars, f"No installed JARs in {install}")
    return manifest(install, [install / "bin/interlis-validator", *jars])


SHAPES = (('footprint', 10, 40_000, 80_000), ('outline', 256, 2_000, 4_000))
WARMUP_PAIRS, SCORED_PAIRS = 2, 8


def compile_probe(output, trees):
    source = TOOLS / 'StraightNeighbourProbe.java'
    (output / 'sources.sha256').write_text(''.join(f'{sha256(path)}  {path}\n'
                                                 for path in (source, Path(__file__))))
    states = {}
    classpaths = {}
    for lane, tree in trees.items():
        states[lane] = dict(**source_state(tree), artifacts=installed_manifest(tree))
        lib = tree / INSTALL / 'lib'
        classes = output / f'classes-{lane}'
        classes.mkdir()
        command = [str(java_home() / 'bin/javac'), '-cp', f'{lib}/*', '-d', str(classes), str(source)]
        (output / f'compile-{lane}.txt').write_text(shlex.join(command) + '\n')
        subprocess.run(command, env=environment(), check=True, timeout=60)
        classpaths[lane] = f'{classes}:{lib}/*'
    (output / 'installations.json').write_text(json.dumps(states, indent=2) + '\n')
    return states, classpaths


def sample(output, classpath, shape, segments, warmups, operations):
    argv = [*ALARM, str(java_home() / 'bin/java'), *VM, '-cp', classpath,
            'StraightNeighbourProbe', shape, str(warmups), str(operations)]
    process = os.environ.get('VALIDATOR_BENCHMARK_PROCESS')
    if process:
        argv = [process, str(output), '300', 'java', *argv[len(ALARM) + 1:]]
    (output / 'command.txt').write_text(shlex.join(argv) + '\n')
    with (output / 'stderr.log').open('xb') as err:
        text = subprocess.check_output(argv, env=environment(), stderr=err, timeout=310, text=True)
    (output / 'output.tsv').write_text(text)
    fields = text.strip().split('\t')
    require(len(fields) == 8 and fields[0] == shape and fields[-1] == 'VALID', fields)
    require(tuple(map(int, fields[1:4])) == (segments, warmups, operations), fields)
    elapsed, allocated, visits = map(int, fields[4:7])
    require(min(elapsed, allocated, visits) > 0, fields)
    return elapsed, allocated, visits


def summarize(directory, stream):
    raw = rows(directory / "runs.tsv")
    writer = csv.writer(stream, delimiter="\t", lineterminator="\n")
    writer.writerow(("shape", "metric", "pairs", "control_median_per_operation",
                     "variant_median_per_operation", "R", "L", "U", "control_min", "control_max",
                     "variant_min", "variant_max"))
    lanes = ("control", "variant")
    require(len(raw) == len(SHAPES) * (WARMUP_PAIRS + SCORED_PAIRS) * 2, "Incomplete ring results")
    for shape, segments, warmups, operations in SHAPES:
        data = [row for row in raw if row["shape"] == shape]
        order = [(pair, lane) for pair in range(1, WARMUP_PAIRS + SCORED_PAIRS + 1)
                 for lane in (lanes if pair % 2 else reversed(lanes))]
        require([(int(row["pair"]), row["lane"]) for row in data] == order, shape)
        require(len({row["visits"] for row in data}) == 1, f"Visit count differs in {shape}")
        for row in data:
            require((int(row["segments"]), int(row["warmups"]), int(row["operations"])) ==
                    (segments, warmups, operations), row)
            require(row["scored"] == str(int(row["pair"]) > WARMUP_PAIRS), row)
        for metric in ("elapsed_ns", "allocated_bytes"):
            old, new = ([int(row[metric]) / operations for row in data
                         if row["lane"] == lane and row["scored"] == "True"] for lane in lanes)
            bm, bl, bu = spread(old)
            cm, cl, cu = spread(new)
            writer.writerow((shape, metric, SCORED_PAIRS, bm, cm, *interval(list(zip(old, new))),
                             bl, bu, cl, cu))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path, help="new output directory with runs.tsv and summary.tsv")
    parser.add_argument("baseline", type=Path, nargs="?", help="baseline worktree with an installed validator")
    parser.add_argument("candidate", type=Path, nargs="?", help="candidate worktree with an installed validator")
    parser.add_argument("--from-runs", action="store_true", help="summarize an existing local runs.tsv without running Java")
    args = parser.parse_args()
    output = args.directory.resolve()
    if args.from_runs:
        if args.baseline or args.candidate:
            parser.error("--from-runs takes only the existing output directory")
        summarize(output, sys.stdout)
        return
    if not args.baseline or not args.candidate:
        parser.error("choose two separate product worktrees")
    trees = {"control": args.baseline.resolve(), "variant": args.candidate.resolve()}
    require(trees["control"] != trees["variant"], "separate worktrees required")
    output.mkdir()
    states, classpaths = compile_probe(output, trees)
    with (output / "runs.tsv").open("x", newline="") as raw:
        writer = csv.writer(raw, delimiter="\t", lineterminator="\n")
        writer.writerow(("shape", "segments", "warmups", "operations", "pair", "lane", "scored",
                         "elapsed_ns", "allocated_bytes", "visits"))
        for shape, segments, warmups, operations in SHAPES:
            for pair in range(1, WARMUP_PAIRS + SCORED_PAIRS + 1):
                for lane in (trees if pair % 2 else reversed(trees)):
                    run = output / f"{shape}-{pair:02}-{lane}"
                    run.mkdir()
                    observation = sample(run, classpaths[lane], shape, segments, warmups, operations)
                    writer.writerow((shape, segments, warmups, operations, pair, lane, pair > WARMUP_PAIRS, *observation))
                    raw.flush()
    for lane, tree in trees.items():
        require(dict(**source_state(tree), artifacts=installed_manifest(tree)) == states[lane],
                ("installation or source changed", tree))
    with (output / "summary.tsv").open("x") as report:
        summarize(output, report)


if __name__ == "__main__":
    main()
