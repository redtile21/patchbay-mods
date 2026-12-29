#!/bin/sh
# Makes the two release ZIPs in ../releases (macOS):
#   eb-strip-console-<version>.zip  the mod, with its source, for Patchbay's Add Mod
#   EB-BlackStrip-<version>.zip     the devices and presets, with the README
# The version is mod.json's. When only the devices or presets changed: sh release.sh --devices <version> makes just the
# second ZIP under its own version and leaves the released mod ZIP alone. Needs what build.sh needs, plus the built devices in $DEVICES (channel-strip/built/Bitwig-6.1.10,
# made by channel-strip/build-devices.sh; BITWIG=6.1.7 builds and DEVICES=.../Bitwig-6.1.7 packages the older target).
set -eu
HERE=$(cd "$(dirname "$0")" && pwd)
STRIP=$(cd "$HERE/../channel-strip" && pwd)
DEVICES=${DEVICES:-$STRIP/built/Bitwig-6.1.10}
JDK=${JAVA_HOME:-$HOME/.local/jdk/jdk-25.0.5+8/Contents/Home}
VERSION=$(python3 -c "import json,sys; print(json.load(open(sys.argv[1]))['mod']['version'])" "$HERE/mod.json")
DEVICES_ONLY=
if [ "${1:-}" = "--devices" ]; then DEVICES_ONLY=1; VERSION=${2:?usage: sh release.sh [--devices <version>]}; fi
REL="$STRIP/releases"; STAGE="$HERE/build/release"
UNITS="Gain EQ Compressor Saturation Limiter Gate De-esser Transient Clipper"

# Every image the README shows must exist: a release never ships a broken README.
missing=0
for img in $(grep -o '](images/[^)]*)' "$HERE/README.md" | sed 's/^](//; s/)$//' | sort -u); do
  [ -f "$HERE/$img" ] || { echo "MISSING README image: $img"; missing=1; }
done
[ "$missing" = 0 ] || { echo "RELEASE_FAILED: add the images above"; exit 1; }
for d in "EB BlackStrip" "EB Visualizer"; do [ -f "$DEVICES/$d.bwdevice" ] || { echo "RELEASE_FAILED: no $DEVICES/$d.bwdevice"; exit 1; }; done
for u in $UNITS; do [ -f "$DEVICES/EB $u.bwdevice" ] || { echo "RELEASE_FAILED: no $DEVICES/EB $u.bwdevice"; exit 1; }; done

[ -n "$DEVICES_ONLY" ] || sh "$HERE/build.sh"
rm -rf "$STAGE"; mkdir -p "$STAGE" "$REL"

# The mod: the installable folder plus its source (Patchbay's mods ship their source) and checksums.
if [ -z "$DEVICES_ONLY" ]; then
M="$STAGE/eb-strip-console"
cp -R "$HERE/out/eb-strip-console" "$M"
cp -R "$HERE/src" "$M/src"; cp "$HERE/build.json" "$M/"
(cd "$M" && find . -type f ! -name SHA256SUMS.txt | sort | sed 's|^\./||' | while read -r f; do shasum -a 256 "$f"; done > SHA256SUMS.txt)
fi

# The devices: Devices/ for Patchbay's Device Folders, Presets/ for Bitwig's library.
D="$STAGE/EB BlackStrip"
mkdir -p "$D/Devices" "$D/Presets/EB BlackStrip" "$D/images"
cp "$DEVICES/EB BlackStrip.bwdevice" "$DEVICES/EB Visualizer.bwdevice" "$D/Devices/"
for u in $UNITS; do cp "$DEVICES/EB $u.bwdevice" "$D/Devices/"; done
cp "$STRIP"/presets/*.bwpreset "$D/Presets/EB BlackStrip/"
cp -R "$STRIP"/presets/units/EB* "$D/Presets/"          # the single units' (make_unit_presets.py)
cp "$HERE/README.md" "$D/"
for img in $(grep -o '](images/[^)]*)' "$HERE/README.md" | sed 's/^](//; s/)$//' | sort -u); do
  cp "$HERE/$img" "$D/$img"
done
cp "$HERE/../LICENSE" "$D/LICENSE.txt"

rm -f "$REL/EB-BlackStrip-$VERSION.zip"
if [ -z "$DEVICES_ONLY" ]; then
  rm -f "$REL/eb-strip-console-$VERSION.zip"
  (cd "$STAGE" && zip -q -r -X "$REL/eb-strip-console-$VERSION.zip" eb-strip-console -x '*.DS_Store')
fi
(cd "$STAGE" && zip -q -r -X "$REL/EB-BlackStrip-$VERSION.zip" "EB BlackStrip" -x '*.DS_Store')
[ -n "$DEVICES_ONLY" ] || echo "mod: $REL/eb-strip-console-$VERSION.zip"
echo RELEASE_OK "$REL/EB-BlackStrip-$VERSION.zip"
