"""Replay the existing P3/P4 ilivalidator scope probes and alternate fresh P/I lanes."""

import argparse
from collections import Counter
import csv
from dataclasses import replace
import json
from pathlib import Path
import re
import shlex
import subprocess
import sys

import reference_fixtures as p4
from benchmark import INSTALL, TOOLS, interval, original_root, relocate, root, rows, sha256, spread

RAW = root()
P4 = RAW / "p4"
SOURCE = TOOLS / "reference_fixtures.py"
RELEASE = RAW / "p35-rss/iliv-release/ilivalidator-1.15.1.jar"
WRAPPER = TOOLS / "run-process.sh"
JAVA = "/opt/java/openjdk/bin/java"
SCALAR = ("scalar-23", "scalar-24")
UNIQUES = ("unique-four-23", "unique-text-23", "unique-composite-24")
GEO_ORIENTATION = frozenset(("area-23", "area-24", "without-gaps-24", "fff-ag-complete"))
REFERENCE_ERROR = re.compile(r"(?m)^Error: .+")
UNIQUE_RULE = re.compile(r"(?m)^Info: validate unique constraint (\S+)\.\.\.$")
FIELDS = ("fixture", "backend", "pair", "scored", "lane", "seconds", "rss_kib",
          "exit", "objects", "violations", "completed", "expected", "cleanup", "details")


def main_fixtures():
    for fixture in p4.main_fixtures():
        if fixture.name.startswith("so-"):
            for backend in ("mvstore", "file-pool"):
                yield replace(fixture, name=f"{fixture.name}-{backend}", backend=backend)
        else:
            yield replace(fixture, backend="mvstore")
    for name, count in (*((name, 60036) for name in SCALAR), *((name, 50000) for name in UNIQUES)):
        folder = RAW / "continue-inputs" / name
        filename = "valid.xtf" if name in SCALAR else "data.xtf"
        yield p4.Fixture(name, folder / "models", folder / filename, count, "memory")


def scalar_controls():
    for name in SCALAR:
        folder = RAW / "continue-inputs" / name
        yield p4.Fixture(f"{name}-references-and-unique", folder / "models",
                         RAW / "p34-controls" / f"{name}.xtf", 60036, "memory",
                         ("REFERENCE_TARGET_MISSING", "DATASET_UNIQUE_DUPLICATE"),
                         r"Unique constraint .* is violated", exit_c=1,
                         unchecked=("Missing runtime context for CARDINALITY",) * 3)


def unique_controls():
    cases = (("four-text", "unique-four-23", 1), ("four-number", "unique-four-23", 2),
             ("four-decimal-rounding", "unique-four-23", 3), ("four-other", "unique-four-23", 4),
             ("text", "unique-text-23", 1),
             ("composite-text-number", "unique-composite-24", 1),
             ("composite-enum-boolean", "unique-composite-24", 2),
             ("composite-basket", "unique-composite-24", 3), ("composite-where", "unique-composite-24", 4),
             ("composite-where-false", "unique-composite-24", 0))
    for name, workload, ordinal in cases:
        archive = "p0-reference-composite-controls" if name.startswith("composite-") else "p0-reference-controls"
        folder = RAW / "continue-inputs" / workload
        qualified_rule = fr"Unique constraint \S+\.Constraint{ordinal} is violated" if ordinal else ""
        yield p4.Fixture(name, folder / "models", RAW / archive / name / "data.xtf",
                         20 if name.startswith("composite-") else 3, "memory",
                         ("DATASET_UNIQUE_DUPLICATE",) if ordinal else (), qualified_rule, exit_c=int(bool(ordinal)))


