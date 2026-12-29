"""EB Strip Spike: a container with six nested device chains in series."""
from __future__ import annotations

import hashlib
import importlib.util
from pathlib import Path

from devices.common.document_graph import iter_owned_objects
from devices.common.panel_helpers import connection, grid_layout, obj, value as v
from devices.common import retro

# Reuse the verified helpers from the EB Gain builder.
_spec = importlib.util.spec_from_file_location("eb_gain_doc", Path(__file__).resolve().parents[1] / "eb-gain" / "demo_document.py")
_gain = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(_gain)
owned, settings, proxy, parameter, indexed_parameter, nitro_port, metadata = (
    _gain.owned, _gain.settings, _gain.proxy, _gain.parameter, _gain.indexed_parameter, _gain.nitro_port, _gain.metadata)
value_port = _gain.value_port
boolean_parameter = _gain.boolean_parameter
KINDS = ("Bypass", "Gain", "EQ", "Compressor", "Saturation", "Limiter", "Gate", "De-esser", "Transient", "Clipper", "Visualizer")

SLOTS = 6
SLOT_W, SLOT_H, GAP = 19, 8, 1
CHAR_X, CHAR_W = 0, 14      # the strip column on the left: Character, A/B, View
IN_X, IN_W = CHAR_X + CHAR_W + 1, 8   # the input meter
X0 = IN_X + IN_W + 1        # slots start after the input meter
RIGHT_X = X0 + SLOTS * SLOT_W + (SLOTS - 1) * GAP + 1
RIGHT_W = 21
PANEL_WIDTH = RIGHT_X + RIGHT_W + 1
KNOB_Y = 16
METER_Y = 1
METER_H = 40
PANEL_HEIGHT = 53
CHOOSER_Y = 1               # the slots' unit dropdowns
OUT_KNOB = (RIGHT_X + 1, 44)
LEARN = (RIGHT_X + 10, 46, 8, 5)   # the Learn trigger and its L drawing
LAMPS = {"CHARACTER_INPUT": ((1, 23, 13, 6), (4.5, 26.5), "INPUT"),
         "AB": ((1, 30, 13, 6), (4.5, 33.5), "A/B"),
         "OVERSAMPLING": ((1, 37, 13, 6), (4.5, 40.5), "2X")}


def slot_x(i):
    return X0 + i * (SLOT_W + GAP)


def retro_conf():
    """The faceplate (common/retro.py): glass over the meters and the slots' displays, a thin glass strip under each
    slot knob where its unit's name for it shows (flow.sksl labels(), drawn behind the knob), recesses for the dropdowns
    and the buttons, lamps for the strip column's switches."""
    knobs = {f"SLOT{i + 1}_K{k + 1}": {"x": slot_x(i) + 5, "y": KNOB_Y + 12 * k, "size": 3, "scale": False}
             for i in range(SLOTS) for k in range(3)}
    knobs["CHARACTER_AMOUNT"] = {"x": 3, "y": 13, "size": 3, "caption": "AMOUNT", "caption_y": 21.1, "caption_h": 2.1}
    knobs["OUTPUT_GAIN"] = {"x": OUT_KNOB[0], "y": OUT_KNOB[1], "size": 3, "scale": False}
    choosers = {"CHARACTER": {"rect": (1, 6, 13, 5), "caption": "CHAR"}}
    for i in range(SLOTS):
        sx = slot_x(i)
        choosers[f"SLOT{i + 1}_TYPE"] = {"rect": (sx, CHOOSER_Y, SLOT_W, 5)}
        if i > 0:
            choosers[f"MOVE_{i}_L"] = {"rect": (sx, KNOB_Y + 3, 4, 4)}
        if i < SLOTS - 1:
            choosers[f"MOVE_{i + 1}_R"] = {"rect": (sx + SLOT_W - 4, KNOB_Y + 3, 4, 4)}
    choosers["LEARN"] = {"rect": LEARN}
    glass = [(IN_X + .2, METER_Y + .3, IN_W - .4, METER_H - .6), (RIGHT_X + .3, METER_Y + .3, RIGHT_W - .6, METER_H - .6)]
    glass += [(slot_x(i) + .3, 7.0, SLOT_W - .6, 6.6) for i in range(SLOTS)]
    glass += [(slot_x(i) + 1, KNOB_Y + 12 * k + 7.6, SLOT_W - 2, 4.15) for i in range(SLOTS) for k in range(3)]
    ox = OUT_KNOB[0] + 4.5
    return {
        "width": PANEL_WIDTH, "knobs": knobs, "choosers": choosers, "glass": glass,
        "lamps": {ident: {"rect": r, "at": at, "caption": c, "caption_at": (at[0] + 2.6, at[1] - 1.05)}
                  for ident, (r, at, c) in LAMPS.items()},
        "grooves": [(slot_x(i) - .5, 1.5, slot_x(i) - .5, 51.5) for i in range(1, SLOTS)],
        "text": [(ox, 41.7, 1.8, "OUT"), (LEARN[0] + LEARN[2] / 2, 41.7, 1.8, "MATCH"), (7.5, 46.2, 1.7, "BLACKSTRIP")],
        "screws": [(1.9, 1.9), (1.9, PANEL_HEIGHT - 1.9), (PANEL_WIDTH - 1.9, PANEL_HEIGHT - 1.9)],
    }


