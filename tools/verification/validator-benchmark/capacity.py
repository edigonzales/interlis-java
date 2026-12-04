"""Replay B's Linux capacity cases with the frozen P5 scale inputs and complete reports."""
import argparse
import csv
import hashlib
import json
import os
from pathlib import Path
import shlex
import sys
import subprocess

from benchmark import INSTALL as INSTALL_PATH, TOOLS, cgroup_resources, original_root, relocate, root, spread

P6 = root() / "p6"
P5 = P6.parent / "p5"
INPUTS = P5 / "scale-inputs/storage-scale-24"
INSTALL = P6 / "worktrees/linux-b" / INSTALL_PATH
MANIFEST_SHA256 = "881084ae964244157c9b8f50baf24fd8af4bd85c5f0d46a01d710691be1670fc"
TIMEOUT_SECONDS = 1200
BACKENDS = ("mvstore", "file-pool")


def measure(output, launcher, objects, backend, attempt, damaged, observe):
    sample = output / f"{objects}-{attempt:02}-{backend}"
    sample.mkdir()
    expected_exit = int(damaged)
    files = [INPUTS / str(objects) / f"sector-{sector}.xtf" for sector in range(3)]
    files.append(INPUTS / str(objects) / ("sector-3-damaged.xtf" if damaged else "sector-3.xtf"))
    command = [TOOLS / "run-process.sh", sample, str(TIMEOUT_SECONDS), launcher,
               "--offline", "--repository", INPUTS / "models", "--json", "--max-diagnostics", "16",
               "--storage", backend, "--temp-dir", sample / "temp", *files]
    argv = list(map(str, command))
    (sample / "command.txt").write_text(shlex.join(argv) + "\n")
    env = dict(os.environ, VALIDATOR_BENCHMARK_OBSERVE_STORE=str(int(observe)))
    with (sample / "report.json").open("xb") as out, (sample / "stderr.log").open("xb") as stderr:
        completed = subprocess.run(argv, env=env, stdout=out, stderr=stderr, timeout=TIMEOUT_SECONDS + 30)
    result = {
        "objects": objects, "backend": backend, "attempt": attempt, "damaged": damaged,
        "scored": not damaged and not observe and attempt > 1, "actual_exit": completed.returncode,
        "expected_exit": expected_exit, "status": "verified",
    }
    archive = P5 / ("scale-damaged" if damaged else "scale-baseline")
    expected = archive / f"{objects}-01-{backend}/report.json"
    report_path = sample / "report.json"
    try:
        timing = dict(line.split() for line in (sample / "time.txt").read_text().splitlines())
        result["seconds"] = float(timing["real"])
        result["rss_mib"] = int(timing["rss_kib"]) / 1024
        peak, oom, killed, _ = cgroup_resources(sample / "cgroup-after.txt")
        result["cgroup_peak_mib"] = peak / 2**20
        result["oom_events"] = oom
        result["oom_kills"] = killed
        result["cleaned"] = (sample / "cleanup.txt").read_text() == "cleaned=true\n"
        report = report_path.read_bytes()
        result["report_sha256"] = hashlib.sha256(report).hexdigest()
        if observe:
            with (sample / "store-observations.tsv").open() as log:
                observations = list(csv.DictReader(log, delimiter="\t"))
            result["store_logical_peak_bytes"] = max(int(row["logical_bytes"]) for row in observations)
            result["store_allocated_peak_bytes"] = max(int(row["allocated_bytes"]) for row in observations)
            if result["store_logical_peak_bytes"] <= 0:
                raise ValueError("missing any positive store sample")
        if completed.returncode != expected_exit or not result["cleaned"]:
            raise ValueError("unexpected process exit or unclean store")
        if result["oom_events"] or result["oom_kills"]:
            raise ValueError("cgroup reported an out-of-memory event")
        if report.decode() != relocate(expected.read_text(), original_root(P6.parent), P6.parent):
            raise ValueError(f"full report differs from {expected}")
        values = json.loads(report)
        if (values["scope"], values["completed"], values["objects"], values["violations"],
                values["exitCode"], values["diagnosticsTruncated"]) != (
                    "supplied-dataset", True, objects, 4 if damaged else 0, expected_exit, False):
            raise ValueError("wrong capacity report scope, completion, or observed errors")
    except (KeyError, OSError, ValueError) as error:
        result["status"] = str(error)
    return result


