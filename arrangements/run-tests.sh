#!/bin/sh
# Offline tests of the stored formats (list, slots, backup, trash), of Restore's plan and of finding samples. Run build.sh first (or tools/check-offline.sh): this uses
# its classes and Bitwig's own jar (the compile jar holds only stubs, which don't load). Bitwig isn't started. Usage: sh run-tests.sh
set -eu
HERE=$(cd "$(dirname "$0")" && pwd)
JDK=${JDK25:-$(/usr/libexec/java_home -v 25 2>/dev/null || echo "${JAVA_HOME:-}")}
[ -d "$HERE/build/classes/dev" ] || { echo "run build.sh first"; exit 1; }
BW="/Applications/Bitwig Studio.app/Contents/Java"
# The mod's log lines need Patchbay's own API: the newest one the Launcher installed.
API=$(ls -t "$HOME/Library/Application Support/PatchbayLauncher/installs"/*/modkit/bml-api.jar 2>/dev/null | head -1)
[ -n "$API" ] || { echo "no Patchbay install found (bml-api.jar)"; exit 1; }
CP="$HERE/build/classes:$BW/bitwig.jar:$BW/libs.jar:$API"
OUT="$HERE/build/test-classes"
rm -rf "$OUT"; mkdir -p "$OUT"
"$JDK/bin/javac" --release 21 -proc:none -encoding UTF-8 -cp "$CP" -d "$OUT" "$HERE"/test/dev/local/arrangements/*.java
"$JDK/bin/java" -cp "$OUT:$CP" dev.local.arrangements.FormatTests
"$JDK/bin/java" -cp "$OUT:$CP" dev.local.arrangements.RestoreTests
