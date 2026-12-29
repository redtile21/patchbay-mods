"""Build the EB BlackStrip factory presets.

Each preset is a strip with a unit in each slot, the unit settings, the strip's macro knobs set to match, and
remote control pages whose controls are named after what they do in that preset ("Comp Thresh", not "Slot 3 Knob 1").

    python3 make_presets.py [OUT_DIR]     # default: this folder; needs the blueprint's bwmodule-parser

templates/Init.bwpreset is the strip saved from Bitwig at default settings (Gain, EQ, Compressor, Saturation and Limiter
loaded). A preset keeps each unit as its parameters' values and its
displays' shader code, in the order of the device's components, so a unit's state is made from its built .bwdevice
(../built/Bitwig-6.1.10) and spec.py. Every run first checks that this gives what Bitwig saved for the units in
Init; the strip's drawings are replaced by the built ones, so a new Init is only needed when a run asks for it. templates/remote-pages.json holds one hand-made remote control page (its entries are the patterns for ours).
"""
from __future__ import annotations

import copy
import json
import math
import os
import subprocess
import sys
from pathlib import Path
from tempfile import TemporaryDirectory

HERE = Path(__file__).resolve().parent
BUILT = HERE.parent / "built" / "Bitwig-6.1.10"
PARSER = Path(os.environ.get("BLUEPRINT", Path.home() / "dev/bitwig-devices-blueprint")) \
    / "tools/document_codec/target/release/bwmodule-parser"
UNIT_DIRS = {"Gain": "gain", "EQ": "eq", "Compressor": "compressor", "Saturation": "saturation", "Limiter": "limiter",
             "Gate": "gate", "De-esser": "deesser", "Transient": "transient", "Clipper": "clipper"}
KINDS = ("Bypass", "Gain", "EQ", "Compressor", "Saturation", "Limiter", "Gate", "De-esser", "Transient", "Clipper", "Visualizer")

# The strip's three macro knobs per unit (as the mod links them) and their short names on a controller, in the
# order they matter most (rank 0 goes on the first remote page).
SHORT = {"Gain": "Gain", "EQ": "EQ", "Compressor": "Comp", "Saturation": "Sat", "Limiter": "Lim", "Gate": "Gate",
         "De-esser": "DeEss", "Transient": "Trans", "Clipper": "Clip"}
KNOBS = {   # unit -> (param of knob 1, 2, 3), "ENHANCE" is the EQ's low and high gain together (0..6 dB)
    "Gain": ("GAIN", "PAN", "WIDTH"), "EQ": ("LP_HZ", "HP_HZ", "ENHANCE"), "Compressor": ("THRESHOLD", "RATIO", "MAKEUP"),
    "Saturation": ("DRIVE", "TONE", "MIX"), "Limiter": ("INPUT_GAIN", "CEILING", "RELEASE"),
    "Gate": ("THRESHOLD", "RANGE", "RELEASE"), "De-esser": ("FREQ_HZ", "THRESHOLD", "RANGE"),
    "Transient": ("ATTACK", "SUSTAIN", "OUTPUT"), "Clipper": ("INPUT_GAIN", "CEILING", "SOFTNESS"),
}
RANK = {    # unit -> knob numbers (1..3) from most to least useful
    "Gain": (1, 3, 2), "EQ": (2, 3, 1), "Compressor": (1, 2, 3), "Saturation": (1, 3, 2), "Limiter": (1, 2, 3),
    "Gate": (1, 2, 3), "De-esser": (2, 1, 3), "Transient": (1, 2, 3), "Clipper": (1, 2, 3),
}
LABEL = {"GAIN": "Gain", "PAN": "Pan", "WIDTH": "Width", "LP_HZ": "LPF", "HP_HZ": "HPF", "ENHANCE": "Enhance",
         "THRESHOLD": "Thresh", "RATIO": "Ratio", "MAKEUP": "Makeup", "DRIVE": "Drive", "TONE": "Tone", "MIX": "Mix",
         "INPUT_GAIN": "Input", "CEILING": "Ceiling", "RELEASE": "Release", "RANGE": "Range", "FREQ_HZ": "Freq",
         "ATTACK": "Attack", "SUSTAIN": "Sustain", "OUTPUT": "Output", "SOFTNESS": "Soft"}
ENHANCE_DB = 6.0


def spec(unit):
    ns = {}
    exec((HERE.parent / "devices" / f"eb-{UNIT_DIRS[unit]}" / "spec.py").read_text(), ns)
    return ns["SPEC"]


