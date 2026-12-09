#!/usr/bin/env python3
"""Independent NumPy check of the tables CoreTests writes (run by run-tests.ps1).

Reads the .wt with its own parser (not the Java codec) and checks the signal itself:
frame 0 is a pure sine, the last frame is a band-limited saw (harmonic h at 1/h), nothing above
Nyquist of the frame, no DC, peak 0.98, and every frame in between is a straight crossfade.

Usage: crosscheck.py <folder with sine-to-saw-2048x64.wt>
"""
import struct
import sys
from pathlib import Path

import numpy as np


def read_wt(path):
    b = Path(path).read_bytes()
    assert b[:4] == b"vawt", "bad magic"
    size, count, flags = struct.unpack("<IHH", b[4:12])
    if flags & 0x04:
        scale = 32768.0 if flags & 0x08 else 16384.0
        d = np.frombuffer(b[12:12 + size * count * 2], "<i2").astype(np.float64) / scale
    else:
        d = np.frombuffer(b[12:12 + size * count * 4], "<f4").astype(np.float64)
    return size, count, flags, d.reshape(count, size)


def main():
    folder = Path(sys.argv[1] if len(sys.argv) > 1 else "build/test-out")
    size, count, flags, t = read_wt(folder / "sine-to-saw-2048x64.wt")
    fails = []

    def check(ok, what):
        print(("PASS " if ok else "FAIL ") + what)
        if not ok:
            fails.append(what)

    check((size, count, flags) == (2048, 64, 0x0C), f"header {size} x {count}, flags 0x{flags:02X}")
    lsb = 1 / 32768
    spec = np.fft.rfft(t, axis=1) / (size / 2)
    mag = np.abs(spec)

    check(abs(np.abs(t).max() - 0.98) < 2 * lsb, f"table peak {np.abs(t).max():.5f} == 0.98")
    check(np.abs(t.mean(axis=1)).max() < 2 * lsb, "no DC in any frame")

    f0 = mag[0]
    check(f0[1] > 0.5 and np.delete(f0, 1).max() < 1e-3 * f0[1], "frame 0 is a pure sine (harmonics < -60 dB)")

    last = mag[-1]
    h = np.arange(1, size // 2)
    ratio = last[h] * h / last[1]
    check(np.abs(ratio - 1).max() < 0.02, f"last frame is a saw: |H(h)|*h/|H(1)| within 2% (max dev {np.abs(ratio - 1).max():.4f})")
    check(last[size // 2] < 1e-3 * last[1], "nothing at Nyquist (band-limited)")

    k = np.linspace(0, 1, count)[:, None]
    lerp = t[0] + (t[-1] - t[0]) * k
    check(np.abs(t - lerp).max() < 2 * lsb, "middle frames are a linear crossfade sine -> saw")

    # Basic shapes (float32): each is the textbook series up to the highest harmonic below Nyquist, scaled to 0.98.
    size, count, flags, s = read_wt(folder / "shapes-1024x4.wt")
    check((size, count, flags & 0x04) == (1024, 4, 0), "shapes table: 1024 x 4, float32")
    hh = np.arange(1, size // 2)
    expected = {
        "sine": np.where(hh == 1, 1.0, 0.0),
        "saw": 1.0 / hh,
        "square": np.where(hh % 2 == 1, 1.0 / hh, 0.0),
        "triangle": np.where(hh % 2 == 1, 1.0 / hh ** 2, 0.0),
    }
    for i, (name, want) in enumerate(expected.items()):
        frame = s[i]
        got = np.abs(np.fft.rfft(frame))[1:size // 2]
        got = got / got[0]
        dev = np.abs(got - want).max()
        check(dev < 1e-4, f"{name}: harmonic amplitudes match the series (max dev {dev:.2e})")
        check(abs(np.abs(frame).max() - 0.98) < 1e-5 and abs(frame.mean()) < 1e-5, f"{name}: peak 0.98, no DC")
        check(np.abs(np.fft.rfft(frame))[size // 2] < 1e-6 * np.abs(np.fft.rfft(frame))[1], f"{name}: nothing at Nyquist")

    # Resampling 2048 -> 256 keeps harmonics 1..127 (below the new Nyquist) in level and phase, and nothing at 128.
    # Reference: the 1024-point saw above, the same series, already checked against 1/h; its phases are the saw's.
    size, count, flags, r = read_wt(folder / "saw-2048-resampled-256.wt")
    ref = np.fft.rfft(s[1])[1:128]
    rspec = np.fft.rfft(r[0])
    ratio = rspec[1:128] / ref
    dev = np.abs(ratio / ratio[0] - 1).max()
    check(size == 256 and dev < 1e-4, f"resampled saw keeps harmonics 1..127 in level and phase (max dev {dev:.2e})")
    check(np.abs(rspec[128]) < 1e-4 * np.abs(rspec[1]), "resampled saw has nothing at its Nyquist (harmonic 128)")

    print("CROSSCHECK_OK" if not fails else f"CROSSCHECK_FAILED {len(fails)}")
    sys.exit(1 if fails else 0)


if __name__ == "__main__":
    main()
