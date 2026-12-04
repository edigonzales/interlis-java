"""Paths and paired statistics shared by the validator benchmark probes."""

import csv
import hashlib
import math
import os
import re
from pathlib import Path
import statistics

TOOLS = Path(__file__).resolve().parent
INSTALL = Path("interlis-validator-cli/build/install/interlis-validator")
VM = ("-Xms256m", "-Xmx2g", "-XX:+UseG1GC")


def root():
    return Path(os.environ["VALIDATOR_BENCHMARK_ROOT"]).resolve()


def original_root(directory):
    marker = directory / "source-root.txt"
    return Path(marker.read_text().strip()) if marker.is_file() else directory


def relocate(text, source, target):
    prefixes = {source.as_uri() + "/": target.as_uri() + "/", str(source) + "/": str(target) + "/"}
    return re.sub("|".join(map(re.escape, prefixes)), lambda match: prefixes[match[0]], text)


def sha256(path):
    digest = hashlib.sha256()
    with Path(path).open("rb") as source:
        for block in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def rows(path):
    with Path(path).open() as source:
        return list(csv.DictReader(source, delimiter="\t"))


def spread(values):
    return statistics.median(values), min(values), max(values)


def interval(pairs):
    logs = [math.log(candidate / baseline) for baseline, candidate in pairs]
    center = statistics.mean(logs)
    critical = {4: 3.182446305284263, 8: 2.3646242515927844, 20: 2.093024054408263}[len(logs)]
    margin = critical * statistics.stdev(logs) / math.sqrt(len(logs))
    return math.exp(center), math.exp(center - margin), math.exp(center + margin)


def cgroup_sections(path):
    sections = {}
    for line in Path(path).read_text().splitlines():
        if line.startswith("["):
            section = sections.setdefault(line[1:-1], [])
        else:
            section.append(line)
    return sections


def cgroup_resources(path):
    sections = cgroup_sections(path)
    events = dict(item.split() for item in sections["memory.events"])
    cpu = dict(item.split() for item in sections["cpu.stat"])
    return int(sections["memory.peak"][0]), int(events["oom"]), int(events["oom_kill"]), int(cpu["nr_throttled"])