# ---- the presets: slots (unit, {param: value}), strip settings ----
PRESETS = {
    "EB BlackStrip Default": {
        "slots": [("Gain", {}), ("EQ", {}), ("Compressor", {}), ("Saturation", {}), ("Limiter", {}), None],
    },
    "Vocal": {
        "slots": [
            ("Gain", {}),
            ("EQ", {"HP_HZ": 80, "HP_SLOPE": "12 dB", "LOW_SHAPE": "Bell", "LOW_GAIN": -2.5, "LOW_HZ": 280,
                    "LOW_Q": 1.2, "HM_GAIN": 2.0, "HM_HZ": 3200, "HM_Q": 0.9, "HIGH_GAIN": 1.5, "HIGH_HZ": 10000,
                    "MODE": "Console", "AIR": "Air +2"}),
            ("Compressor", {"MODE": "Opto", "THRESHOLD": -22, "RATIO": 3, "ATTACK": 10, "RELEASE": 120, "MAKEUP": 4}),
            ("De-esser", {"FREQ_HZ": 6500, "THRESHOLD": -30, "RANGE": 6, "RELEASE": 60}),
            ("Saturation", {"TYPE": "Tube", "DRIVE": 6, "MIX": 35, "AUTO_GAIN": True}),
            None,
        ],
    },
    "Drum Bus": {
        "slots": [
            ("Transient", {"ATTACK": 25, "SUSTAIN": -10}),
            ("EQ", {"HP_HZ": 25, "LOW_GAIN": 2, "LOW_HZ": 60, "LM_GAIN": -1.5, "LM_HZ": 400,
                    "HIGH_GAIN": 2, "HIGH_HZ": 10000}),
            ("Compressor", {"MODE": "VCA", "THRESHOLD": -18, "RATIO": 4, "ATTACK": 30, "RELEASE": 100, "MAKEUP": 3,
                            "MIX": 60, "SC_HPF": 80}),
            ("Saturation", {"TYPE": "Tape", "DRIVE": 8, "MIX": 50, "AUTO_GAIN": True}),
            ("Clipper", {"INPUT_GAIN": 2, "CEILING": -1, "SOFTNESS": 40, "AUTO_GAIN": True}),
            None,
        ],
    },
    "Bass": {
        "slots": [
            ("Gain", {}),
            ("EQ", {"HP_HZ": 30, "LOW_GAIN": 2, "LOW_HZ": 80, "LM_GAIN": -3, "LM_HZ": 250, "LM_Q": 1.2,
                    "HM_GAIN": 2, "HM_HZ": 900}),
            ("Compressor", {"MODE": "Opto", "THRESHOLD": -20, "RATIO": 4, "ATTACK": 20, "RELEASE": 150, "MAKEUP": 4}),
            ("Saturation", {"TYPE": "Transformer", "DRIVE": 8, "MIX": 60, "AUTO_GAIN": True}),
            ("Clipper", {"CEILING": -1, "SOFTNESS": 50}),
            None,
        ],
    },
    "Acoustic": {
        "slots": [
            ("EQ", {"HP_HZ": 70, "LOW_SHAPE": "Bell", "LOW_GAIN": -3, "LOW_HZ": 220, "LOW_Q": 1.2,
                    "HM_GAIN": 1.5, "HM_HZ": 4000, "HIGH_GAIN": 2, "HIGH_HZ": 12000}),
            ("Compressor", {"MODE": "Opto", "THRESHOLD": -20, "RATIO": 2.5, "ATTACK": 15, "RELEASE": 150, "MAKEUP": 2}),
            ("Saturation", {"TYPE": "Tape", "DRIVE": 3, "MIX": 30, "AUTO_GAIN": True}),
            None, None, None,
        ],
    },
    "Mix Bus": {
        "slots": [
            ("EQ", {"MODE": "Console", "LOW_GAIN": 1, "LOW_HZ": 60, "HIGH_GAIN": 1, "HIGH_HZ": 12000, "AIR": "Air +2"}),
            ("Compressor", {"MODE": "VCA", "THRESHOLD": -12, "RATIO": 2, "ATTACK": 30, "RELEASE": 100, "MAKEUP": 1.5,
                            "SC_HPF": 60}),
            ("Saturation", {"TYPE": "Console", "DRIVE": 3, "AUTO_GAIN": True}),
            None, None, None,
        ],
        "strip": {"CHARACTER": "Analog", "CHARACTER_AMOUNT": 40.0},
    },
    "Master": {
        "slots": [
            ("EQ", {"HP_HZ": 22, "HP_SLOPE": "12 dB"}),
            ("Compressor", {"MODE": "VCA", "THRESHOLD": -8, "RATIO": 1.5, "ATTACK": 30, "RELEASE": 200, "KNEE": 12,
                            "MAKEUP": 1, "SC_HPF": 60}),
            ("Saturation", {"TYPE": "Tape", "DRIVE": 2, "MIX": 30, "AUTO_GAIN": True}),
            ("Clipper", {"CEILING": -0.5, "SOFTNESS": 50}),
            ("Limiter", {"MODE": "Transparent", "INPUT_GAIN": 2, "CEILING": -1, "AUTO_RELEASE": True, "TRUE_PEAK": True}),
            None,
        ],
    },
}
STRIP_CHOICES = {"CHARACTER": ("Clean", "Analog", "Tube", "Tape")}