def retro_ranges():
    decimals = [("", f"SLOT{i}_K{k}", 0.0, 100.0, 50.0) for i in range(1, SLOTS + 1) for k in (1, 2, 3)]
    return decimals + [("", "CHARACTER_AMOUNT", 0.0, 100.0, 50.0), ("", "OUTPUT_GAIN", -24.0, 24.0, 0.0)]



def chooser(tip, ref, x, y, w):
    return obj(1714, "popup_chooser_panel_item", {
        "layout_settings#6226": v("Object", grid_layout(x, y, w, 5)),
        "is_visible#6309": v("Bool", True), "is_enabled#6310": v("Bool", True),
        "tooltip_text#6867": v("String", tip), "data_model#6220": ref,
        "attribute_id#11012": v("Int16", 457), "label_style#6262": v("Byte", 0),
        "style#6266": v("Byte", 0), "color#7528": v("Int16", 6)})


def drawing_item(ref, x, y, w, h):
    return obj(5517, "", {
        "layout_settings#6226": v("Object", grid_layout(x, y, w, h)),
        "is_visible#6309": v("Bool", True), "is_enabled#6310": v("Bool", True),
        "tooltip_text#6867": v("String", ""), "help_id#10543": v("String", ""),
        "help_location#10546": v("Byte", 0), "data_model#6220": ref})


def knob_item(ref, x, y, w, h, size, title, tip):
    return obj(1687, "knob_panel_item", {
        "layout_settings#6226": v("Object", grid_layout(x, y, w, h)),
        "is_visible#6309": v("Bool", True), "is_enabled#6310": v("Bool", True),
        "tooltip_text#6867": v("String", tip),
        "data_model#6220": ref, "title#6241": v("String", title),
        "knob_size#6223": v("Byte", size), "show_value_popup#10569": v("Bool", True),
        "attribute_id#11012": v("Int16", 712), "knob_style#7055": v("Byte", 3),
        "label_color#7056": v("Int16", 6), "pie_color#7057": v("Byte", 1),
    })


def icon_toggle(ref, x, y, w, h, icon, title, tip):
    """A borderless on/off icon (grey off, orange on), from Bitwig's device icon folder."""
    return obj(1702, "toggle_button_panel_item", {
        "layout_settings#6226": v("Object", grid_layout(x, y, w, h)),
        "is_visible#6309": v("Bool", True), "is_enabled#6310": v("Bool", True),
        "tooltip_text#6867": v("String", tip), "data_model#6220": ref, "title#6241": v("String", title),
        "icon_name#6239": v("String", icon), "style#6240": v("Byte", 2),
        "label_style#6267": v("Byte", 1), "color#7527": v("Int16", 1)})


