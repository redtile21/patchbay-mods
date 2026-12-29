"""Writes the EB devices' default remote-control pages: package/remote-controls/<device UUID>/Default.bwremotecontrols.

    python3 gen_remote_pages.py          (after building the devices; run it again when a device's controls change)

Bitwig gives a newly added device the pages in "Default.bwremotecontrols": the user's own (saved from the device's
remote controls, kept in the library's .settings/devices/<UUID>), else the one in Bitwig's own device-settings folder.
The mod answers that second question for the EB devices (RemoteControls.java) with the files made here.

A page's slot holds the parameter's path and a copy of its value type, which is taken from the built .bwdevice, so
nothing has to be saved by hand in Bitwig. Eight slots a page; an identifier that a device doesn't have stops the run.
Reads the built devices of this repository and of Patchbay-devices ($PATCHBAY_DEVICES, default ../../Patchbay-devices).
"""
import copy
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
OUT = HERE / "package" / "remote-controls"
CODEC = Path(os.environ.get("BLUEPRINT", Path.home() / "dev/bitwig-devices-blueprint")) / "tools/document_codec/target/release/bwmodule-parser"
UNITS = HERE.parent / "channel-strip" / "built" / "Bitwig-6.1.10"
OTHERS = Path(os.environ.get("PATCHBAY_DEVICES", HERE.parent.parent / "Patchbay-devices"))

# Bitwig 6.1.10's own page files and presets have these. A .bwdevice has a newer document version, and Bitwig refuses
# a page file with that one (InvalidDocumentVersionException, silently: the device just has no pages).
DOCUMENT_VERSION = 198
REVISION = ("cbeae014e98837276fda94e175f5c63e66770d79", 165070)
BITWIG = Path("/Applications/Bitwig Studio.app")