def fields(o):
    return o["Object"]["fields"] if "Object" in o else o["fields"]


def children(meta):
    return meta["#164"]["value"]["fields"]["child_presets#524"]["value"]


def ident(cp):
    return fields(cp)["identifier#697"]["value"]


STEP = "_STEP"      # what a stepped knob's saved name ends in, when it was a dropdown (spec.py "stepped_suffix")


def param(cp):
    """The parameter's name in spec.py and in the recipes below."""
    return ident(cp).removesuffix(STEP)


def renamed(u, built):
    """A unit saved before the stepped knobs were renamed (devices 1.0.0 to 1.0.2), as the renamed device saves it."""
    u = copy.deepcopy(u)
    names = {ident(cp) for cp in children(fields(built))}
    for cp in children(fields(u)):
        if ident(cp) not in names and ident(cp) + STEP in names:
            fields(cp)["identifier#697"]["value"] += STEP
    fields(u)["revision#13648"]["value"] = fields(built)["revision#13648"]["value"]
    # the unused helper the shared drawing code has gained since: take the built shader if that is the only difference
    for a, b in zip(children(fields(u)), children(fields(built))):
        fa, fb = fields(a), fields(b)
        if "#16331" in fa and "#16331" in fb and fb["#16331"]["value"].replace(UNUMBER, "") == fa["#16331"]["value"]:
            fa["#16331"] = fb["#16331"]
    return u


def _unumber():
    frame = (HERE.parent / "devices/eb-unit/retro.sksl").read_text()
    start = frame.index("// Unsigned number with one decimal")
    return frame[start:frame.index("\n}\n", start) + 3]


UNUMBER = _unumber()


def decode(path):
    return json.loads(subprocess.run([str(PARSER), "to-json", str(path)], check=True, capture_output=True, text=True).stdout)


def units_in(meta):
    """slot number -> the unit saved in it"""
    out = {}
    for cp in children(meta):
        if ident(cp).endswith("_CHAIN"):
            for u in fields(cp)["#2273"]["value"]["fields"]["#841"]["value"]["fields"]["#135"]["value"]:
                out[int(ident(cp)[4])] = u
    return out


def entry(class_id, identifier, **values):
    return {"Object": {"class_id": class_id, "class_name": "", "fields": {
        "identifier#697": {"type": "String", "value": identifier}, **values}}}


def unit_state(unit, shell):
    """A unit at its default settings, as Bitwig saves it. shell: any saved unit (the fields all units share)."""
    sp = spec(unit)
    defaults = {d[1]: d[4] for d in sp["decimals"]}
    defaults.update({c[1]: c[3] for c in sp["choices"]})
    defaults.update({t[1]: t[2] for t in sp.get("toggles", [])})
    body = decode(BUILT / f"EB {unit}.bwdevice")["body"]["fields"]
    kids = []
    for c in body["child_components#173"]["value"]:
        o = c.get("Object", c)
        i = o["fields"].get("preset_identifier#701", {}).get("value")
        if o["class_id"] == 5512:      # a drawing: its shader
            kids.append(entry(5516, i, **{"#16331": {"type": "String", "value": o["fields"]["#16316"]["value"]}}))
        elif o["class_id"] == 289:     # a knob
            kids.append(entry(133, i, **{"value#310": {"type": "Double", "value": float(defaults[i])}}))
        elif o["class_id"] == 180:     # a chooser
            kids.append(entry(247, i, **{"value#627": {"type": "Byte", "value": defaults[i]},
                                         "is_legacy_preset_with_index_as_value#2003": {"type": "Bool", "value": False}}))
        elif o["class_id"] == 394:     # a stepped knob (integer_value_atom): saved as its index
            kids.append(entry(393, i, **{"value#816": {"type": "Byte", "value": defaults[i.removesuffix(STEP)]}}))
        elif o["class_id"] == 87:      # a toggle
            kids.append(entry(127, i, **{"#303": {"type": "Bool", "value": defaults[i]}}))
        elif i:
            raise SystemExit(f"EB {unit}: don't know how Bitwig saves {i} (class {o['class_id']})")
    u = copy.deepcopy(shell)
    f = fields(u)
    f["#154"]["value"] = body["device_name#386"]["value"]
    f["#153"]["value"] = body["device_UUID#385"]["value"]
    f["revision#13648"]["value"] = body["device_revision#13647"]["value"]
    f["#164"]["value"]["fields"]["child_presets#524"]["value"] = kids
    return u


