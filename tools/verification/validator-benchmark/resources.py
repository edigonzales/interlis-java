"""Summarize separate cgroup evidence for measured P/I or P/H reference lanes."""
from collections import defaultdict
import csv
from pathlib import Path
from statistics import median
import sys

from benchmark import cgroup_resources

root = Path(sys.argv[1])

with (root/'runs.tsv').open() as log:
    runs = list(csv.DictReader(log, delimiter='\t'))
cells = defaultdict(list)
for row in runs:
    cells[row['fixture'],row['lane']].append(row)
writer = csv.writer(sys.stdout, delimiter='\t', lineterminator='\n')
writer.writerow(('fixture','lane','measured','peak_min_mib','peak_median_mib','peak_max_mib',
                 'OOM','OOM_kills','throttled','cleanup'))
for (case,lane), observed in cells.items():
    peaks = []
    deltas = [0,0,0]
    for row in observed:
        sample = root/case/f"{row['pair']}-{lane}"
        before = cgroup_resources(sample/'cgroup-before.txt')
        after = cgroup_resources(sample/'cgroup-after.txt')
        for i in range(3):
            deltas[i] += after[i+1]-before[i+1]
        if row['scored'] == 'True':
            peaks.append(after[0]/2**20)
    values = (min(peaks),median(peaks),max(peaks)) if peaks else ('','','')
    writer.writerow((case,lane,len(peaks),*values,*deltas,all(row['cleanup']=='True' for row in observed)))