def main_panel(drawing_refs, out_ref, type_refs, in_meter_ref, out_meter_ref, knob_refs, backdrop_ref, ref=None,
               learn_ref=None, character_ref=None, amount_ref=None, char_input_ref=None, move_refs=(), ab_ref=None, target_ref=None, reset_ref=None, os_ref=None):
    items = [drawing_item(backdrop_ref, 0, 0, PANEL_WIDTH, PANEL_HEIGHT)]
    items.append(drawing_item(in_meter_ref, IN_X, METER_Y, IN_W, METER_H))
    if os_ref is not None:
        # Strip-wide 2x (where VIEW was; the expanded view now opens from the header's window icon)
        items.append(obj(1702, "toggle_button_panel_item", {
            "layout_settings#6226": v("Object", grid_layout(*LAMPS["OVERSAMPLING"][0])),
            "is_visible#6309": v("Bool", True), "is_enabled#6310": v("Bool", True),
            "tooltip_text#6867": v("String", "2x oversampling for the whole strip: Character, and the Saturation and Clipper units in the slots (far less aliasing when driven)"),
            "data_model#6220": os_ref, "title#6241": v("String", "2x"), "icon_name#6239": v("String", "sample-rate.svg"),
            "style#6240": v("Byte", 2), "label_style#6267": v("Byte", 2), "color#7527": v("Int16", 1)}))
    for i, tref in enumerate(type_refs):
        items.append(chooser(f"Slot {i + 1} unit", tref, slot_x(i), CHOOSER_Y, SLOT_W))
    for i, dref in enumerate(drawing_refs):
        sx = X0 + i * (SLOT_W + GAP)
        items.append(drawing_item(dref, sx, 6, SLOT_W, 8))
        items.append(drawing_item(dref, sx, KNOB_Y, SLOT_W, 36))   # the same drawing, tall: the knob names
        for k in range(3):
            items.append(knob_item(knob_refs[i][k], sx + 5, KNOB_Y + 12 * k, 9, 9, 1, "", f"Slot {i + 1} knob {k + 1}"))
        # arrows beside the top knob: swap this slot with its neighbour (the mod moves the units and their settings)
        if move_refs and i > 0:
            items.append(icon_toggle(move_refs[i - 1], sx, KNOB_Y + 3, 4, 4, "arrow_left.svg", "Move", f"Swap slot {i + 1} with slot {i}"))
        if move_refs and i < SLOTS - 1:
            items.append(icon_toggle(move_refs[i], sx + SLOT_W - 4, KNOB_Y + 3, 4, 4, "arrow_right.svg", "Move", f"Swap slot {i + 1} with slot {i + 2}"))
    items.append(drawing_item(out_meter_ref, RIGHT_X, METER_Y, RIGHT_W, METER_H))
    items.append(knob_item(out_ref, *OUT_KNOB, 9, 9, 1, "Out", "Output gain in dB"))
    if reset_ref is not None:
        # over the meter drawing, beside INT: click to start the integrated loudness again
        items.append(icon_toggle(reset_ref, RIGHT_X + 17, METER_Y + 9, 4, 4, "trigger_reset.svg", "Reset",
                                 "Reset the integrated loudness (INT) and start measuring again"))
    if target_ref is not None:
        items.append(chooser("Loudness target in LUFS: INT turns green within 1 LU of it, orange above", target_ref, RIGHT_X + 7, METER_Y + 30, RIGHT_W - 8))
    if learn_ref is not None:
        # L, Bitwig's own Learn button (Compressor+, Chain). The DSP can't switch a toggle off, so it is a trigger; the
        # meter's drawing covers it and paints the L, lit while learning (clicks pass through: polarity's Step Sequencer).
        items.append(obj(1880, "trigger_panel_item", {
            "layout_settings#6226": v("Object", grid_layout(*LEARN)),
            "is_visible#6309": v("Bool", True), "is_enabled#6310": v("Bool", True),
            "tooltip_text#6867": v("String", "Learn Output Gain: measures about 5 seconds of sound, then sets Out so the output is as loud as the input. Click again to cancel"),
            "data_model#6220": learn_ref, "title#6241": v("String", ""), "style#6694": v("Int32", 0)}))
        items.append(drawing_item(out_meter_ref, *LEARN))
    if character_ref is not None:
        items.append(chooser("Strip character: Clean, Analog (light console), Tube (even harmonics), Tape (soft highs, low bump). "
                             "Always after the slots; with Input on, also before them", character_ref, 1, 6, 13))
    if amount_ref is not None:
        items.append(knob_item(amount_ref, 3, 13, 9, 9, 1, "Amount", "Character amount: 50 % is the standard voicing, 0 % clean, 100 % twice the drive"))
    if char_input_ref is not None:
        items.append(obj(1702, "toggle_button_panel_item", {
            "layout_settings#6226": v("Object", grid_layout(*LAMPS["CHARACTER_INPUT"][0])),
            "is_visible#6309": v("Bool", True), "is_enabled#6310": v("Bool", True),
            "tooltip_text#6867": v("String", "Also add the character on the way in, before the slots (like a console's input and output stages)"),
            "data_model#6220": char_input_ref, "title#6241": v("String", "Input"), "icon_name#6239": v("String", "opamp.svg"),
            "style#6240": v("Byte", 2), "label_style#6267": v("Byte", 1), "color#7527": v("Int16", 1)}))
    if ab_ref is not None:
        items.append(icon_toggle(ab_ref, *LAMPS["AB"][0], "crossfade_ab.svg", "A/B",
                                 "A/B snapshots of the whole strip: grey is A, orange is B. Flipping saves the side you leave "
                                 "(units, settings, Out, Character) and loads the other; B starts as a copy of A"))
    pictures, rules = retro.overlay(retro_conf(), retro_ranges())
    items += pictures
    exprs = [obj(1728, "panel_expression", {"expression#6274": v("String", e), "panel_item#6275": ref(t),
              "attribute_id#6316": v("Int16", 6309)}) for e, t in rules]
    grid = obj(1681, "grid_panel_item", {
        "layout_settings#6226": v("NullObject"), "items#6221": v("ObjectList", owned(*items)),
        "border_style#6228": v("Byte", 0), "title#6242": v("String", ""),
        "show_title#6243": v("Bool", False), "title_color#6522": v("Byte", 6),
        "brightness#6245": v("Byte", 0),
    })
    return obj(1680, "panel", {
        "name#6211": v("String", "Main"), "root_item#6212": v("Object", grid),
        "width#6232": v("Int16", PANEL_WIDTH), "height#6233": v("Byte", PANEL_HEIGHT),
        "expressions#6277": v("ObjectList", owned(*exprs)),
    })