def set_value(cp, value, choices=None):
    f = fields(cp)
    if "value#310" in f:
        f["value#310"]["value"] = float(value)
    elif "#303" in f:
        f["#303"]["value"] = bool(value)
    elif "value#627" in f:
        f["value#627"]["value"] = choices.index(value) if isinstance(value, str) else int(value)
    elif "value#816" in f:             # a stepped knob
        f["value#816"]["value"] = choices.index(value) if isinstance(value, str) else int(value)
    else:
        raise KeyError(ident(cp))


def build_unit(template, unit, values):
    u = copy.deepcopy(template)
    sp = spec(unit)
    defaults = {d[1]: d[4] for d in sp["decimals"]}
    defaults.update({c[1]: c[2][c[3]] for c in sp["choices"]})
    defaults.update({t[1]: t[2] for t in sp.get("toggles", [])})
    choices = {c[1]: c[2] for c in sp["choices"]}
    # frequencies are written in Hz here; log-domain knobs store ln(Hz)
    values = {k: (math.log(v) if k in sp.get("log_params", ()) else v) for k, v in values.items()}
    unknown = set(values) - set(defaults)
    if unknown:
        raise KeyError(f"{unit}: no parameter {sorted(unknown)}")
    for cp in children(fields(u)):
        i = param(cp)
        if i in defaults:
            set_value(cp, values.get(i, defaults[i]), choices.get(i))
    return u, {**defaults, **values}


def knob_pct(unit, k, vals):
    p = KNOBS[unit][k]
    if p == "ENHANCE":
        return max(0.0, min(1.0, vals["LOW_GAIN"] / ENHANCE_DB)) * 100.0
    d = next(d for d in spec(unit)["decimals"] if d[1] == p)
    return max(0.0, min(1.0, (vals[p] - d[2]) / (d[3] - d[2]))) * 100.0


def remote_pages(meta, slots):
    """Three pages: the most useful knob of every loaded unit, then the next, then the last; strip controls fill up."""
    meta["#6789"] = json.loads((HERE / "templates/remote-pages.json").read_text())
    pages = meta["#6789"]["value"]["fields"]["#6782"]["value"]
    templates = {}
    for page in pages:
        for sl in fields(page)["#6778"]["value"]:
            templates[fields(sl)["#6780"]["value"].split("/")[1]] = sl
    def slot(target, label, index, kind):
        s = copy.deepcopy(templates[kind])
        f = fields(s)
        f["#6780"]["value"] = "CONTENTS/" + target
        f["#6792"]["value"] = index
        f["#6779"]["value"] = label
        return s
    extras = [[("OUTPUT_GAIN", "Out", "OUTPUT_GAIN")],
              [("CHARACTER_AMOUNT", "Char Amount", "SLOT1_K1"), ("CHARACTER", "Character", "CHARACTER")],
              [("CHARACTER_INPUT", "Char Input", "AB"), ("AB", "A/B", "AB")]]
    new = []
    for rank, title in enumerate(("Main", "Shape", "Detail")):
        entries = []
        for n, s in enumerate(slots, start=1):
            if s is None:
                continue
            unit = s[0]
            k = RANK[unit][rank]
            label = {"GAIN": "Trim", "PAN": "Pan", "WIDTH": "Width"}[KNOBS[unit][k - 1]] if unit == "Gain" \
                else f"{SHORT[unit]} {LABEL[KNOBS[unit][k - 1]]}"
            entries.append((f"SLOT{n}_K{k}", label, "SLOT1_K1"))
        entries = entries[:6] + extras[rank]
        page = copy.deepcopy(pages[0])
        f = fields(page)
        f["#7017"]["value"] = title
        f["#6778"]["value"] = [slot(t, lab, i, kind) for i, (t, lab, kind) in enumerate(entries)]
        new.append(page)
    meta["#6789"]["value"]["fields"]["#6782"]["value"] = new


