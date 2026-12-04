"""Summarize the archived P6 B-only disk cases, cgroups and temp-store samples."""
from collections import defaultdict
import csv
from pathlib import Path
from statistics import median
import sys

from benchmark import cgroup_resources

p6 = Path(sys.argv[1])
MiB = 2 ** 20
workloads = ('so-buildings', 'so-geology', 'fff-ag-complete')
disk = ('mvstore', 'file-pool')

def data(path):
    with path.open() as f:
        return list(csv.DictReader(f, delimiter='\t'))

def absolute(values):
    return median(values), min(values), max(values)

root = p6/'linux-final'
cases = defaultdict(list)
for row in data(root/'timing.tsv'):
    if row['workload'] in workloads and row['backend'] in disk:
        name = f"{row['workload']}-{row['backend']}"
        cases[name].append(row)
stores = {row['cell']: row for row in data(p6/'linux-real-store-observations/summary.tsv')}
writer = csv.writer(sys.stdout, delimiter='\t', lineterminator='\n')
writer.writerow(('case', 'seconds_md', 'seconds_min', 'seconds_max',
    'rss_md_MiB', 'rss_min_MiB', 'rss_max_MiB', 'cgroup_md_MiB', 'cgroup_min_MiB',
    'cgroup_max_MiB', 'store_logical_MiB', 'store_allocated_MiB', 'oom', 'oom_kill',
    'cpu_throttled_periods'))
for name, runs in cases.items():
    assert len(runs) == 4
    scored = []
    oom = killed = throttled = 0
    for run in runs:
        sample = root/name/f"{run['pair']}-B"
        before = cgroup_resources(sample/'cgroup-before.txt')
        after = cgroup_resources(sample/'cgroup-after.txt')
        oom += after[1]-before[1]
        killed += after[2]-before[2]
        throttled += after[3]-before[3]
        if int(run['pair']) > 1:
            scored.append((float(run['seconds']), int(run['rss_bytes'])/MiB, after[0]/MiB))
    store = stores[name]
    writer.writerow((name, *[value for times in zip(*scored) for value in absolute(times)],
        int(store['logical_peak_bytes'])/MiB, int(store['allocated_peak_bytes'])/MiB, oom, killed,
        throttled))