def slot(index, connections):
    return obj(587, "nested_device_chain_slot", {
        "settings#6194": settings(connections),
        "preset_identifier#836": v("String", f"SLOT{index}_CHAIN"),
        "name#835": v("String", f"Slot {index}"),
        "tooltip_text#2315": v("String", f"Device chain {index}"),
        "chain_color#10863": v("Byte", 0), "subtrack_sends_count#1374": v("Byte", 0),
        "sends_access_mode#12052": v("Byte", 0),
        "suggest_audio_input_devices#2435": v("Bool", True), "suggest_audio_output_devices#5769": v("Bool", True),
        "must_have_device_chain#2270": v("Bool", True),
        "suggest_note_input_devices#2434": v("Bool", False), "suggest_note_output_devices#5768": v("Bool", False),
        "show_mixer_as_subtrack#1373": v("Bool", False), "#2076": v("Bool", False),
        "has_volume_and_pan#2079": v("Bool", False), "#2077": v("Bool", False),
        "has_solo#2220": v("Bool", False), "has_note_led#9926": v("Bool", False),
        "should_devices_in_slot_determine_device_type#5361": v("Bool", False),
        "handle_pdc_separately#13583": v("Bool", True),   # needed for slots in series: see stage()
    })


def placeholder(connections):
    return obj(1437, "processing_delay_placeholder_component", {
        "settings#6194": settings(connections),
        "delay_in_samples#5331": v("Int32", 0), "placeholder_delay_unit#5333": v("Byte", 0),
        "include_input_latency#6435": v("Bool", False), "include_output_latency#5334": v("Bool", False),
        "include_block_size#7158": v("Bool", False),
    })


def stage(binary, connections):
    return obj(1721, "nitro_atom", {
        "settings#6194": settings(connections),
        "channel_count#607": v("Byte", 0), "oversampling#608": v("Byte", 0),
        "fft_order#6567": v("Byte", 0), "code_storage#10421": v("ByteArray", [0, *binary]),
        "is_code_storage_binary_ast#14616": v("Bool", True),
        "use_code_path#11360": v("Bool", False), "code_path#11357": v("String", ""),
        "nitro_inputs#15756": v("ObjectList", owned(
            nitro_port("in", 0, 2, output=False), nitro_port("gain_db", 1, 1, output=False))),
        "nitro_outputs#15757": v("ObjectList", owned(nitro_port("out", 0, 2, output=True))),
    })


def nitro(binary, connections, inputs, outputs):
    return obj(1721, "nitro_atom", {
        "settings#6194": settings(connections),
        "channel_count#607": v("Byte", 0), "oversampling#608": v("Byte", 0),
        "fft_order#6567": v("Byte", 0), "code_storage#10421": v("ByteArray", [0, *binary]),
        "is_code_storage_binary_ast#14616": v("Bool", True),
        "use_code_path#11360": v("Bool", False), "code_path#11357": v("String", ""),
        "nitro_inputs#15756": v("ObjectList", owned(*inputs)),
        "nitro_outputs#15757": v("ObjectList", owned(*outputs)),
    })


def event_port(name, index, event_type, *, output):
    """kind 2: a void event in (a trigger) or an f32 event out (one write to a settable parameter)."""
    port = nitro_port(name, index, 1, output=output)
    port["fields"].update({"kind#8561": v("Byte", 2), "event_type#8566": v("String", event_type),
                           "event_size#8565": v("Byte", 4 if event_type == "f32" else 0)})
    return port


def value_out(name, index):
    port = value_port(name, index, boolean=False)
    port["fields"]["is_input#8562"] = v("Bool", False)
    return port


def character_atom(binary, connections, switchable):
    inputs = [nitro_port("in", 0, 2, output=False), nitro_port("amount", 1, 1, output=False), value_port("character", 2, boolean=False)]
    if switchable:
        inputs.append(value_port("enabled", 3, boolean=True))
    inputs.append(value_port("oversampling", len(inputs), boolean=True))
    return obj(1721, "nitro_atom", {
        "settings#6194": settings(connections),
        "channel_count#607": v("Byte", 0), "oversampling#608": v("Byte", 0),
        "fft_order#6567": v("Byte", 0), "code_storage#10421": v("ByteArray", [0, *binary]),
        "is_code_storage_binary_ast#14616": v("Bool", True),
        "use_code_path#11360": v("Bool", False), "code_path#11357": v("String", ""),
        "nitro_inputs#15756": v("ObjectList", owned(*inputs)),
        "nitro_outputs#15757": v("ObjectList", owned(nitro_port("out", 0, 2, output=True))),
    })