# device -> [(page, [identifiers])]. The first page holds what is reached for most.
PAGES = {
    "EB BlackStrip": [
        ("Knob 1", [f"SLOT{n}_K1" for n in range(1, 7)] + ["OUTPUT_GAIN", "AB"]),
        ("Knob 2", [f"SLOT{n}_K2" for n in range(1, 7)] + ["CHARACTER_AMOUNT", "CHARACTER"]),
        ("Knob 3", [f"SLOT{n}_K3" for n in range(1, 7)] + ["CHARACTER_INPUT", "OVERSAMPLING"])],
    "EB Gain": [("Gain", ["GAIN", "PAN", "WIDTH", "BASS_HZ", "INVERT_L", "INVERT_R", "MONO", "DC_FILTER"])],
    "EB EQ": [
        ("Main", ["HP_HZ", "LOW_GAIN", "LM_GAIN", "HM_GAIN", "HIGH_GAIN", "LP_HZ", "AIR_STEP", "OUTPUT"]),
        ("Low", ["LOW_GAIN", "LOW_HZ", "LOW_Q", "LOW_SHAPE_STEP", "LM_GAIN", "LM_HZ", "LM_Q", "MODE_STEP"]),
        ("High", ["HM_GAIN", "HM_HZ", "HM_Q", "MODE_STEP", "HIGH_GAIN", "HIGH_HZ", "HIGH_Q", "HIGH_SHAPE_STEP"]),
        ("Filters", ["HP_HZ", "HP_SLOPE_STEP", "LP_HZ", "LP_SLOPE_STEP", "AIR_STEP", "MODE_STEP", "OUTPUT"])],
    "EB Compressor": [
        ("Main", ["THRESHOLD", "RATIO", "ATTACK", "RELEASE", "KNEE", "MAKEUP", "MIX", "MODE_STEP"]),
        ("Detector", ["INPUT_GAIN", "SC_HPF", "STEREO_LINK", "DETECTOR_STEP", "AUTO_MAKEUP"])],
    "EB Saturation": [("Main", ["DRIVE", "TYPE", "BIAS", "TONE", "MIX", "OUTPUT", "AUTO_GAIN", "OVERSAMPLING"])],
    "EB Limiter": [("Main", ["INPUT_GAIN", "CEILING", "RELEASE", "LOOKAHEAD", "STEREO_LINK", "MODE_STEP", "AUTO_RELEASE", "TRUE_PEAK"])],
    "EB Gate": [
        ("Main", ["THRESHOLD", "RANGE", "ATTACK", "HOLD", "RELEASE", "HYSTERESIS", "SC_HZ", "MODE_STEP"]),
        ("Expander", ["THRESHOLD", "RATIO", "RANGE", "ATTACK", "RELEASE", "MODE_STEP"])],
    "EB De-esser": [("Main", ["THRESHOLD", "FREQ_HZ", "RANGE", "RELEASE", "MODE_STEP", "DETECT_STEP", "LISTEN"])],
    "EB Transient": [("Main", ["ATTACK", "SUSTAIN", "SPEED_STEP", "CEILING", "MIX", "OUTPUT"])],
    "EB Clipper": [("Main", ["INPUT_GAIN", "CEILING", "SOFTNESS", "TILT", "AUTO_GAIN", "DELTA", "OVERSAMPLING"])],
    "EB Visualizer": [("Displays", ["SHOW_SPECTRUM", "SHOW_SPECTROGRAM", "SHOW_WAVEFORM", "SHOW_LEVEL", "SHOW_GONIOMETER", "SHOW_BANDS"])],
    "EB BlackStrip Lite": [
        ("Main", ["GAIN", "HP_HZ", "THRESHOLD", "MAKEUP", "AMOUNT", "CHARACTER", "DRIVE", "OUTPUT"]),
        ("EQ", ["LOW_GAIN", "LOW_HZ", "LM_GAIN", "LM_HZ", "HM_GAIN", "HM_HZ", "HIGH_GAIN", "HIGH_HZ"]),
        ("Dynamics", ["THRESHOLD", "RATIO", "ATTACK", "RELEASE", "MAKEUP", "LIMIT", "HP_HZ", "LP_HZ"]),
        ("Color", ["CHARACTER", "AMOUNT", "DRIVE", "HARDNESS", "CLIP_ON", "DELTA", "MONO_HZ", "OUTPUT"])],
    "EB Enhance": [("Main", ["AMOUNT", "MODE_STEP", "MIX", "OUTPUT", "PUNCH", "OVERSAMPLING", "MATCH"])],
    "EB WaveFilter": [("Main", ["POSITION", "FREQ", "RES", "DEPTH", "MIX", "OUTPUT", "INVERT", "AUTOGAIN"])],
    "EB TableShaper": [("Main", ["POSITION", "DRIVE", "BIAS", "SPREAD", "TONE", "MIX", "OUTPUT", "AUTOGAIN"])],
}


def val(t, v):
    return {"type": t, "value": v}


def obj(cid, fields):
    return {"class_id": cid, "class_name": "", "fields": fields}


def decode(path):
    r = subprocess.run([str(CODEC), "to-json", str(path)], capture_output=True, text=True)
    if r.returncode:
        sys.exit(f"REMOTE_PAGES_FAILED: {path}: {r.stderr.strip()}")
    return json.loads(r.stdout)


def built(name):
    p = UNITS / f"{name}.bwdevice"
    p = p if p.is_file() else OTHERS / name / "build" / f"{name}.bwdevice"
    if not p.is_file():
        sys.exit(f"REMOTE_PAGES_FAILED: {name} isn't built ({p})")
    return p


def has_ref(o):
    if isinstance(o, dict):
        return o.get("type") == "ObjectRef" or any(map(has_ref, o.values()))
    return isinstance(o, list) and any(map(has_ref, o))


