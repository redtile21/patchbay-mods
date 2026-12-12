#!/bin/sh
# Builds the mod into ./out/wigtable (macOS). Needs: JDK 25, Patchbay folder, Bitwig Studio 6.1.10 (macOS).
# The source uses macOS 6.1.10 names; mod.json ships it for Windows 6.1.4, which every map knows.
# build.ps1 is the older Windows script (Windows 6.1.7 names) and no longer matches the sources.
set -eu
HERE=$(cd "$(dirname "$0")" && pwd)
# JDK 25 (the mod kit needs it): $JDK25, else macOS's java_home, else JAVA_HOME.
JDK=${JDK25:-$(/usr/libexec/java_home -v 25 2>/dev/null || echo "${JAVA_HOME:-}")}
export JAVA_HOME="$JDK" # retarget-mod.py runs Java from JAVA_HOME
PB=${PATCHBAY:-$HOME/Desktop/Bitwig Patchbay}
BW="/Applications/Bitwig Studio.app/Contents/Java"
KIT="$PB/modkit"
WORK="$HERE/build"; OUT="$HERE/out/wigtable"
COMPILE="$HERE/build-cache/bitwig-compile.jar"
rm -rf "$WORK" "$OUT"; mkdir -p "$WORK/classes" "$OUT" "$HERE/build-cache"
[ -f "$COMPILE" ] || "$JDK/bin/java" -jar "$KIT/bml-modkit.jar" compile-jar "$BW/bitwig.jar" "$COMPILE"
# Frameworks it compiles against (their helper jars; Patchbay provides them at runtime, never shipped).
FW=""
for m in action-menu-composition-framework notifications-framework panel-management-framework \
        preferences-composition-framework; do
    FW="$FW:$PB/mods/$m/helper.jar"
done
CP="$COMPILE:$BW/libs.jar:$KIT/bml-api.jar$FW"
(cd "$HERE/src" && "$JDK/bin/javac" --release 21 -proc:none -encoding UTF-8 -implicit:none -sourcepath . -cp "$CP" -d "$WORK/classes" $(find . -name '*.java'))
"$JDK/bin/java" -jar "$KIT/bml-modkit.jar" finish "$WORK/classes" "$WORK/hooks.json" "$BW/bitwig.jar" "$BW/libs.jar"
"$JDK/bin/jar" --create --file "$OUT/helper.jar" -C "$WORK/classes" .
python3 "$HERE/finish_manifest.py" "$HERE/mod.json" "$WORK/hooks.json" "$OUT/mod.json"
# Compiled against this Mac's Bitwig (macOS 6.1.10); mod.json ships it for Windows 6.1.4, which every map knows.
python3 "$HERE/../retarget-mod.py" "$OUT"
cp "$HERE/README.md" "$HERE/MANUAL.md" "$HERE/build.json" "$OUT/"; cp -R "$HERE"/package/* "$OUT/"
# Every descriptor in package/ must be registered and every file resource must exist: a missing registration
# still prepares cleanly, and the framework then silently skips the mod (seen: "views: 0").
python3 - "$OUT" <<'EOF'
import json, os, sys
out = sys.argv[1]
m = json.load(open(os.path.join(out, "mod.json")))
reg = {r["descriptor"] for r in m.get("registrations", [])}
bad = [f"{d} has no registration" for d in os.listdir(out) if d.endswith(".properties") and d not in reg]
bad += [f"resource {k}: {v['path']} missing" for k, v in m.get("resources", {}).items()
        if v.get("kind") == "file" and not os.path.isfile(os.path.join(out, v["path"]))]
if bad:
    sys.exit("BUILD_FAILED: " + "; ".join(bad))
EOF
echo BUILD_OK "$OUT"