def control_fixtures(tree, output):
    p4.FIXTURES = tree / "interlis-validator-cli/src/test/resources/geometry"
    p4.CONTROL_DIR = output / "p4-control-inputs"
    geometry = p4.build_controls()
    p4.CONTROL_DIR = output / "p6-control-inputs"
    p4.CONTROL_DIR.mkdir()
    geology = next(f for f in p4.main_fixtures() if f.name == "so-geology")
    header, objects, footer = p4.rows(geology.data, "SO_AFU_Geologie_20200831.Geologie.Abrisskanten", 1)
    original = objects[0]
    malformed, count = re.subn(r"(<POLYLINE>)(<COORD>.*?</COORD>)<COORD>.*?</COORD>",
                               lambda match: match[1] + match[2] * 2, original, count=1)
    if count != 1 or malformed == original:
        raise ValueError("Expected a multi-segment SO geology line in the frozen data")
    lines = (
        p4.control(geology, "so-geology-original-line", header, [original], footer),
        p4.control(geology, "so-geology-line-coincident-endpoints", header, [malformed], footer,
                   ("GEOMETRY_DEGENERATE_SEGMENT",), r"duplicate coord"),
    )
    return [*geometry, *lines, *scalar_controls(), *unique_controls()]


def identity(tree, expected):
    actual = subprocess.check_output(["git", "-C", tree, "rev-parse", "HEAD"], text=True).strip()
    clean = not subprocess.check_output(["git", "-C", tree, "status", "--porcelain"], text=True)
    if actual != expected or not clean:
        raise ValueError(f"Clean product tree at {expected} required, found {actual} clean={clean}")
    return actual


def verify(manifest, folder):
    for line in manifest.read_text().splitlines():
        expected, name = line.split(maxsplit=1)
        path = Path(relocate(name.strip().lstrip("*"), original_root(RAW), RAW))
        if not path.is_absolute():
            path = folder / path
        path = path.resolve()
        if not path.is_relative_to(RAW):
            raise ValueError(f"Manifest path outside benchmark root: {path}")
        if sha256(path) != expected:
            raise ValueError(f"Hash mismatch in {manifest}: {path}")


def inventory(output, tree, rev, fixtures, install):
    actual = identity(tree, rev)
    for manifest, folder in ((RAW / "p35-rss/iliv-release.sha256", RAW / "p35-rss"),
                             (RAW / "continue-inputs.sha256", RAW / "continue-inputs"),
                             (P4 / "inputs.sha256", P4 / "inputs")):
        verify(manifest, folder)
    jars = sorted((install / "lib").glob("*.jar"))
    if not jars:
        raise ValueError(f"Product distribution missing in {install}")
    paths = {SOURCE, Path(__file__).resolve(), TOOLS / "benchmark.py", RELEASE, *RELEASE.parent.glob("libs/*.jar"),
             RELEASE.parent.parent / "ilivalidator-1.15.1.zip", install / "bin/interlis-validator", *jars}
    if WRAPPER.is_file():
        paths.update((WRAPPER, TOOLS / "guest-process.sh", TOOLS / "sample-store.py"))
    for fixture in fixtures:
        paths.add(fixture.data)
        paths.update(fixture.models.rglob("*.ili"))
    (output / "revision.txt").write_text(actual + "\n")
    (output / "manifest.sha256").write_text(
        "".join(f"{sha256(path)}  {path}\n" for path in sorted(paths)))


def audit_reference(stdout, stderr, fixture, exit_code):
    completed, expected, objects, violations, details = p4.assess_i(stdout, stderr, fixture, exit_code)
    log = stdout.read_text() + stderr.read_text()
    completed = completed and all(f"{step} validation pass..." in log for step in ("first", "second"))
    expected = expected and completed
    rules = UNIQUE_RULE.findall(log)
    expected_count = {"scalar-23": 1, "scalar-24": 1, "unique-text-23": 1, "unique-four-23": 4,
                      "unique-composite-24": 4}.get(fixture.name)
    if expected_count is not None:
        expected &= len(set(rules)) == expected_count == len(rules)
    per_basket = Counter((kind, int(count)) for count, kind in
                         re.findall(r"(?m)^Info: \?\s*(\d+) objects in CLASS \S+\.(\w+)$", log))
    if fixture.name in SCALAR:
        expected &= per_basket == {("Item", 20000): 3, ("Target", 12): 3}
    if fixture.name in UNIQUES:
        scope = {("Item", 10000): 4, ("Note", 2500): 4} if fixture.name.endswith("-24") else {("Item", 50000): 1}
        expected &= per_basket == scope
    if fixture.name.startswith(SCALAR):
        expected &= "validate target of role " in log and log.count("validate multiplicity of role ") == 2
    if fixture.name.endswith("-references-and-unique"):
        findings = REFERENCE_ERROR.findall(log)
        expected &= len(findings) == 2 and any("absent" in line and "tid item-3" in line for line in findings)
        expected &= any("tid item-2" in line and "Object: item-1" in line for line in findings)
    return completed, expected, objects, violations, " | ".join(filter(None, (details, ", ".join(rules))))