def document(name):
    dev = decode(built(name))
    meta = dev["metadata"]["fields"]
    uuid = meta["device_uuid"]["value"]
    types = {}
    for c in dev["body"]["fields"]["child_components#173"]["value"]:
        f = c.get("Object", c).get("fields", {})
        if "value_type#702" in f and "preset_identifier#701" in f:
            types[f["preset_identifier#701"]["value"]] = f["value_type#702"]
    pages = []
    for title, idents in PAGES[name]:
        assert len(idents) <= 8 and len(set(idents)) == len(idents), (name, title)
        slots = []
        for i, ident in enumerate(idents):
            if ident not in types or has_ref(types[ident]):
                sys.exit(f"REMOTE_PAGES_FAILED: {name} has no usable control {ident} (it has {', '.join(types)})")
            slots.append({"Object": obj(1916, {
                "#6779": val("String", ""),                         # label: "" is the parameter's own name
                "#6780": val("String", "CONTENTS/" + ident),
                "#6781": copy.deepcopy(types[ident]),
                "#6792": val("Byte", i)})})                         # the knob on the page
        pages.append({"Object": obj(1915, {
            "#7017": val("String", title),
            "#7033": val("String", "overview" if not pages else ""),    # tags, as Bitwig's own pages have
            "#6778": val("ObjectList", slots)})})
    info = dict(application_version_name=meta["application_version_name"], revision_id=val("String", REVISION[0]),
                revision_no=val("Int32", REVISION[1]), branch=val("String", "releases"), device_id=val("String", uuid), type=val("String", "application/bitwig-remote-controls"))
    return uuid, {
        "header": {**dev["header"], "document_version": DOCUMENT_VERSION, "object_offset": 0, "resources_offset": 0, "flags": 0},
        "metadata": {"class_id": 4, "class_name": "meta", "wide_names": [False] * len(info), "fields": dict(sorted(info.items()))},
        "body": obj(1967, {"#7022": val("String", uuid), "#7021": val("Object", obj(1966, {
            "#7008": val("Object", obj(1917, {"#6782": val("ObjectList", pages)}))}))}),
        "meta_nonce": "0" * 32, "body_nonce": "0" * 32}


def read_with_bitwig(paths):
    """Bitwig's own reader on every file (test/ReadPages.java)."""
    home = os.environ.get("JDK25") or subprocess.run(["/usr/libexec/java_home", "-v", "25"], capture_output=True, text=True).stdout.strip() \
        or os.environ.get("JAVA_HOME", "")
    jars = BITWIG / "Contents/Java"
    files = [f"{p}={len(re.findall('CONTENTS/', json.dumps(decode(p)['body'])))}" for p in sorted(paths)]
    r = subprocess.run([str(Path(home) / "bin/java"), f"-DinstallationRoot={BITWIG}", "-Djava.awt.headless=true", "-cp",
                        f"{jars / 'bitwig.jar'}:{jars / 'libs.jar'}", str(HERE / "test/ReadPages.java"), *files], capture_output=True, text=True)
    print(r.stdout.strip()[-3000:])
    if f"READ_PAGES_OK {len(files)}" not in r.stdout:
        sys.exit("REMOTE_PAGES_FAILED: Bitwig can't read them\n" + r.stderr[-1500:])


def main():
    if OUT.exists():
        shutil.rmtree(OUT)          # only this script writes there
    index = []
    with tempfile.TemporaryDirectory() as tmp:
        for name in PAGES:
            uuid, doc = document(name)
            path = OUT / uuid / "Default.bwremotecontrols"
            path.parent.mkdir(parents=True)
            src = Path(tmp) / "doc.json"
            src.write_text(json.dumps(doc))
            r = subprocess.run([str(CODEC), "from-json", str(src), str(path)], capture_output=True, text=True)
            if r.returncode:
                sys.exit(f"REMOTE_PAGES_FAILED: {name}: {r.stderr.strip()}")
            assert decode(path)["body"] == doc["body"], name
            index.append(f"{uuid}  {name}: {', '.join(t for t, _ in PAGES[name])}")
    (OUT / "index.txt").write_text("Default remote-control pages of the EB devices, written by gen_remote_pages.py\n" + "\n".join(index) + "\n")
    read_with_bitwig(OUT.glob("*/*.bwremotecontrols"))
    print(f"REMOTE_PAGES_OK {len(index)} devices")


if __name__ == "__main__":
    main()