def tap(binary, connections):
    inputs = [nitro_port("in", 0, 2, output=False), nitro_port("prev", 1, 2, output=False),
              nitro_port("k1", 2, 1, output=False), nitro_port("k2", 3, 1, output=False), nitro_port("k3", 4, 1, output=False),
              value_port("kind", 5, boolean=False)]
    outputs = [nitro_port("out", 0, 2, output=True), nitro_port("display", 1, 4, output=True), nitro_port("display2", 2, 4, output=True)]
    return obj(1721, "nitro_atom", {
        "settings#6194": settings(connections),
        "channel_count#607": v("Byte", 0), "oversampling#608": v("Byte", 0),
        "fft_order#6567": v("Byte", 0), "code_storage#10421": v("ByteArray", [0, *binary]),
        "is_code_storage_binary_ast#14616": v("Bool", True),
        "use_code_path#11360": v("Bool", False), "code_path#11357": v("String", ""),
        "nitro_inputs#15756": v("ObjectList", owned(*inputs)),
        "nitro_outputs#15757": v("ObjectList", owned(*outputs)),
    })


def latency_atom(binary, connections):
    """Totals the slots' unit latencies (latency.nitro) and sends it on its value output, for the dynamic marker."""
    inputs = [nitro_port("in", 0, 2, output=False)] + [value_port(f"s{i}", i, boolean=False) for i in range(1, SLOTS + 1)] + [
        value_port("character", 7, boolean=False), value_port("char_input", 8, boolean=True), value_port("oversampling", 9, boolean=True)]
    lat = obj(2428, "nitro_port_info", {
        "name#8557": v("String", "processing_latency"), "desc#8558": v("String", ""),
        "channel_count#8559": v("Byte", 0), "index#8560": v("Byte", 1),
        "kind#8561": v("Byte", 3), "is_input#8562": v("Bool", False),
        "is_double_precision#10071": v("Bool", False), "is_compressed_mask#8563": v("Int32", 16777215),
        "is_compressable#8564": v("Bool", False), "event_size#8565": v("Byte", 4),
        "event_type#8566": v("String", "i32"),
    })
    outputs = [nitro_port("out", 0, 2, output=True), lat]
    return obj(1721, "nitro_atom", {
        "settings#6194": settings(connections),
        "channel_count#607": v("Byte", 0), "oversampling#608": v("Byte", 0),
        "fft_order#6567": v("Byte", 0), "code_storage#10421": v("ByteArray", [0, *binary]),
        "is_code_storage_binary_ast#14616": v("Bool", True),
        "use_code_path#11360": v("Bool", False), "code_path#11357": v("String", ""),
        "nitro_inputs#15756": v("ObjectList", owned(*inputs)),
        "nitro_outputs#15757": v("ObjectList", owned(*outputs)),
    })


def dynamic_latency(connections):
    """A latency marker whose delay comes from its second input (polarity's Multiband FX-4 latency_marker(dynamic=True))."""
    return obj(1438, "", {
        "settings#6194": settings(connections),
        "delay_in_samples#5331": v("Int32", 0), "placeholder_delay_unit#5333": v("Byte", 0),
        "include_input_latency#6435": v("Bool", False), "include_output_latency#5334": v("Bool", False),
        "include_block_size#7158": v("Bool", False),
        "min_delay_in_samples#5335": v("Int32", 0), "max_delay_in_samples#5332": v("Int32", 8192),
        "delay_label#5336": v("String", "Slot Latency"), "preset_identifier#5337": v("String", "SLOT_LATENCY"),
    })


def modsrc(binary, connections):
    """The slot's knobs minus their anchors, -1 to 1, for its three modulation sources."""
    inputs = [nitro_port(f"k{i}", i - 1, 1, output=False) for i in (1, 2, 3)]
    inputs += [nitro_port(f"a{i}", i + 2, 1, output=False) for i in (1, 2, 3)]
    outputs = [nitro_port(f"m{i}", i - 1, 1, output=True) for i in (1, 2, 3)]
    return obj(1721, "nitro_atom", {
        "settings#6194": settings(connections),
        "channel_count#607": v("Byte", 0), "oversampling#608": v("Byte", 0),
        "fft_order#6567": v("Byte", 0), "code_storage#10421": v("ByteArray", [0, *binary]),
        "is_code_storage_binary_ast#14616": v("Bool", True),
        "use_code_path#11360": v("Bool", False), "code_path#11357": v("String", ""),
        "nitro_inputs#15756": v("ObjectList", owned(*inputs)),
        "nitro_outputs#15757": v("ObjectList", owned(*outputs)),
    })


def mod_source(name, ident, connections):
    """A modulation source (Bitwig's modulation_source_atom, class 766): the mod maps it onto a unit parameter."""
    return obj(766, "modulation_source_atom", {
        "settings#6194": settings(connections), "channel_count#607": v("Byte", 0), "oversampling#608": v("Byte", 0),
        "port_color#10378": v("Int16", 999), "name#3639": v("String", name), "preset_identifier#3640": v("String", ident),
        "modulation_mappings#3616": v("ObjectList", owned()),
    })