def audit_product(stdout, fixture, exit_code):
    completed, expected, objects, violations, details = p4.assess_c(stdout, fixture, exit_code)
    if completed and (fixture.name.startswith(("four-", "composite-")) or fixture.name == "text"):
        result = json.loads(stdout.read_text())
        control_rule = re.search(r"Constraint(\d)", fixture.reference_error)
        if control_rule:
            ordinal = int(control_rule[1])
            definitions = next(fixture.models.glob("*.ili")).read_text()
            unique_positions = [line.start(1) for line in re.finditer(r"(?m)^\s*(UNIQUE[^;]+;)", definitions)]
            expected &= violations == 1 and result["diagnostics"][0]["ruleLocation"]["startOffset"] == unique_positions[ordinal - 1]
    if completed and fixture.name.endswith("-references-and-unique"):
        result = json.loads(stdout.read_text())
        codes = [(d["code"], d["location"]["tid"]) for d in result["diagnostics"]]
        expected &= violations == 2 and codes == [("REFERENCE_TARGET_MISSING", "item-3"),
                                                  ("DATASET_UNIQUE_DUPLICATE", "item-1")]
    return completed, expected, objects, violations, details


def run(output, install, fixture, tag, lane, scored=False, history=None):
    sample = output / fixture.name / f"{tag}-{lane}"
    sample.mkdir(parents=True)
    stdout = sample / "stdout.log"
    stderr = sample / "stderr.log"
    tmp = "/tmp/validator-store"
    if lane == "I":
        command = [JAVA, *p4.BOOTSTRAP, f"-Djava.io.tmpdir={tmp}", "-jar", str(RELEASE),
                   "--modeldir", str(fixture.models), "--allObjectsAccessible", str(fixture.data)]
    else:
        distribution = history if lane == "H" else install
        command = [str(distribution / "bin/interlis-validator"), "--offline", "--repository",
                   str(fixture.models), "--storage", fixture.backend, "--json", "--max-diagnostics", "16"]
        if fixture.backend != "memory":
            command.extend(("--temp-dir", tmp))
        command.append(str(fixture.data))
    invocation = [str(WRAPPER), str(sample), "300", *command]
    (sample / "command.txt").write_text(shlex.join(invocation) + "\n")
    with stdout.open("w") as out, stderr.open("w") as err:
        result = subprocess.run(invocation, stdout=out, stderr=err)
    (sample / "exit.txt").write_text(f"{result.returncode}\n")
    completed, expected, objects, violations, details = (
        audit_reference(stdout, stderr, fixture, result.returncode) if lane == "I"
        else audit_product(stdout, fixture, result.returncode))
    metrics = sample / "time.txt"
    timing = dict(line.split(maxsplit=1) for line in metrics.read_text().splitlines()
                  if len(line.split(maxsplit=1)) == 2) if metrics.exists() else {}
    cleanup = sample / "cleanup.txt"
    cleaned = cleanup.exists() and "cleaned=true" in cleanup.read_text().splitlines()
    seconds, rss = timing.get("real", ""), timing.get("rss_kib", "")
    return dict(fixture=fixture.name, backend=fixture.backend if lane != "I" else "default", pair=tag,
                scored=scored, lane=lane, seconds=seconds, rss_kib=rss, exit=result.returncode,
                objects=objects, violations=violations, completed=completed,
                expected=bool(expected and seconds and rss and cleaned), cleanup=cleaned, details=details)


