#!/bin/sh
# Offline tests for wigtable's core on macOS (as run-tests.ps1 on Windows; no Bitwig, no Patchbay needed):
#   1. compiles src/.../core + test/ with plain javac
#   2. CoreTests: byte-identical round trip of every factory .wt (read in place, never copied), synthetic tables,
#      bad-file rejection, frame ops, shapes, modifiers, filter and shaper shapes
#   3. tools/py/crosscheck.py (run with uv, NumPy): an independent model checks the generated tables
# Usage: sh run-tests.sh
set -eu
MOD=$(cd "$(dirname "$0")" && pwd)
JDK=${JAVA_HOME:-$(/usr/libexec/java_home 2>/dev/null || true)}
JAVAC="$JDK/bin/javac"; JAVA="$JDK/bin/java"
BUILD="$MOD/build/test-classes"; OUT="$MOD/build/test-out"
rm -rf "$BUILD"; mkdir -p "$BUILD" "$OUT"
find "$MOD/src/dev/redtile21/wigtable/core" "$MOD/test" -name '*.java' > "$MOD/build/test-sources.txt"
"$JAVAC" --release 21 -encoding UTF-8 -d "$BUILD" @"$MOD/build/test-sources.txt"
P="$HOME/Library/Application Support/Bitwig/Bitwig Studio/installed-packages"
"$JAVA" -cp "$BUILD" dev.redtile21.wigtable.core.CoreTests "$OUT" ${P:+"$P"}
uv run --quiet --with numpy python "$MOD/tools/py/crosscheck.py" "$OUT"
