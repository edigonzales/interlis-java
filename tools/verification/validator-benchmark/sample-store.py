"""Sample on-disk store sizes for a dedicated diagnostic run."""
import os
import sys
import time


start = time.monotonic_ns()
print("elapsed_ms\tlogical_bytes\tallocated_bytes", flush=True)
while True:
    logical = allocated = 0
    for root, _, files in os.walk(sys.argv[1]):
        for filename in files:
            try:
                size = os.stat(os.path.join(root, filename), follow_symlinks=False)
            except FileNotFoundError:
                continue  # The validator can remove files during close.
            logical += size.st_size
            allocated += size.st_blocks * 512
    print((time.monotonic_ns() - start) // 1_000_000, logical, allocated,
          sep="\t", flush=True)
    time.sleep(0.2)
