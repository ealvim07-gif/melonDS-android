"""Report median throughput for alternating runs of build-host.sh binaries."""
import collections
import os
from pathlib import Path
import statistics
import subprocess
import sys

bins = [Path(path).resolve() for path in sys.argv[1:]]
if not bins or len(set(bins)) != len(bins):
    raise SystemExit("Pass one or more distinct paths to compiled dual binaries")
samples = collections.defaultdict(list)
for i in range(5):
    offset = i % len(bins)
    for binary in bins[offset:] + bins[:offset]:
        out = subprocess.check_output([binary], env=dict(os.environ, DISPLAY_ONLY='1'),
                                      text=True, timeout=120)
        rows = [line for line in out.splitlines() if line.startswith("display ")]
        assert len(rows) == 8, out
        for row in rows:
            fields = dict(field.split("=") for field in row.split()[1:])
            key = (binary, fields['cores'], fields['skip'], fields['threaded'])
            samples[key].append([float(fields[k]) for k in ('fps','cpuMs','peerMs')])
print("binary cores skip threaded medianFPS cpuMs peerMs")
for key, values in samples.items():
    assert len(values) == 5
    print(*key, *map(statistics.median, zip(*values)))
