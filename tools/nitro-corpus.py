#!/usr/bin/env python3
"""Decrypt and decompile Bitwig's own Nitro modules into a local corpus.

Uses blakebratcher/bitwig-nitro-tools (installed with `uv tool install -e ~/dev/bitwig-nitro-tools`).
Run with that tool's Python, so `bitwig_nitro` imports:

    ~/dev/bitwig-nitro-tools/.venv/bin/python -I tools/nitro-corpus.py [--out DIR] [--install APP]

Default out: ~/dev/_scratch/nitro-corpus-<Bitwig version>/ with corpus/ (*.dec, read by `nitro-decompile`),
atlas/ (one JSON per module, from `nitro-build-atlas`) and src/ (the decompiled pseudo-source as .nitro text,
for grep).

Why not just `nitro-decrypt-corpus`: since Bitwig 6.1.7 each decrypted nitro-image member is a raw-DEFLATE stream
(the same change that split 6.1.4 and 6.1.7 device builds); nitro-tools 0.2.0 expects the bare .nitrobin and finds
no key. This script finds the 99-byte nitro-image key in bitwig.jar, checks it by decrypting, inflates when needed,
and writes keys.json for nitro-tools' own commands.

Everything written is decrypted Bitwig content: it stays on this machine, never in a repository, release or post.
"""
from __future__ import annotations

import argparse
import importlib.util
import plistlib
import sys
import zipfile
import zlib
from pathlib import Path

try:
    from bitwig_nitro import decompile_nitrobin, pretty_print, write_keys_file
    from bitwig_nitro.cli import build_atlas
    from bitwig_nitro.dag_cipher import dag_decrypt
except ImportError:
    sys.exit("bitwig_nitro not importable: run with ~/dev/bitwig-nitro-tools/.venv/bin/python")

TOOLS = Path(sys.modules["bitwig_nitro"].__file__).resolve().parents[2]
IMAGE_KEY_LEN = 99  # iv is twice the key length: [version:1][iv:198][ciphertext]


def jar_candidates(jar: Path) -> dict[bytes, list[str]]:
    """byte[] literals in bitwig.jar, using nitro-tools' own example scanner."""
    spec = importlib.util.spec_from_file_location("extract_keys", TOOLS / "examples/extract_keys_from_jar.py")
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod.candidates(jar)


def decrypt(raw: bytes, key: bytes) -> bytes:
    iv = len(key) * 2
    plain = dag_decrypt(raw[1 + iv:], key, raw[1:1 + iv])
    try:
        return zlib.decompress(plain, -15)  # 6.1.7+
    except zlib.error:
        return plain  # 6.1.3-6.1.4: stored as is


def parses(blob: bytes) -> bool:
    try:
        decompile_nitrobin(blob)
        return True
    except Exception:
        return False


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--install", type=Path, default=Path("/Applications/Bitwig Studio.app"))
    ap.add_argument("--out", type=Path)
    args = ap.parse_args()

    version = plistlib.loads((args.install / "Contents/Info.plist").read_bytes()).get("CFBundleShortVersionString", "unknown")
    out = args.out or Path.home() / "dev/_scratch" / f"nitro-corpus-{version}"
    image = zipfile.ZipFile(args.install / "Contents/Resources/Library/nitro-image")
    names = image.namelist()

    first = image.read(names[0])
    keys = [k for k in jar_candidates(args.install / "Contents/Java/bitwig.jar") if len(k) == IMAGE_KEY_LEN]
    key = next((k for k in keys if parses(decrypt(first, k))), None)
    if key is None:
        sys.exit(f"no {IMAGE_KEY_LEN}-byte literal in bitwig.jar decrypts {names[0]}: the format changed")
    print(f"Bitwig {version}: nitro-image key found and verified; keys.json -> {write_keys_file(image_key_hex=key.hex())}")

    failed = []
    for name in names:
        blob = decrypt(image.read(name), key)
        rel = Path(name).with_suffix("")
        dec = out / "corpus" / rel.with_suffix(".dec")
        dec.parent.mkdir(parents=True, exist_ok=True)
        dec.write_bytes(blob)
        try:
            text = pretty_print(decompile_nitrobin(blob))
        except Exception as exc:  # keep going; report at the end
            failed.append(f"{name}: {exc}")
            continue
        src = out / "src" / rel.with_suffix(".nitro")
        src.parent.mkdir(parents=True, exist_ok=True)
        src.write_text(text)
    print(f"{len(names) - len(failed)}/{len(names)} modules decompiled -> {out}/src")
    for line in failed:
        print("  FAILED", line)

    build_atlas.main(["--corpus", str(out / "corpus"), "--out", str(out / "atlas")])
    print("NITRO_CORPUS_OK" if not failed else "NITRO_CORPUS_PARTIAL")
    return 1 if failed else 0


if __name__ == "__main__":
    raise SystemExit(main())
