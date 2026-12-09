#!/usr/bin/env python3
"""Replay one archived offline validator command and compare the complete JSON report."""

import argparse
import json
import os
from pathlib import Path
import shlex
import subprocess

from benchmark import VM, manifest, relocate


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("launcher", type=Path, help="launcher from an installed Java 25 validator")
    parser.add_argument("command", type=Path, help="archived command.txt (one argument per line)")
    parser.add_argument("report", type=Path, help="matching archived report.json")
    parser.add_argument("output", type=Path, help="new directory for the command, report, stderr and artifact hashes")
    parser.add_argument("--original-input-root", required=True, type=Path, help="input path prefix in the archived command")
    parser.add_argument("--input-root", required=True, type=Path, help="local directory with the archived input files")
    args = parser.parse_args()

    launcher = args.launcher.resolve()
    original_root = args.original_input_root
    input_root = args.input_root.resolve()
    if not original_root.is_absolute() or not input_root.is_dir():
        parser.error("provide an absolute archived input root and an existing local input root")
    if not launcher.is_file() or not os.access(launcher, os.X_OK):
        parser.error("launcher must be an executable validator installation")
    archived = args.command.read_text().splitlines()
    if "--offline" not in archived[1:] or "--json" not in archived[1:]:
        parser.error("expected an archived offline JSON validator command")
    output = args.output.resolve()
    options = [relocate(option, original_root, input_root) for option in archived[1:]]
    if "--temp-dir" in options:
        options[options.index("--temp-dir") + 1] = str(output / "temp")
    expected = json.loads(relocate(args.report.read_text(), original_root, input_root))
    expected_exit = expected["exitCode"]
    expected.pop("version")

    env = {key: value for key, value in os.environ.items() if key not in
           ("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS", "INTERLIS_VALIDATOR_OPTS")}
    env.update(LC_ALL="C", TZ="UTC", JAVA_OPTS=" ".join(VM))
    install = launcher.parent.parent
    artifacts = [launcher, *sorted((install / "lib").glob("*.jar"))]
    hashes = manifest(install, artifacts)
    output.mkdir()
    temp = output / "temp"
    temp.mkdir()
    command = [str(launcher), *options]
    (output / "command.txt").write_text(shlex.join(command) + "\n")
    (output / "artifacts.sha256").write_text(hashes)
    report = output / "report.json"
    with report.open("xb") as stdout, (output / "stderr.log").open("xb") as stderr:
        result = subprocess.run(command, env=env, stdout=stdout, stderr=stderr, timeout=300)
    temp.rmdir()
    if result.returncode != expected_exit:
        raise ValueError(f"Expected exit {expected_exit}, got {result.returncode}: {report}")
    actual = json.loads(report.read_text())
    actual.pop("version")
    if actual != expected:
        raise ValueError(f"CLI report differs from the archived report: {report}")
    if manifest(install, artifacts) != hashes:
        raise ValueError("Installed distribution changed during replay")
    print(f"CLI report matches: {report}")


if __name__ == "__main__":
    main()