def check_preflight(preflight, revision, selected, history):
    if not preflight or (preflight / "revision.txt").read_text().strip() != revision:
        raise ValueError("Pass the completed preflight directory for this measured product revision")
    checks = {
        "unique-four-23": ("four-text", "four-number", "four-decimal-rounding", "four-other"),
        "unique-text-23": ("text",),
        "unique-composite-24": ("composite-text-number", "composite-enum-boolean", "composite-basket",
                                "composite-where", "composite-where-false"),
        **{name: (f"{name}-references-and-unique",) for name in SCALAR},
    }
    with (preflight / "runs.tsv").open() as stream:
        observed = {(row["fixture"], row["lane"]): row for row in csv.DictReader(stream, delimiter="\t")}
    for fixture in selected:
        name = fixture.name
        if name.startswith("so-"):
            prefix = "so-buildings" if name.startswith("so-buildings") else "so-geology"
            controls = ("original-surface", "curved-hole", "outside-hole", "self-intersection")
            if prefix == "so-geology":
                controls += ("original-line", "line-coincident-endpoints")
            controls = tuple(f"{prefix}-{case}" for case in controls)
        else:
            controls = checks[name]
        for case in (name, *controls):
            for lane in ("P", "H" if history else "I"):
                if observed.get((case, lane), {}).get("expected") != "True":
                    raise ValueError(f"Scope or completion has not been verified at preflight for {case}/{lane}")
        if history:
            sample = preflight / name
            if (sample / "control-P/stdout.log").read_bytes() != (sample / "control-H/stdout.log").read_bytes():
                raise ValueError(f"Historical full-report mismatch in {name}")


def write_summary(stream, name, scored, contrast):
    for metric in ("seconds", "rss_kib"):
        lanes = [[float(row[metric]) for row in scored[lane]] for lane in ("P", contrast)]
        ratio, lower, upper = interval(list(zip(lanes[1], lanes[0])))
        values = [value for lane in lanes for value in spread(lane)]
        values += [lower, ratio, upper]
        stream.write(f"{name}\t{metric}\t" + "\t".join(map(str, values)) + "\n")


def summary_header(stream, contrast):
    stream.write(f"fixture\tmetric\tP_median\tP_min\tP_max\t{contrast}_median\t{contrast}_min\t{contrast}_max\tL\tR\tU\n")


def summarize_archive(directory):
    raw = rows(directory / "runs.tsv")
    contrasts = {row["lane"] for row in raw} - {"P"}
    if contrasts not in ({"I"}, {"H"}):
        raise ValueError("Expected exactly one reference lane")
    contrast = contrasts.pop()
    fixtures = tuple(dict.fromkeys(row["fixture"] for row in raw))
    valid = {fixture.name for fixture in main_fixtures()} - GEO_ORIENTATION
    if not fixtures or not set(fixtures) <= valid:
        raise ValueError("Unrecognised or non-comparable reference cases")
    summary_header(sys.stdout, contrast)
    for name in fixtures:
        control = [row for row in raw if row["fixture"] == name]
        order = [(str(pair), lane) for pair in range(1, 11)
                 for lane in ("P" + contrast if pair % 2 else contrast + "P")]
        if [(row["pair"], row["lane"]) for row in control] != order:
            raise ValueError(f"Missing or unordered pairs for {name}")
        scored = {"P": [], contrast: []}
        for row in control:
            is_scored = int(row["pair"]) > 2
            if (row["scored"] != str(is_scored)
                    or any(row[key] != "True" for key in ("expected", "completed", "cleanup"))):
                raise ValueError(f"Invalid reference sample: {row}")
            sample = directory / name / f'{row["pair"]}-{row["lane"]}'
            timing = dict(line.split(maxsplit=1) for line in (sample / "time.txt").read_text().splitlines())
            if row["seconds"] != timing["real"] or row["rss_kib"] != timing["rss_kib"]:
                raise ValueError(f"Reference timing disagrees with native measurement: {sample}")
            if is_scored:
                scored[row["lane"]].append(row)
        write_summary(sys.stdout, name, scored, contrast)


