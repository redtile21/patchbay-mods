#!/bin/sh
# Builds a mod and checks it offline the way Bitwig will load it, without touching the Launcher's install:
#   1. sh <mod-id>/build.sh (with PATCHBAY pointing at the Launcher's install)
#   2. copies the Launcher's install to a cache folder (rsync, fast after the first run), puts the new build in it,
#      and runs Patchbay's preparation there with exactly the mods the Launcher enables
#   3. reports PREPARE_OK, any WARNING in the mod's helper remap, and any target that isn't MAPPED
#   4. with --install: copies the build into the Launcher's install, where Bitwig loads it at its next start
#
# Usage: sh tools/check-offline.sh <mod-id> [--install]
# Env:   LAUNCHER_INSTALL  the Launcher's Patchbay install (default: the newest under PatchbayLauncher/installs)
#        BITWIG_JAVA       Bitwig's Java folder, the one holding bitwig.jar
#                          (default: /Applications/Bitwig Studio.app/Contents/Java)
#        CHECK_CACHE       where the copy lives (default: $TMPDIR/patchbay-offline-check)
# macOS only for now. Ends with CHECK_OFFLINE_OK, or CHECK_OFFLINE_FAILED and the reason.
set -eu
ID=${1:?usage: sh tools/check-offline.sh <mod-id> [--install]}
INSTALL_TOO=${2:-}
REPO=$(cd "$(dirname "$0")/.." && pwd)
fail() { echo "CHECK_OFFLINE_FAILED: $*"; exit 1; }

[ -d "$REPO/$ID" ] || fail "no mod folder $REPO/$ID"
if [ -z "${LAUNCHER_INSTALL:-}" ]; then
    LAUNCHER_INSTALL=$(ls -dt "$HOME/Library/Application Support/PatchbayLauncher/installs"/*/ 2>/dev/null | head -1)
fi
LAUNCHER_INSTALL=${LAUNCHER_INSTALL%/}
[ -f "$LAUNCHER_INSTALL/loader/prepare-mod.sh" ] || fail "no Patchbay install at '$LAUNCHER_INSTALL' (set LAUNCHER_INSTALL)"
BITWIG_JAVA=${BITWIG_JAVA:-/Applications/Bitwig Studio.app/Contents/Java}
[ -f "$BITWIG_JAVA/bitwig.jar" ] || fail "no bitwig.jar in '$BITWIG_JAVA' (set BITWIG_JAVA)"
TMP=${TMPDIR:-/tmp}; CACHE=${CHECK_CACHE:-${TMP%/}/patchbay-offline-check}

echo "== build $ID"
PATCHBAY="$LAUNCHER_INSTALL" sh "$REPO/$ID/build.sh" | tail -3
OUT="$REPO/$ID/out/$ID"
[ -f "$OUT/mod.json" ] || fail "the build left no $OUT/mod.json"

echo "== copy the Launcher's install to $CACHE"
mkdir -p "$CACHE"
rsync -a --delete --exclude "mods/$ID/" "$LAUNCHER_INSTALL/" "$CACHE/"
rm -rf "$CACHE/mods/$ID"
cp -R "$OUT" "$CACHE/mods/$ID"

echo "== prepare (the mods the Launcher enables)"
LOG="$CACHE/check-offline.log"
(cd "$CACHE" && BML_MOD_SELECTION_ACTIVE=1 BML_ENABLED_MODS_FILE="$CACHE/state/launch-enabled-mods.txt" \
    sh loader/prepare-mod.sh "$BITWIG_JAVA" "$CACHE/mods") > "$LOG" 2>&1 || true
grep -q PREPARE_OK "$LOG" || { tail -20 "$LOG"; fail "no PREPARE_OK (full log: $LOG)"; }
grep -qx "$ID" "$CACHE/state/launch-enabled-mods.txt" 2>/dev/null \
    || echo "note: $ID isn't ticked in the Launcher, so this preparation didn't load it; tick it and run again"
WARN=$(grep -ci warn "$LOG" || true)
REMAP=$(find "$CACHE/loader/mod-runtime" -name "helper-remap-$ID.txt" | head -1)
RWARN=0; [ -n "$REMAP" ] && RWARN=$(grep -c WARNING "$REMAP" || true)
TSV=$(find "$CACHE/loader/mod-runtime" -name target-resolution.tsv | head -1)
UNMAPPED=0; [ -n "$TSV" ] && UNMAPPED=$(grep "$ID" "$TSV" | grep -vc MAPPED || true)
echo "PREPARE_OK, warnings in the log: $WARN, in the helper remap: $RWARN, targets not MAPPED: $UNMAPPED"
[ "$WARN" = 0 ] && [ "$RWARN" = 0 ] && [ "$UNMAPPED" = 0 ] || fail "see $LOG and $CACHE/loader/mod-runtime/"

if [ "$INSTALL_TOO" = "--install" ]; then
    rm -rf "$LAUNCHER_INSTALL/mods/$ID"
    cp -R "$OUT" "$LAUNCHER_INSTALL/mods/$ID"
    echo "installed $(python3 -c "import json,sys;m=json.load(open(sys.argv[1]))['mod'];print(m['id'],m['version'])" "$OUT/mod.json") into $LAUNCHER_INSTALL/mods"
    echo "Restart Bitwig only. Restarting the Launcher puts back the version it has selected."
fi
echo CHECK_OFFLINE_OK
