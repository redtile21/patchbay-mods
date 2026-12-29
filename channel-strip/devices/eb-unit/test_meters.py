"""The meters of every strip unit fall equally fast at every sample rate, measured on the unit's own Nitro code (as C,
common/nitro_c.py). 0.9 multiplied by a constant every sample, so at 96 kHz the meters fell twice as fast as at 48 kHz.
Run: uv run -q --with numpy python test_meters.py   (ends TESTS_OK; needs clang)
"""
import re
import sys
from pathlib import Path

import numpy as np

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "common"))
from nitro_c import Unit  # noqa: E402

FILES = {"gain": "eb_gain", "eq": "eq", "compressor": "compressor", "saturation": "saturation", "limiter": "limiter",
         "gate": "gate", "deesser": "deesser", "transient": "transient", "clipper": "clipper"}
RATES = (44100, 48000, 96000, 192000)
fails = []

for name, file in FILES.items():
    src = (HERE.parent / f"eb-{name}" / f"{file}.nitro").read_text()
    # every "level = fmax(new, level * constant)" the unit keeps; its display output shows them raw in the test
    states = sorted({m[1] for m in re.finditer(r"\b(\w+) = fmax\([^;]*, \1 \* \w+\);", src)})
    if not states:
        fails.append(name); print(f"  FAIL {name}: no meter found, has its code changed?"); continue
    falls = {s: [] for s in states}
    end = src.rindex("}", 0, src.rindex("}", 0, src.rindex("}")) + 1)      # the end of process
    for k in range(0, len(states), 4):
        four = (states[k:k + 4] + ["0.0"] * 3)[:4]
        unit = Unit(src[:end] + f"        display = <{', '.join(four)}>;\n    " + src[end:])
        for sr in RATES:
            n = int(0.35 * sr)
            x = 0.5 * np.sin(2 * np.pi * 1000 * np.arange(n) / sr) * (np.arange(n) < 0.3 * sr)
            _, d = unit.run(np.stack([x, x], 1), sr)
            at = [int((0.3 + t) * sr) for t in (0.02, 0.04)]                # past the units' delay, before they rest
            for j, s in enumerate(states[k:k + 4]):
                a, b = (20 * np.log10(max(float(d[i, j]), 1e-12)) for i in at)
                falls[s].append((a - b) / 0.02)
    for s, f in falls.items():
        ok = min(f) > 10 and max(f) / min(f) < 1.02
        print(f"  {'ok  ' if ok else 'FAIL'} {name:10s} {s:8s} " + ", ".join(f"{v:.0f}" for v in f) + f" dB/s at {', '.join(f'{r / 1000:g}' for r in RATES)} kHz")
        if not ok:
            fails.append(f"{name} {s}")

print("TESTS_FAILED: " + ", ".join(fails) if fails else "TESTS_OK")
sys.exit(bool(fails))
