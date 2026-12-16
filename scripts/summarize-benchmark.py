#!/usr/bin/env python3
"""Prints a Markdown table of Macrobenchmark results found under the given directory."""
import json
import sys
from pathlib import Path

root = Path(sys.argv[1])
rows = []
for path in sorted(root.rglob('*benchmarkData.json')):
    for bench in json.loads(path.read_text()).get('benchmarks', []):
        name = f"{bench.get('className', '').rsplit('.', 1)[-1]}.{bench.get('name', '')}"
        for metric, values in sorted(bench.get('metrics', {}).items()):
            rows.append((name, metric, values.get('median'), values.get('maximum'), None, None))
        for metric, values in sorted(bench.get('sampledMetrics', {}).items()):
            rows.append((name, metric, values.get('P50'), values.get('P90'), values.get('P95'), values.get('P99')))

rows = [row for row in rows if any(isinstance(value, (int, float)) for value in row[2:])]
if not rows:
    sys.exit('No Macrobenchmark results were produced.')

print('| Benchmark | Metric | Median / P50 | Max / P90 | P95 | P99 |')
print('| --- | --- | ---: | ---: | ---: | ---: |')
for name, metric, middle, high, p95, p99 in rows:
    fmt = lambda v: '-' if v is None else f'{v:.1f}'
    print(f'| {name} | {metric} | {fmt(middle)} | {fmt(high)} | {fmt(p95)} | {fmt(p99)} |')
