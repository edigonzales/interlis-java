"""Summarize validated P6 dataset timing.tsv, keeping every scored observation."""
import argparse
import csv
import sys
from collections import defaultdict
from itertools import chain
from pathlib import Path

from benchmark import interval, spread

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('directory', type=Path)
parser.add_argument('--pairs', type=int, choices=(8, 20))
args = parser.parse_args()

def read_report(name):
    with (args.directory / name).open() as stream:
        return list(csv.DictReader(stream, delimiter='\t'))

runs = read_report('runs.tsv')
assert runs and all(row['valid'] == 'true' for row in runs), 'invalid or absent reports'
samples = defaultdict(dict)
for row in runs:
    pair = int(row['pair'])
    cell = (row['workload'], row['backend'])
    assert (pair, row['lane']) not in samples[cell], (cell, pair, row['lane'])
    seconds = float(row['seconds'])
    mib = int(row['rss_bytes']) / 2**20
    assert seconds > 0 and mib > 0, row
    samples[cell][pair, row['lane']] = (seconds, mib)

writer = csv.writer(sys.stdout, delimiter='\t', lineterminator='\n')
header = ['workload', 'backend', 'metric', 'B_median', 'B_min', 'B_max']
if args.pairs:
    header += ['C_median', 'C_min', 'C_max', 'R', 'L', 'U']
writer.writerow(header)
for cell, data in samples.items():
    lanes = ('B', 'C') if args.pairs else ('B',)
    last = (args.pairs + 2) if args.pairs else 4
    expected = [(i, lane) for i in range(1, last+1)
                for lane in (lanes if i % 2 else reversed(lanes))]
    assert list(data) == expected, cell
    for pos, metric in enumerate(('seconds', 'rss_mib')):
        values = [[data[i, lane][pos] for i in range(3 if args.pairs else 2, last+1)] for lane in lanes]
        ratios = interval(list(zip(*values))) if args.pairs else ()
        writer.writerow((*cell, metric, *chain.from_iterable(map(spread, values)), *ratios))

if (args.directory / 'singlepass/runs.tsv').is_file():
    local = read_report('singlepass/runs.tsv')
    lanes = ('B', 'C') if args.pairs else ('B',)
    last = args.pairs + 2 if args.pairs else 4
    for version in ('23', '24'):
        subset = [r for r in local if r['version'] == version]
        assert [(int(r['pair']), r['lane'], int(r['local_checks'])) for r in subset] == [
            (i, lane, 1740108) for i in range(1, last+1)
            for lane in (lanes if i % 2 else reversed(lanes))]
        values = [[int(r['nanoseconds']) / 1e9 for r in subset if r['lane'] == lane
                   and int(r['pair']) >= (3 if args.pairs else 2)] for lane in lanes]
        ratios = interval(list(zip(*values))) if args.pairs else ()
        writer.writerow((f'scalar-{version}', 'local', 'seconds',
                         *chain.from_iterable(map(spread, values)), *ratios))