def meter_atom(binary, connections):
    inputs = [nitro_port("in", 0, 2, output=False), value_port("lufs_target", 1, boolean=False), value_port("lufs_reset", 2, boolean=True)]
    outputs = [nitro_port("out", 0, 2, output=True), nitro_port("display", 1, 4, output=True), nitro_port("display2", 2, 4, output=True)]
    return obj(1721, "nitro_atom", {
        "settings#6194": settings(connections),
        "channel_count#607": v("Byte", 0), "oversampling#608": v("Byte", 0),
        "fft_order#6567": v("Byte", 0), "code_storage#10421": v("ByteArray", [0, *binary]),
        "is_code_storage_binary_ast#14616": v("Bool", True),
        "use_code_path#11360": v("Bool", False), "code_path#11357": v("String", ""),
        "nitro_inputs#15756": v("ObjectList", owned(*inputs)),
        "nitro_outputs#15757": v("ObjectList", owned(*outputs)),
    })


def document(project, binary, tap_binary, meter_binary, shader, meter_shader, backdrop_shader, char_binaries=None, modsrc_binary=None, latency_binary=None, meter_in_binary=None, learn_binary=None, press_binary=None):
    char_in_binary, char_out_binary = char_binaries
    bindings = []

    def ref(target, *, list_entry=False):
        key = "ObjectRef" if list_entry else "value"
        wrapper = {"ObjectRef": 0} if list_entry else v("ObjectRef", 0)
        bindings.append((wrapper, key, target))
        return wrapper

    def wire(target, port=0):
        entry = connection(port=port)
        entry["Object"]["fields"]["source_component#248"] = ref(target)
        return entry

    input_proxy = proxy()
    note_proxy = proxy(note=True)
    input_owner = wire(input_proxy)
    audio_source = obj(2000, "audio_source_atom", {
        "settings#6194": settings([input_owner]), "channel_count#607": v("Byte", 0),
        "oversampling#608": v("Byte", 0), "port_color#10378": v("Int16", 999),
        "name#3639": v("String", "In"), "preset_identifier#3640": v("String", "IN"),
    })
    compensation = obj(1371, "delay_compensation_atom", {
        "settings#6194": settings([wire(input_proxy)]), "channel_count#607": v("Byte", 0),
        "oversampling#608": v("Byte", 0),
    })
    out_gain = parameter("Output Gain", "OUTPUT_GAIN", -24.0, 24.0, 0.0, 1)
    # A settable parameter: learn.nitro writes the learned gain into it (polarity's Normalizer and Step Sequencer)
    out_gain.update(class_id=2037, class_name="settable_decimal_value_atom")
    learn_button = obj(239, "trigger_value_atom", {
        "settings#6194": settings([]), "channel_count#607": v("Byte", 0), "oversampling#608": v("Byte", 0),
        "preset_identifier#701": v("String", "LEARN"),
        "name#374": v("String", "Learn Output Gain"), "short_name#821": v("String", "Learn")})
    character = indexed_parameter("Character", "CHARACTER", ("Clean", "Analog", "Tube", "Tape"), 0)
    char_amount = parameter("Character Amount", "CHARACTER_AMOUNT", 0.0, 100.0, 50.0, 0)
    char_input = boolean_parameter("Character Input", "CHARACTER_INPUT", False)
    ab = boolean_parameter("A/B", "AB", False)
    lufs_target = indexed_parameter("Loudness Target", "LUFS_TARGET", ("-6", "-8", "-10", "-14", "-16"), 3)   # meter.sksl turns the index into LUFS
    lufs_reset = boolean_parameter("Reset Integrated Loudness", "LUFS_RESET", False)
    oversampling = boolean_parameter("2x Oversampling", "OVERSAMPLING", False)
    moves = [boolean_parameter(f"Swap Slots {n}-{n + 1}", f"MOVE_{n}", False) for n in range(1, SLOTS)]
    knobs = [[parameter(f"Slot {i} Knob {k}", f"SLOT{i}_K{k}", 0.0, 100.0, 50.0, 0) for k in (1, 2, 3)] for i in range(1, SLOTS + 1)]
    # Each knob's anchor: the knob value its unit already has (kept equal by the mod). Not automatable or modulatable.
    anchors = [[parameter(f"Slot {i} Knob {k} Anchor", f"SLOT{i}_A{k}", 0.0, 100.0, 50.0, 0) for k in (1, 2, 3)] for i in range(1, SLOTS + 1)]
    for row in anchors:
        for a in row:
            a["fields"]["allow_automation#7489"] = v("Bool", False)
            a["fields"]["allow_modulation#7490"] = v("Bool", False)
    # the default chain a new strip loads (the mod inserts the units)
    default_chain = ("Gain", "EQ", "Compressor", "Saturation", "Limiter", "Bypass")
    types = [indexed_parameter(f"Slot {i}", f"SLOT{i}_TYPE", KINDS, KINDS.index(default_chain[i - 1])) for i in range(1, SLOTS + 1)]
    def drawing_atom(meter, ident, code, extra=()):
        extra = list(extra)
        return obj(5512, "", {
            "settings#6194": settings([wire(meter, 1), wire(meter, 2)] + extra + [connection() for _ in range(7 - len(extra))]),
            "channel_count#607": v("Byte", 0), "name#374": v("String", ""),
            "prevent_parent_from_sleeping#11002": v("Bool", False),
            "preset_identifier#701": v("String", ident), "#16316": v("WideString", code)})

    backdrop = obj(5512, "", {
        "settings#6194": settings([connection() for _ in range(9)]),
        "channel_count#607": v("Byte", 0), "name#374": v("String", ""),
        "prevent_parent_from_sleeping#11002": v("Bool", False),
        "preset_identifier#701": v("String", "BACKDROP"), "#16316": v("WideString", backdrop_shader)})
    meter_in = meter_atom(meter_in_binary, [wire(compensation), wire(lufs_target), wire(lufs_reset)])
    in_drawing = drawing_atom(meter_in, "IN_METER", meter_shader)
    char_in = character_atom(char_in_binary, [wire(meter_in), wire(char_amount), wire(character), wire(char_input), wire(oversampling)], True)

    # A branch that skips a slot and joins its output again goes through its own delay compensation atom, so Bitwig can
    # pad it when the slot holds a latent device (EB Limiter 1.0: 320 samples). Polarity's Multiband FX-4 wiring, as
    # EB WaveFilter (docs/solved-problems.md); without these a latent unit gave a PDC error in a new strip.
    def dry_branch(source):
        return obj(1371, "delay_compensation_atom", {
            "settings#6194": settings([wire(source)]), "channel_count#607": v("Byte", 0), "oversampling#608": v("Byte", 0)})
    previous = char_in
    msources = []
    placeholders, slots, taps, drawings, drys = [], [], [], [], []
    for index in range(1, SLOTS + 1):
        ph = placeholder([wire(previous), connection()])
        # The slots are in series, so a slot after a latent unit gets its audio late but its notes on time. With
        # handle_pdc_separately off, Bitwig's delay compensation ran away ("A maximum of 2 seconds ... can be
        # compensated", EB Limiter 1.0 in slot 5); with the note input unplugged instead, the audio stopped after a
        # moment. handle_pdc_separately on (in slot()) stops that, but then Bitwig ignores the slots' latency: the strip
        # reports it itself (latency_atom and dynamic_latency at the output, latency.nitro; live 2026-12-17).
        sl = slot(index, [wire(ph), wire(note_proxy)])
        dry = dry_branch(previous)
        tp = tap(tap_binary, [wire(sl), wire(dry), *(wire(k) for k in knobs[index - 1]), wire(types[index - 1])])
        ms = modsrc(modsrc_binary, [wire(k) for k in knobs[index - 1]] + [wire(a) for a in anchors[index - 1]])
        msources.append(ms)
        msources += [mod_source(f"Slot {index} Knob {k}", f"SLOT{index}_M{k}", [wire(ms, k - 1)]) for k in (1, 2, 3)]
        # Keeps the strip awake (Bitwig's own default for a display): the knobs' values reach this drawing through the
        # tap, so in a sleeping strip (nothing playing) they stood still while a knob turned.
        drawing = obj(5512, "", {
            "settings#6194": settings([wire(tp, 1), wire(tp, 2)] + [connection() for _ in range(7)]),
            "channel_count#607": v("Byte", 0), "name#374": v("String", ""),
            "prevent_parent_from_sleeping#11002": v("Bool", True),
            "preset_identifier#701": v("String", f"SLOT{index}_DRAWING"), "#16316": v("WideString", shader)})
        placeholders.append(ph)
        drys.append(dry)
        slots.append(sl)
        taps.append(tp)
        drawings.append(drawing)
        previous = tp
    char_out = character_atom(char_out_binary, [wire(previous), wire(char_amount), wire(character), wire(oversampling)], False)
    learn_dry = dry_branch(meter_in)
    press = nitro(press_binary, [wire(learn_button)], [event_port("press", 0, "void", output=False)], [value_out("presses", 0)])
    learn = nitro(learn_binary, [wire(char_out), wire(learn_dry), wire(press), wire(ab)],
                  [nitro_port("in", 0, 2, output=False), nitro_port("ref", 1, 2, output=False),
                   value_port("presses", 2, boolean=False), value_port("ab", 3, boolean=True)],
                  [nitro_port("display", 0, 4, output=True), event_port("learned", 1, "f32", output=True)])
    out_gain["fields"]["settings#6194"] = settings([wire(learn, 1)])
    stage_out = stage(binary, [wire(char_out), wire(out_gain)])

    output_proxy = proxy(output=True)
    meter_out = meter_atom(meter_binary, [wire(stage_out), wire(lufs_target), wire(lufs_reset)])
    out_drawing = drawing_atom(meter_out, "OUT_METER", meter_shader, [wire(learn, 0)])   # audioHigh: learning, its gain, progress
    # The units' latency, totalled by the strip and reported once at its output (see latency.nitro)
    latency_sum = latency_atom(latency_binary, [wire(meter_out, 0)] + [wire(t) for t in types] + [wire(character), wire(char_input), wire(oversampling)])
    latency_marker = dynamic_latency([wire(latency_sum, 0), wire(latency_sum, 1)])
    output_proxy["fields"]["settings#6194"] = settings([wire(latency_marker, 0)])
    panel = main_panel([ref(d) for d in drawings], ref(out_gain), [ref(t) for t in types],
                       ref(in_drawing), ref(out_drawing), [[ref(k) for k in row] for row in knobs], ref(backdrop), ref,
                       ref(learn_button), ref(character), ref(char_amount), ref(char_input), [ref(m) for m in moves], ref(ab), ref(lufs_target), ref(lufs_reset), ref(oversampling))
    window = obj(1680, "panel", {
        "name#6211": v("String", "Expanded"),
        "root_item#6212": v("Object", obj(1681, "grid_panel_item", {
            # Placeholder: Bitwig's window for it is closed at once by the mod, which opens the expanded view instead.
            "layout_settings#6226": v("NullObject"), "items#6221": v("ObjectList", owned()),
            "border_style#6228": v("Byte", 0), "title#6242": v("String", ""),
            "show_title#6243": v("Bool", False), "title_color#6522": v("Byte", 6), "brightness#6245": v("Byte", 1)})),
        "width#6232": v("Int16", 4), "height#6233": v("Byte", 4),
        "expressions#6277": v("ObjectList", owned()),
    })
    identity = project["identity"]
    # Hidden text: EB Strip Console keeps A/B and the slots' memory in it (docs/contracts.md). Bitwig's HW Instrument saves its
    # Notes in the same component, so it goes with projects, presets and copies, with or without the mod.
    memory = obj(1754, "string_panel_value", {"settings#6194": settings([]), "preset_identifier#6387": v("String", "MOD_MEMORY"),
                                              "value#6391": v("String", "")})
    children = [backdrop, audio_source, compensation, learn_button, character, char_amount, char_input, *types, *[k for row in knobs for k in row], *[a for row in anchors for a in row], *moves, ab, lufs_target, lufs_reset, oversampling, meter_in, in_drawing, char_in]
    for ph, sl, dy, tp, dr in zip(placeholders, slots, drys, taps, drawings):
        children += [ph, sl, dy, tp, dr]
    children += msources
    children += [char_out, learn_dry, press, learn, out_gain, stage_out, meter_out, out_drawing, latency_sum, latency_marker, memory]
    # Field order matters: the loader resolves references as it reads, so the
    # proxies must be owned (and read) before any component that points at them.
    body = obj(151, "device_contents", {
        "proxy_in_ports#177": v("ObjectList", owned(input_proxy, note_proxy)),
        "child_components#173": v("ObjectList", owned(*children)),
        "panels#6213": v("ObjectList", owned(panel, window)),
        # The window button in the device header (as on Polysynth) appears when the device has a maximized panel
        # (Bitwig's GJP.af(), field 7549); the mod opens the expanded view when it is clicked.
        "maximized_panel#7549": ref(window),
        "is_allowed_to_show_maximized_panel#10663": v("Bool", True),
        "proxy_out_ports#178": v("ObjectList", owned(output_proxy)),
        "device_UUID#385": v("Uuid", identity["uuid"]), "device_name#386": v("String", project["name"]),
        "description#2057": v("String", project["presentation"]["description"]),
        "creator#387": v("String", identity["creator"]), "category#390": v("String", identity["category"]),
        "suggest_for_note_input#4846": v("Bool", False), "suggest_for_audio_input#4847": v("Bool", True),
        "settings#6194": v("NullObject"), "fft_order#6566": v("Byte", 0),
        "analysis_fft_order#11047": v("Byte", 11), "analysis_fft_fall_speed#11110": v("Byte", 1),
        "device_revision#13647": v("Byte", 3), "sleep_level_threshold#1977": v("Double", -96.0),
        "sleep_level_timeout#1978": v("Double", 0.05), "prevent_sleep#14608": v("Bool", False),
        "comment#388": v("String", ""), "keywords#389": v("String", "elodea blackstar EB strip channel container"),
        "device_type#391": v("Byte", 0), "has_been_modified#392": v("Bool", True),
        "color_tint#13354": v("Color", [0.0, 0.0, 0.0, 0.0]),
    })
    object_ids = {id(item): index for index, item in enumerate(iter_owned_objects(body), 1)}
    for wrapper, key, target in bindings:
        wrapper[key] = object_ids[id(target)]
    revision = hashlib.sha1(f"{identity['uuid']}/v73".encode("utf-8")).hexdigest()
    meta = metadata({**project, "presentation": project["presentation"]}, revision)
    from devices.common import help_ids
    return help_ids.apply({
        "header": {"format_version": 3, "serialization_format": 2, "document_version": 207,
                   "object_offset": 0, "resources_offset": 0, "flags": 0},
        "metadata": meta, "body": body, "meta_nonce": "0" * 32, "body_nonce": "0" * 32,
    }, "strip")