def paired(output, install, selected, writer, stream, history=None):
    contrast = "H" if history else "I"
    with (output / "summary.tsv").open("w") as summary:
        summary_header(summary, contrast)
        for fixture in selected:
            scored = {"P": [], contrast: []}
            first = None
            for pair in range(1, 11):
                for lane in ("P" + contrast if pair % 2 else contrast + "P"):
                    row = run(output, install, fixture, pair, lane, pair > 2, history)
                    writer.writerow(row)
                    stream.flush()
                    if not row["expected"]:
                        raise RuntimeError(f"Unsuccessful run {fixture.name}/{pair}-{lane}: {row}")
                    if lane == "P" or history:
                        report = (output / fixture.name / f"{pair}-{lane}/stdout.log").read_bytes()
                        if first is None:
                            first = report
                        if report != first:
                            raise RuntimeError(f"Report drift at {fixture.name}/{pair}-{lane}")
                    if pair > 2:
                        scored[lane].append(row)
                print(f"{fixture.name}: pair {pair}", flush=True)
            write_summary(summary, fixture.name, scored, contrast)
            summary.flush()


def main():
    if len(sys.argv) == 3 and sys.argv[1] == "--from-runs":
        summarize_archive(Path(sys.argv[2]))
        return
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("tree", type=lambda arg: Path(arg).resolve())
    parser.add_argument("revision", help="Exact checked-out product revision")
    parser.add_argument("output", type=lambda arg: Path(arg).resolve())
    parser.add_argument("mode", choices=("plan", "controls", "measure", "historical-controls", "historical-measure"))
    parser.add_argument("cases", nargs="*")
    parser.add_argument("--preflight", type=lambda arg: Path(arg).resolve())
    parser.add_argument("--install", type=lambda arg: Path(arg).resolve())
    args = parser.parse_args()
    fixtures = {fixture.name: fixture for fixture in main_fixtures()}
    output = args.output
    output.mkdir(parents=True)
    install = args.install or args.tree / INSTALL
    history = None
    lanes = ("P", "I")
    if args.mode.startswith("historical-"):
        history = RAW / "worktrees/A" / INSTALL
        revision = "101bfca9a569cd339848e13749f8acb09f25ef04"
        verify(P4 / "p44/historical-geology/artifacts-B.sha256", history)
        (output / "historical-revision.txt").write_text(revision + "\n")
        fixtures = {name: value for name, value in fixtures.items() if name in
                    ("so-buildings-mvstore", "so-geology-mvstore")}
        lanes = ("P", "H")
    if args.mode.endswith("measure"):
        excluded = set(args.cases).intersection(GEO_ORIENTATION)
        if not args.cases or excluded or len(set(args.cases)) != len(args.cases):
            parser.error(f"Choose distinct comparable cases after preflight; excluded geometry {excluded}")
        selected = [fixtures[name] for name in args.cases]
        check_preflight(args.preflight, args.revision, selected, history)
    else:
        controls = control_fixtures(args.tree, output)
        if history:
            controls = [fixture for fixture in controls if fixture.name.startswith("so-")]
        selected = [*controls, *fixtures.values()]
    inventory(output, args.tree, args.revision, selected, install)
    if args.mode == "plan":
        for fixture in selected:
            print(fixture.name, fixture.backend, fixture.objects, fixture.data, sep="\t")
        return
    with (output / "runs.tsv").open("w") as stream:
        writer = csv.DictWriter(stream, FIELDS, delimiter="\t", lineterminator="\n")
        writer.writeheader()
        if args.mode.endswith("measure"):
            paired(output, install, selected, writer, stream, history)
        else:
            for fixture in selected:
                for lane in lanes:
                    row = run(output, install, fixture, "control", lane, history=history)
                    writer.writerow(row)
                    stream.flush()
                    print(fixture.name, lane, row["exit"], row["objects"], row["expected"], flush=True)


if __name__ == "__main__":
    main()
