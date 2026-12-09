#!/bin/sh
# Builds the mod into ./out/clip-panel (macOS). Needs: JDK 25, Patchbay folder, Bitwig Studio 6.1.10 (macOS).
# The source uses macOS 6.1.10 names; mod.json ships it for Windows 6.1.4, which every map knows.
set -eu
HERE=$(cd "$(dirname "$0")" && pwd)
# JDK 25 (the mod kit needs it): $JDK25, else macOS's java_home, else JAVA_HOME.
JDK=${JDK25:-$(/usr/libexec/java_home -v 25 2>/dev/null || echo "${JAVA_HOME:-}")}
export JAVA_HOME="$JDK" # retarget-mod.py runs Java from JAVA_HOME
PB=${PATCHBAY:-$HOME/Desktop/Bitwig Patchbay}
BW="/Applications/Bitwig Studio.app/Contents/Java"
KIT="$PB/modkit"
WORK="$HERE/build"; OUT="$HERE/out/clip-panel"
COMPILE="$HERE/build-cache/bitwig-compile.jar"
rm -rf "$WORK" "$OUT"; mkdir -p "$WORK/classes" "$OUT" "$HERE/build-cache"
[ -f "$COMPILE" ] || "$JDK/bin/java" -jar "$KIT/bml-modkit.jar" compile-jar "$BW/bitwig.jar" "$COMPILE"
CP="$COMPILE:$BW/libs.jar:$KIT/bml-api.jar"
(cd "$HERE/src" && "$JDK/bin/javac" --release 21 -proc:none -encoding UTF-8 -implicit:none -sourcepath . -cp "$CP" -d "$WORK/classes" $(find . -name '*.java'))
"$JDK/bin/java" -jar "$KIT/bml-modkit.jar" finish "$WORK/classes" "$WORK/hooks.json" "$BW/bitwig.jar" "$BW/libs.jar"
"$JDK/bin/jar" --create --file "$OUT/helper.jar" -C "$WORK/classes" .
python3 "$HERE/finish_manifest.py" "$HERE/mod.json" "$WORK/hooks.json" "$OUT/mod.json"
# Compiled against this Mac's Bitwig (macOS 6.1.10); mod.json ships it for Windows 6.1.4, which every map knows.
python3 "$HERE/../retarget-mod.py" "$OUT"
cp "$HERE/README.md" "$HERE/build.json" "$OUT/"; cp -R "$HERE"/package/* "$OUT/"
echo BUILD_OK "$OUT"