def summarize(results, stream):
    if any(row["status"] != "verified" for row in results):
        return False
    writer = csv.writer(stream, delimiter="\t", lineterminator="\n")
    writer.writerow(("objects", "backend", "metric", "min", "median", "max"))
    for objects in (250_000, 1_000_000):
        for backend in BACKENDS:
            group = [row for row in results if row["objects"] == objects and
                     row["backend"] == backend and row["scored"]]
            for metric in ("seconds", "rss_mib", "cgroup_peak_mib"):
                values = [row[metric] for row in group]
                if values:
                    median, minimum, maximum = spread(values)
                    writer.writerow((objects, backend, metric, minimum, median, maximum))
    return True


def summarize_archive(directory):
    results = [json.loads(line) for line in (directory / "runs.jsonl").read_text().splitlines()]
    expected = {(objects, backend, attempt, False) for objects in (250_000, 1_000_000)
                for backend in BACKENDS for attempt in range(1, 5)}
    expected.update((1_000_000, backend, 5, True) for backend in BACKENDS)
    for row in results:
        objects, backend, attempt, damaged = (row[k] for k in ("objects", "backend", "attempt", "damaged"))
        expected.remove((objects, backend, attempt, damaged))
        sample = directory / f"{objects}-{attempt:02}-{backend}"
        report = (sample / "report.json").read_bytes()
        timing = dict(line.split() for line in (sample / "time.txt").read_text().splitlines())
        peak, oom, killed, _ = cgroup_resources(sample / "cgroup-after.txt")
        expected_report = P5 / ("scale-damaged" if damaged else "scale-baseline") / f"{objects}-01-{backend}/report.json"
        if (report != expected_report.read_bytes()
                or hashlib.sha256(report).hexdigest() != row["report_sha256"]
                or row["seconds"] != float(timing["real"]) or row["rss_mib"] != int(timing["rss_kib"]) / 1024
                or row["cgroup_peak_mib"] != peak / 2**20 or oom or killed
                or (sample / "cleanup.txt").read_text() != "cleaned=true\n"
                or row["scored"] != (attempt > 1 and not damaged)):
            raise ValueError(f"Archived capacity sample disagrees with evidence: {sample}")
    if expected:
        raise ValueError(f"Missing capacity samples: {expected}")
    return int(not summarize(results, sys.stdout))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path)
    parser.add_argument("--observe-temp", action="store_true", help="unscored native temp-store observation")
    parser.add_argument("--from-runs", action="store_true", help="reproduce the archived P6 statistics")
    parser.add_argument("--install", type=Path, default=INSTALL)
    args = parser.parse_args()
    output = args.output.resolve()
    if args.from_runs:
        return summarize_archive(output)
    install = args.install.resolve()
    launcher = install / "bin/interlis-validator"
    if not launcher.is_file() or P6 not in output.parents:
        parser.error("requires built B launcher and a new directory within p6")
    output.mkdir()
    manifest = P5 / "scale-inputs.sha256"
    if hashlib.sha256(manifest.read_bytes()).hexdigest() != MANIFEST_SHA256:
        raise RuntimeError(f"changed frozen manifest: {manifest}")
    expected_files = {Path(line.split("  ", 1)[1]) for line in manifest.read_text().splitlines()}
    actual_files = set()
    for path in INPUTS.rglob("*"):
        if path.is_symlink():
            raise RuntimeError(f"unexpected symbolic link in the frozen capacity inputs: {path}")
        if path.is_file():
            actual_files.add(path.relative_to(INPUTS))
    if actual_files != expected_files:
        raise RuntimeError("capacity input directory contents differ from the frozen manifest")
    with (output / "input-check.txt").open("x") as check:
        subprocess.run(["shasum", "-c", str(manifest)], cwd=INPUTS, stdout=check, check=True)
    with (output / "artifact-check.txt").open("x") as check:
        subprocess.run(["shasum", "-c", str(P6 / "linux-build/artifacts-B.sha256")],
                       cwd=install, stdout=check, check=True)
    results = []
    with (output / "runs.jsonl").open("x") as evidence:
        sizes = (1_000_000,) if args.observe_temp else (250_000, 1_000_000)
        for objects in sizes:
            for attempt in range(1, 2 if args.observe_temp else 5):
                for backend in BACKENDS if attempt % 2 else reversed(BACKENDS):
                    result = measure(output, launcher, objects, backend, attempt, False, args.observe_temp)
                    results.append(result)
                    print(json.dumps(result), file=evidence, flush=True)
        if not args.observe_temp:
            for backend in BACKENDS:
                result = measure(output, launcher, 1_000_000, backend, 5, True, False)
                results.append(result)
                print(json.dumps(result), file=evidence, flush=True)
    if any(row["status"] != "verified" for row in results):
        return 1
    with (output / "summary.tsv").open("x") as stream:
        return int(not summarize(results, stream))


if __name__ == "__main__":
    raise SystemExit(main())
