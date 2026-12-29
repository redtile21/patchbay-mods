"""Build the single units' factory presets (unit_presets.py) into units/EB <Unit>/, from the built devices.

    python3 make_unit_presets.py          # after build-devices.sh; needs the blueprint's bwmodule-parser

No Init has to be saved in Bitwig: a preset on its own holds the same state as a unit in a strip preset, and
make_presets.py makes that from the built .bwdevice. The file around it is the strip's Init. Each preset also carries the
device's default remote-control pages (../../eb-strip-console/gen_remote_pages.py): one without pages would remove them.
Bitwig's own reader opens every preset at the end (../../eb-strip-console/test/ReadPages.java).
"""
import copy
import importlib.util
import json
import shutil
import subprocess
import sys
from pathlib import Path
from tempfile import TemporaryDirectory

import make_presets as strip
from unit_presets import PRESETS

HERE = Path(__file__).resolve().parent
OUT = HERE / "units"
CONSOLE = HERE.parent.parent / "eb-strip-console"
_spec = importlib.util.spec_from_file_location("gen_remote_pages", CONSOLE / "gen_remote_pages.py")
remote = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(remote)


def main():
    init = strip.decode(HERE / "templates/Init.bwpreset")
    meta = init["body"]["fields"]["#5153"]["value"]["fields"]
    shell = next(iter(strip.units_in(meta).values()))
    if OUT.exists():
        shutil.rmtree(OUT)                   # only this script writes there
    made = []
    with TemporaryDirectory() as tmp:
        for unit, presets in PRESETS.items():
            device = f"EB {unit}"
            base = strip.unit_state(unit, shell)
            uuid, pages = remote.document(device)
            pages = pages["body"]["fields"]["#7021"]["value"]["fields"]["#7008"]
            (OUT / device).mkdir(parents=True)
            for name, values in presets.items():
                state, _ = strip.build_unit(base, unit, values)
                f = strip.fields(state)
                f["preset_name#4830"]["value"] = name
                f["creator#158"]["value"] = meta["creator#158"]["value"]
                f["#6789"] = copy.deepcopy(pages)
                doc = copy.deepcopy(init)
                doc["body"]["fields"]["#5153"]["value"]["fields"] = f
                info = doc["metadata"]["fields"]
                info["device_id"]["value"] = uuid
                info["device_name"]["value"] = device
                info["device_type"]["value"] = "audio_to_audio"
                info["device_category"]["value"] = f["device_category#156"]["value"]
                info["referenced_device_ids"]["value"] = [uuid]
                for k in ("referenced_modulator_ids", "referenced_module_ids", "referenced_packaged_file_ids"):
                    info[k]["value"] = []
                src, path = Path(tmp) / "doc.json", OUT / device / f"{name}.bwpreset"
                src.write_text(json.dumps(doc))
                r = subprocess.run([str(strip.PARSER), "from-json", str(src), str(path)], capture_output=True, text=True)
                if r.returncode or strip.decode(path)["body"] != doc["body"]:
                    sys.exit(f"UNIT_PRESETS_FAILED: {device} {name}: {r.stderr.strip()}")
                made.append(path)
    remote.read_with_bitwig(made)
    print(f"UNIT_PRESETS_OK {len(made)}")


if __name__ == "__main__":
    main()