def build(name, recipe, base, units):
    doc = copy.deepcopy(base)
    meta = doc["body"]["fields"]["#5153"]["value"]["fields"]
    meta["preset_name#4830"]["value"] = name
    slots = recipe["slots"]
    strip_vals = {"OUTPUT_GAIN": 0.0, "LUFS_TARGET": 3, "CHARACTER": "Clean", "CHARACTER_AMOUNT": 50.0,
                  "CHARACTER_INPUT": False, "AB": False, **{f"MOVE_{n}": False for n in range(1, 6)}}
    strip_vals.update(recipe.get("strip", {}))
    knob_vals = {}
    for n, s in enumerate(slots, start=1):
        strip_vals[f"SLOT{n}_TYPE"] = KINDS.index(s[0]) if s else 0
        for k in range(3):
            knob_vals[f"SLOT{n}_K{k + 1}"] = 50.0
    unit_objs = {}
    for n, s in enumerate(slots, start=1):
        if s is None:
            continue
        unit, values = s
        obj, vals = build_unit(units[unit], unit, values)
        unit_objs[n] = obj
        for k in range(3):
            knob_vals[f"SLOT{n}_K{k + 1}"] = round(knob_pct(unit, k, vals), 4)
    strip_vals.update(knob_vals)
    # each knob's hidden anchor: the unit moves by knob minus anchor, so they start equal
    strip_vals.update({i.replace("_K", "_A"): v for i, v in knob_vals.items()})
    used = set()
    for cp in children(meta):
        i = ident(cp)
        if i in strip_vals:
            used.add(i)
            set_value(cp, strip_vals[i], STRIP_CHOICES.get(i, KINDS))
        elif i.endswith("_CHAIN"):
            n = int(i[4])
            lst = fields(cp)["#2273"]["value"]["fields"]["#841"]["value"]["fields"]["#135"]
            lst["value"] = [unit_objs[n]] if n in unit_objs else []
    if set(strip_vals) - used:
        raise SystemExit(f"{name}: the strip has no {sorted(set(strip_vals) - used)}")
    remote_pages(meta, slots)
    return doc


def main(out_dir=HERE):
    base = decode(HERE / "templates/Init.bwpreset")
    meta = base["body"]["fields"]["#5153"]["value"]["fields"]
    saved = units_in(meta)
    shell = next(iter(saved.values()))
    units = {unit: unit_state(unit, shell) for unit in UNIT_DIRS}
    for n, u in saved.items():
        name = fields(u)["#154"]["value"]
        ours = {ident(cp): cp for cp in children(fields(units[name[3:]]))}
        theirs = {ident(cp): cp for cp in children(fields(renamed(u, units[name[3:]])))}
        off = [i for i, cp in theirs.items() if i not in ours or ("#16331" not in fields(cp) and cp != ours[i])]
        if off:
            raise SystemExit(f"{name} in templates/Init.bwpreset isn't the built device at its defaults ({off}): save a new Init")
        new = [i for i in ours if i not in theirs or ours[i] != theirs[i]]
        print(f"checked {name}: made as Bitwig saved it" + (f"; newer than Init: {', '.join(new)}" if new else ""))
    strip = {ident(cp): fields(cp)["#16331"] for cp in children(meta) if "#16331" in fields(cp)}
    for c in decode(BUILT / "EB BlackStrip.bwdevice")["body"]["fields"]["child_components#173"]["value"]:
        o = c.get("Object", c)
        i = o["fields"].get("preset_identifier#701", {}).get("value")
        if o["class_id"] == 5512:        # the presets carry the built strip's drawings, not Init's
            if i not in strip:
                raise SystemExit(f"Init has no display {i}: save a new Init")
            strip[i]["value"] = o["fields"]["#16316"]["value"]
    out = Path(out_dir)
    out.mkdir(parents=True, exist_ok=True)
    with TemporaryDirectory() as tmp:
        for name, recipe in PRESETS.items():
            src = Path(tmp) / f"{name}.json"
            src.write_text(json.dumps(build(name, recipe, base, units)))
            subprocess.run([str(PARSER), "from-json", str(src), str(out / f"{name}.bwpreset")], check=True, capture_output=True)
            print("built", name)


if __name__ == "__main__":
    main(*sys.argv[1:])
