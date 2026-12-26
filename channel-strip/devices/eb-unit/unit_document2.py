"""EB unit device v2: size-2 knob grid, native stereo peak meters, one or two shader display vectors.

Spec keys: decimals, choices, keywords, cols (knob columns), meters ("in"/"out" bools), vectors (1 or 2),
display_w (grid width of the display), display_h.
"""
from __future__ import annotations

import hashlib
import importlib.util
from pathlib import Path

from devices.common.document_graph import iter_owned_objects
from devices.common.panel_helpers import connection, grid_layout, obj, value as v
from devices.common.metal_knob import knob_overlay
from devices.common import spectrum_feed

_spec = importlib.util.spec_from_file_location("eb_gain_doc", Path(__file__).resolve().parents[1] / "eb-gain" / "demo_document.py")
_g = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(_g)
owned, settings, proxy, parameter, indexed_parameter, nitro_port, value_port, metadata = (
    _g.owned, _g.settings, _g.proxy, _g.parameter, _g.indexed_parameter, _g.nitro_port, _g.value_port, _g.metadata)
boolean_parameter = _g.boolean_parameter

PANEL_HEIGHT = 53
KNOB_W, KNOB_H, PITCH_X, PITCH_Y = 19, 14, 20, 16
METER_W = 6
CAP_CY, CAP_R = 3.66, 2.17      # the native knob's cap inside its rectangle (measured on a screenshot), grid units
TOP = 1          # frames sit half a unit from the panel edge, as on Bitwig's own devices
CTRL_TOP = TOP + 1   # first knob row / section titles inside the control frame
# Bitwig display colours (RCp): 1 orange, 4 blue, 6 white, 10 mint. Chooser styles (Gpo): 0 button, 1 display, 4 flat, 7 plain; each spec keeps its own chooser_style.
TITLE_COLOR = 1
CHOOSER_COLOR = 1


def geometry(spec):
    dw = spec.get("display_w", 34)
    x = 1
    g = {"dw": dw}
    if spec.get("layout") == "bar":
        g["disp_x"] = 2
        g["bottom_y"] = TOP + spec["display_h"] + 1
        g["side_x"] = 2 + dw + 2
        g["width"] = (g["side_x"] + spec.get("side_cols", 0) * PITCH_X + 2) if spec.get("side_cols") else dw + 4
        return g
    if "knob_pos" in spec:
        g["pos"] = True
    if spec["meters"].get("in"):
        g["in_x"] = x
        x += METER_W + 1
    g["disp_x"] = x
    x += dw + 1
    if spec["meters"].get("out"):
        g["out_x"] = x
        x += METER_W + 1
    g["knob_x"] = x + 1
    ncols = (max([c for c, r in spec["knob_pos"]] + [c for c, y in spec.get("chooser_col", [])] + [int(t[5][0]) for t in spec.get("toggles", []) if t[5]] + [c[0] for c in spec.get("cells", [])]) + 1) if "knob_pos" in spec else spec["cols"]
    g["width"] = g["knob_x"] + ncols * spec.get("pitch_x", PITCH_X) + spec.get("extra_w", 0)
    return g


def integer_parameter(name, identifier, items, default, pixel_step=0.08):
    """A choice as an integer parameter 0 .. n-1: Bitwig gives its knob a detent per step (as Polarity's Halftime Bars).
    Its pop-up could only show the number, so the stepped knob has none; the faceplate prints the names.
    Never give it the identifier a released dropdown had: Bitwig saves the two as different types and crashes on opening a
    project that holds the other one. A spec whose choices were dropdowns sets "stepped_suffix", added to the saved name."""
    return obj(394, "integer_value_atom", {
        "settings#6194": settings(), "channel_count#607": v("Byte", 0), "oversampling#608": v("Byte", 0),
        "preset_identifier#701": v("String", identifier), "name#374": v("String", name), "short_name#821": v("String", name),
        "should_inherit_name#10561": v("Bool", False), "modulations_to_ignore#3826": v("String", ""),
        "value_type#702": v("Object", obj(143, "integer_value_type", {
            "min#345": v("Int32", 0), "max#346": v("Int32", len(items) - 1), "default_value#6956": v("Int32", default),
            "pixel_step_size#4724": v("Double", pixel_step), "is_periodic#16666": v("Bool", False)})),
        "allow_automation#7489": v("Bool", True), "allow_modulation#7490": v("Bool", True), "value#828": v("Int32", default)})


def retro_panel(spec, knob_refs, choice_refs, drawing_atom, backdrop_ref, toggle_refs, ref, history=None, display_item=None, extra_expressions=(), glow_atom=None):
    """The hardware look (common/retro.py): the native controls, then one faceplate picture over them with holes."""
    from devices.common import retro
    conf = spec["retro"]

    def common(x, y, w, h):
        return {"layout_settings#6226": v("Object", grid_layout(x, y, w, h)),
                "is_visible#6309": v("Bool", True), "is_enabled#6310": v("Bool", True)}

    def drawing(target, x, y, w, h):
        return obj(5517, "", {**common(x, y, w, h), "tooltip_text#6867": v("String", ""), "help_id#10543": v("String", ""),
                              "help_location#10546": v("Byte", 0), "data_model#6220": target})
    items = [drawing(backdrop_ref, 0, 0, conf["width"], PANEL_HEIGHT)]
    if display_item is not None:       # Bitwig's own display (spectrum, EQ) under the shader, which leaves it clear
        wx, wy = conf["window"][:2]
        nx, ny, nw, nh = spec["native_rect"]
        display_item["fields"]["layout_settings#6226"] = v("Object", grid_layout(wx + nx, wy + ny, nw, nh))
        items.append(display_item)
        if glow_atom is not None:      # EB Visualizer's spectrum colours over it (common/glow.py)
            items.append(drawing(ref(glow_atom), wx + nx, wy + ny, nw, nh))
    items.append(drawing(ref(drawing_atom), *conf["window"]))
    items += [drawing(ref(drawing_atom), *r) for r in conf.get("extra_windows", ())]
    if history is not None:
        items.append(history)
    for c, target in zip(spec["choices"], choice_refs):
        if c[1] in conf["knobs"]:          # a stepped knob (common/retro.py "detents")
            k = conf["knobs"][c[1]]
            g = retro.KNOBS[k["size"]]
            items.append(obj(1687, "knob_panel_item", {
                **common(k["x"], k["y"], g["w"], g["h"]), "tooltip_text#6867": v("String", c[4]), "data_model#6220": target,
                "title#6241": v("String", c[0]), "knob_size#6223": v("Byte", k["size"]), "show_value_popup#10569": v("Bool", False),
                "attribute_id#11012": v("Int16", 712), "knob_style#7055": v("Byte", g["style"]),
                "label_color#7056": v("Int16", 6), "pie_color#7057": v("Byte", 1)}))
            continue
        items.append(obj(1714, "popup_chooser_panel_item", {
            **common(*conf["choosers"][c[1]]["rect"]), "tooltip_text#6867": v("String", c[4]), "data_model#6220": target,
            "attribute_id#11012": v("Int16", 457), "label_style#6262": v("Byte", 0), "style#6266": v("Byte", 0),
            "color#7528": v("Int16", 6)}))
    for d, target in zip(spec["decimals"], knob_refs):
        k = conf["knobs"][d[1]]
        g = retro.KNOBS[k["size"]]
        items.append(obj(1687, "knob_panel_item", {
            **common(k["x"], k["y"], g["w"], g["h"]), "tooltip_text#6867": v("String", d[6]), "data_model#6220": target,
            "title#6241": v("String", d[0]), "knob_size#6223": v("Byte", k["size"]), "show_value_popup#10569": v("Bool", True),
            "attribute_id#11012": v("Int16", 712), "knob_style#7055": v("Byte", g["style"]),
            "label_color#7056": v("Int16", 6), "pie_color#7057": v("Byte", 1)}))
    for t, target in zip(spec.get("toggles", []), toggle_refs):
        items.append(obj(1702, "toggle_button_panel_item", {
            **common(*conf["lamps"][t[1]]["rect"]), "tooltip_text#6867": v("String", t[3]), "data_model#6220": target,
            "title#6241": v("String", t[0]), "icon_name#6239": v("String", t[6]), "style#6240": v("Byte", 2),
            "label_style#6267": v("Byte", 1), "color#7527": v("Int16", TITLE_COLOR)}))
    pictures, rules = retro.overlay(conf, spec["decimals"], spec["choices"], spec.get("stepped_suffix", ""))
    items += pictures
    expressions = [obj(1728, "panel_expression", {"expression#6274": v("String", e), "panel_item#6275": ref(t),
                                                  "attribute_id#6316": v("Int16", 6309)}) for e, t in rules] + list(extra_expressions)
    grid = obj(1681, "grid_panel_item", {
        "layout_settings#6226": v("NullObject"), "items#6221": v("ObjectList", owned(*items)),
        "border_style#6228": v("Byte", 0), "title#6242": v("String", ""),
        "show_title#6243": v("Bool", False), "title_color#6522": v("Byte", 6), "brightness#6245": v("Byte", 0)})
    return obj(1680, "panel", {
        "name#6211": v("String", "Main"), "root_item#6212": v("Object", grid),
        "width#6232": v("Int16", conf["width"]), "height#6233": v("Byte", PANEL_HEIGHT),
        "expressions#6277": v("ObjectList", owned(*expressions))})


RETRO_WELL = """half4 main(float2 fragCoord) {
    return half4(half3(float3(.040, .046, .052)), 1.);
}
"""


def vu_meter(connections):
    return obj(40, "vu_meter_atom", {
        "settings#6194": settings(connections), "channel_count#607": v("Byte", 0), "scale_style#2075": v("Int32", 0)})



def cell_rects(spec, g):
    """Option cells (the shared unit frame): each takes one knob cell, an orange title at its top (level with section titles) and its controls under it.
    spec["cells"] entries: (column, row, title, [choice or toggle identifiers], optional width). Toggles share the width."""
    px, py = spec.get("pitch_x", PITCH_X), spec.get("pitch_y", PITCH_Y)
    labels, rects = [], {}
    for cell in spec.get("cells", []):
        col, row, title, ids = cell[:4]
        w = cell[4] if len(cell) > 4 else spec.get("knob_w", KNOB_W)
        x, y0 = g["knob_x"] + col * px, CTRL_TOP + spec.get("row0", 0) + int(row * py)
        labels.append((x, y0, w, title))
        n = len(ids)
        for k, ident in enumerate(ids):
            rects[ident] = (x + int(round(k * w / n)), y0 + 5, int(w / n) if n > 1 else w)
    return labels, rects


def main_panel(spec, g, knob_refs, choice_refs, drawing_ref, in_vu, out_vu, display_item=None, expressions=(), backdrop_ref=None, overlay=None, toggle_refs=()):
    items = []
    knob_rects = []
    if backdrop_ref is not None:
        items.append(obj(5517, "", {
            "layout_settings#6226": v("Object", grid_layout(0, 0, g["width"], PANEL_HEIGHT)),
            "is_visible#6309": v("Bool", True), "is_enabled#6310": v("Bool", True),
            "tooltip_text#6867": v("String", ""), "help_id#10543": v("String", ""),
            "help_location#10546": v("Byte", 0), "data_model#6220": backdrop_ref}))
    cols = spec["cols"]
    disp_h = spec.get("display_h", PANEL_HEIGHT - 2 * TOP)
    choosers_h = 6 if "chooser_abs" in spec else (0 if (spec.get("layout") == "bar" or "chooser_pos" in spec or "chooser_col" in spec or "cells" in spec) else 6 * len(spec["choices"]))
    for name, vu, key in (("Input peak meter", in_vu, "in_x"), ("Output peak meter", out_vu, "out_x")):
        if vu is not None:
            items.append(obj(1724, "meter_panel_item", {
                "layout_settings#6226": v("Object", grid_layout(g[key], TOP, METER_W, PANEL_HEIGHT - 2 * TOP)),
                "is_visible#6309": v("Bool", True), "is_enabled#6310": v("Bool", True),
                "tooltip_text#6867": v("String", name), "data_model#6742": vu,
                "meter_style#6738": v("Int32", 0), "meter_origin#6739": v("Int32", 2)}))
    def shader_item():
        return obj(5517, "", {
            "layout_settings#6226": v("Object", grid_layout(g["disp_x"], TOP, g["dw"], disp_h - choosers_h)),
            "is_visible#6309": v("Bool", True), "is_enabled#6310": v("Bool", True),
            "tooltip_text#6867": v("String", ""), "help_id#10543": v("String", ""),
            "help_location#10546": v("Byte", 0), "data_model#6220": drawing_ref})
    if display_item is not None:
        nx, ny, nw, nh = spec.get("native_rect", (0, 0, g["dw"], disp_h - choosers_h))
        display_item["fields"]["layout_settings#6226"] = v("Object", grid_layout(g["disp_x"] + nx, TOP + ny, nw, nh))
        items.append(display_item)
        if drawing_ref is not None:
            items.append(shader_item())
    else:
        items.append(shader_item())
    bar = spec.get("layout") == "bar"
    nb = spec.get("n_bottom", 0)
    kp = spec.get("knob_pos")
    for i, (dec, ref) in enumerate(zip(spec["decimals"], knob_refs)):
        if bar:
            if i < nb:
                kx, ky = 2 + i * PITCH_X + (g["dw"] - nb * PITCH_X) // 2, g["bottom_y"]
            else:
                j = i - nb
                kx, ky = g["side_x"] + (j % spec["side_cols"]) * PITCH_X, TOP + (j // spec["side_cols"]) * PITCH_Y
        elif kp:
            kx, ky = g["knob_x"] + kp[i][0] * spec.get("pitch_x", PITCH_X), CTRL_TOP + spec.get("row0", 0) + int(kp[i][1] * spec.get("pitch_y", PITCH_Y))
        else:
            kx, ky = g["knob_x"] + (i % cols) * PITCH_X, TOP + (i // cols) * PITCH_Y
        knob_rects.append((kx, ky, spec.get("knob_w", KNOB_W), spec.get("knob_h", KNOB_H), dec))
        items.append(obj(1687, "knob_panel_item", {
            "layout_settings#6226": v("Object", grid_layout(kx, ky, spec.get("knob_w", KNOB_W), spec.get("knob_h", KNOB_H))),
            "is_visible#6309": v("Bool", True), "is_enabled#6310": v("Bool", True),
            "tooltip_text#6867": v("String", dec[6]), "data_model#6220": ref, "title#6241": v("String", spec.get("titles", {}).get(dec[1], dec[0])),
            "knob_size#6223": v("Byte", spec.get("knob_size", 2)), "show_value_popup#10569": v("Bool", True),
            "attribute_id#11012": v("Int16", 712), "knob_style#7055": v("Byte", 3),
            "label_color#7056": v("Int16", 6), "pie_color#7057": v("Byte", 6)}))
    for (lc, ltext) in spec.get("section_labels", []):
        items.append(obj(1683, "label_panel_item", {
            "layout_settings#6226": v("Object", grid_layout(g["knob_x"] + lc * spec.get("pitch_x", PITCH_X), CTRL_TOP, spec.get("pitch_x", PITCH_X) - 1, 5)),
            "text#6219": v("String", ltext), "color#6520": v("Int16", spec.get("section_color", TITLE_COLOR)),
            "horizontal_alignment#6400": v("Byte", 1), "vertical_alignment#6401": v("Byte", 1)}))
    for (lc, ly, lw, ltext) in spec.get("free_labels", []):
        items.append(obj(1683, "label_panel_item", {
            "layout_settings#6226": v("Object", grid_layout(g["knob_x"] + lc * spec.get("pitch_x", PITCH_X), ly, lw, 5)),
            "text#6219": v("String", ltext), "color#6520": v("Int16", TITLE_COLOR),
            "horizontal_alignment#6400": v("Byte", 1), "vertical_alignment#6401": v("Byte", 1)}))
    cell_labels, cells = cell_rects(spec, g)
    for (lx, ly, lw, ltext) in cell_labels:
        items.append(obj(1683, "label_panel_item", {
            "layout_settings#6226": v("Object", grid_layout(lx, ly, lw, 5)),
            "text#6219": v("String", ltext), "color#6520": v("Int16", TITLE_COLOR),
            "horizontal_alignment#6400": v("Byte", 1), "vertical_alignment#6401": v("Byte", 1)}))
    for (lx, lw, ltext) in spec.get("chooser_labels", []):
        lx = g["disp_x"] + lx if lx >= 0 else g["disp_x"] + g["dw"] + lx
        items.append(obj(1683, "label_panel_item", {
            "layout_settings#6226": v("Object", grid_layout(lx, TOP + disp_h - choosers_h + 1, lw, 5)),
            "text#6219": v("String", ltext), "color#6520": v("Int16", TITLE_COLOR),
            "horizontal_alignment#6400": v("Byte", 1), "vertical_alignment#6401": v("Byte", 1)}))
    for i, (ch, ref) in enumerate(zip(spec["choices"], choice_refs)):
        if ch[1] in cells:
            cx, cy, cw = cells[ch[1]]
        elif bar:
            n_side = len(spec["decimals"]) - nb
            cx, cy, cw = g["side_x"], TOP + ((n_side + spec["side_cols"] - 1) // spec["side_cols"]) * PITCH_Y + 1 + i * 6, spec["side_cols"] * PITCH_X - 1
        elif "chooser_col" in spec:
            col, cy = spec["chooser_col"][i]
            cx, cw = g["knob_x"] + col * spec.get("pitch_x", PITCH_X), spec.get("chooser_w", spec.get("knob_w", KNOB_W))
        elif "chooser_abs" in spec:
            ax, ay, cw = spec["chooser_abs"][i]
            cx = g["disp_x"] + ax if ax is not None else g["disp_x"] + g["dw"] - cw
            cy = TOP + disp_h - choosers_h + 1 + ay
        elif "chooser_pos" in spec:
            cx, cy, cw = g["knob_x"] + spec["chooser_pos"][i][0] * PITCH_X, TOP + spec["chooser_pos"][i][1] * PITCH_Y + 4, KNOB_W
        else:
            cx, cy, cw = g["disp_x"], TOP + disp_h - choosers_h + i * 6 + 1, g["dw"]
        items.append(obj(1714, "popup_chooser_panel_item", {
            "layout_settings#6226": v("Object", grid_layout(cx, cy, cw, 5)),
            "is_visible#6309": v("Bool", True), "is_enabled#6310": v("Bool", True),
            "tooltip_text#6867": v("String", ch[4]), "data_model#6220": ref,
            "attribute_id#11012": v("Int16", 457), "label_style#6262": v("Byte", 0),
            "style#6266": v("Byte", spec.get("chooser_styles", {}).get(i, spec.get("chooser_style", 7))),
            "color#7528": v("Int16", spec.get("chooser_colors", {}).get(i, CHOOSER_COLOR))}))
    for tg, ref in zip(spec.get("toggles", []), toggle_refs):
        if tg[1] in cells:
            tx, ty, tw = cells[tg[1]]
        else:
            col, ty, tw = tg[5]
            tx, ty = int(round(g["knob_x"] + col * spec.get("pitch_x", PITCH_X))), TOP + ty
        items.append(obj(1702, "toggle_button_panel_item", {
            "layout_settings#6226": v("Object", grid_layout(tx, ty, tw, 5)),
            "is_visible#6309": v("Bool", True), "is_enabled#6310": v("Bool", True),
            "tooltip_text#6867": v("String", tg[3]), "data_model#6220": ref, "title#6241": v("String", tg[0]),
            "icon_name#6239": v("String", tg[6] if len(tg) > 6 else ""),
            # With an icon: borderless (jmX 2) and icon only (nqM 1), lit in orange when on; otherwise a text button.
            # tg[7], when given, is the label style (0 text, 1 icon, 2 icon and title)
            "style#6240": v("Byte", 2 if len(tg) > 6 else 0),
            "label_style#6267": v("Byte", tg[7] if len(tg) > 7 else (1 if len(tg) > 6 else 0)),
            "color#7527": v("Int16", TITLE_COLOR if len(tg) > 6 else 6)}))
    if overlay is not None:
        extra_items, extra_exprs = overlay(knob_rects)
        items.extend(extra_items)
        expressions = list(expressions) + list(extra_exprs)
    grid = obj(1681, "grid_panel_item", {
        "layout_settings#6226": v("NullObject"), "items#6221": v("ObjectList", owned(*items)),
        "border_style#6228": v("Byte", 0), "title#6242": v("String", ""),
        "show_title#6243": v("Bool", False), "title_color#6522": v("Byte", 6), "brightness#6245": v("Byte", 0)})
    return obj(1680, "panel", {
        "name#6211": v("String", "Main"), "root_item#6212": v("Object", grid),
        "width#6232": v("Int16", g["width"]), "height#6233": v("Byte", PANEL_HEIGHT),
        "expressions#6277": v("ObjectList", owned(*expressions))})


# The native spectrum reads the unit's main output. It used to read a fourth Nitro output, the output times 50, but a
# Nitro component with four or more audio outputs faults on Windows (blueprint preflight NITRO014). The display's dB
# axis moves down by that lift instead (20 * log10(50)), so the spectrum and the EQ points sit where they did.
SPECTRUM_LIFT_DB = 33.9794
# EB EQ: its curve (panel.sksl) and band points use a symmetric gain axis, 0 dB in the middle. The native display has one y
# axis, the spectrum's, so the points are placed on that: the same height in the window.
EQ_RANGE = (-30.0, 30.0)
EQ_SPECTRUM_RANGE = spectrum_feed.RANGE
EQ_POINT_SCALE = (EQ_SPECTRUM_RANGE[1] - EQ_SPECTRUM_RANGE[0]) / (EQ_RANGE[1] - EQ_RANGE[0])
EQ_POINT_OFFSET = EQ_RANGE[0] * EQ_POINT_SCALE - EQ_SPECTRUM_RANGE[0]


def eq_display(analyser_ref, ref):
    """Native display: log frequency axis, spectrum (common/spectrum_feed.py tilts it), band lines and EQ points.
    Returns (display item, panel expressions). Frequencies are drawn in semitone units (A4 = 69 at 440 Hz)."""
    def stack():
        return v("Object", obj(1803, "stack_panel_item_layout_settings", {"width#6217": v("Byte", 1), "height#6218": v("Byte", 1)}))
    common = lambda: {"layout_settings#6226": stack(), "is_visible#6309": v("Bool", True), "is_enabled#6310": v("Bool", True)}
    spectrum = obj(1852, "display_spectrum_panel_item", {**common(), "analyzer_component#6574": analyser_ref,
                   "graph_style#6575": v("Byte", 1), "color#6577": v("Byte", 0), "tilt_spectrum#11093": v("Double", 0.0)})
    axes = obj(1805, "display_axes_panel_item", {**common(), "show_x_axis#6888": v("Bool", True), "show_y_axis#6889": v("Bool", True),
               "clip_x_axis_lines#6890": v("Bool", False), "clip_y_axis_lines#6891": v("Bool", False),
               "show_x_axis_label#6516": v("Bool", True), "show_y_axis_label#6517": v("Bool", False),
               "show_info_on_hover#6714": v("Bool", True)})
    items, exprs = [spectrum, axes], []
    def line(tooltip, color, expr):
        it = obj(1807, "display_line_panel_item", {**common(), "tooltip_text#6867": v("String", tooltip),
                 "is_interactive#6499": v("Bool", False), "limit_to_display_range#11117": v("Bool", False),
                 "color#6518": v("Byte", color), "offset#6497": v("Double", 60.0), "component#6503": v("NullObject"),
                 "is_horizontal#6498": v("Bool", True), "line_thickness#13800": v("Double", 1.0),
                 "paint_outline#13801": v("Bool", False)})
        items.append(it); exprs.append((expr, it, 6497))
    # the frequency knobs hold ln(Hz) since EQ 1.0: 69 + 12 * log2(f / 440)
    note = lambda p: f"17.31234049 * {p} - 36.3763166"
    line("High-Pass", 2, note("HP_HZ"))
    line("Low-Pass", 2, note("LP_HZ"))
    for tip, fp, gp, col in (("Low", "LOW_HZ", "LOW_GAIN", 1), ("Low-Mid", "LM_HZ", "LM_GAIN", 3),
                             ("High-Mid", "HM_HZ", "HM_GAIN", 4), ("High", "HIGH_HZ", "HIGH_GAIN", 5)):
        line(tip + " frequency", col, note(fp))
        pt = obj(1806, "display_point_panel_item", {**common(), "offset_x#6500": v("Double", 60.0), "offset_y#6501": v("Double", 0.0),
                 "is_interactive#6499": v("Bool", False), "show_modulated_value#6730": v("Bool", False)})
        items.append(pt); exprs.append((note(fp), pt, 6500)); exprs.append((f"{EQ_POINT_SCALE:.4f} * {gp} - {EQ_POINT_OFFSET:.4f}", pt, 6501))
    disp = obj(1804, "display_panel_item", {**common(), "items#6221": v("ObjectList", owned(*items)),
               "brightness#6245": v("Byte", 3), "x_min#6504": v("Double", 15.0), "x_max#6505": v("Double", 135.0),
               "x_domain#6506": v("Byte", 2), "x_unit#6507": v("Byte", 4), "y_min#6508": v("Double", EQ_SPECTRUM_RANGE[0]),
               "y_max#6509": v("Double", EQ_SPECTRUM_RANGE[1]), "y_domain#6510": v("Byte", 1), "y_unit#6511": v("Byte", 2),
               "left_margin_visible#10289": v("Bool", False), "right_margin_visible#10290": v("Bool", False),
               "top_margin_visible#10291": v("Bool", False), "bottom_margin_visible#10292": v("Bool", False)})
    return disp, exprs


def backdrop_shader(width, frames):
    """Flat charcoal panel with thin framed sections (the TDR look); frames are (x0, y0, x1, y1) in grid units."""
    rects = "\n".join(f"    d = min(d, frame(p, float2({a:.2f}, {b:.2f}), float2({c:.2f}, {e:.2f}), .5));" for a, b, c, e in frames)
    return f"""float frame(float2 p, float2 lo, float2 hi, float r) {{
    float2 c = (lo + hi) * .5;
    float2 h = (hi - lo) * .5;
    float2 q = abs(p - c) - h + r;
    return length(max(q, 0.)) + min(max(q.x, q.y), 0.) - r;
}}

half4 main(float2 fragCoord) {{
    float2 p = fragCoord / iResolution.xy * float2({float(width):.1f}, {float(PANEL_HEIGHT):.1f});
    float3 col = float3(.128, .133, .143);
    float a = 1.;
    float3 well = float3(.082, .087, .096);
    float3 line = float3(.27, .28, .30);
    float d = 1000.;
{rects}
    if (d < 0.) {{ col = well; a = 1.; }}
    float l = 1. - smoothstep(.04, .16, abs(d));
    col = mix(col, line, l);
    a = max(a, l);
    return half4(half3(col * a), half(a));
}}
"""


def spectrum_display(analyser_ref, x_range, y_range, tilt=4.5):
    """Native display with only the spectrum and axes; the unit's shader draws its curves on top.
    y_range is in true dBFS. tilt: dB an octave; 0 when common/spectrum_feed.py has tilted what the analyser reads."""
    def stack():
        return v("Object", obj(1803, "stack_panel_item_layout_settings", {"width#6217": v("Byte", 1), "height#6218": v("Byte", 1)}))
    common = lambda: {"layout_settings#6226": stack(), "is_visible#6309": v("Bool", True), "is_enabled#6310": v("Bool", True)}
    spectrum = obj(1852, "display_spectrum_panel_item", {**common(), "analyzer_component#6574": analyser_ref,
                   "graph_style#6575": v("Byte", 1), "color#6577": v("Byte", 0), "tilt_spectrum#11093": v("Double", tilt)})
    axes = obj(1805, "display_axes_panel_item", {**common(), "show_x_axis#6888": v("Bool", True), "show_y_axis#6889": v("Bool", True),
               "clip_x_axis_lines#6890": v("Bool", False), "clip_y_axis_lines#6891": v("Bool", False),
               "show_x_axis_label#6516": v("Bool", True), "show_y_axis_label#6517": v("Bool", False),
               "show_info_on_hover#6714": v("Bool", True)})
    return obj(1804, "display_panel_item", {**common(), "items#6221": v("ObjectList", owned(spectrum, axes)),
               "brightness#6245": v("Byte", 3), "x_min#6504": v("Double", x_range[0]), "x_max#6505": v("Double", x_range[1]),
               "x_domain#6506": v("Byte", 2), "x_unit#6507": v("Byte", 4), "y_min#6508": v("Double", y_range[0]),
               "y_max#6509": v("Double", y_range[1]), "y_domain#6510": v("Byte", 1), "y_unit#6511": v("Byte", 2),
               "left_margin_visible#10289": v("Bool", False), "right_margin_visible#10290": v("Bool", False),
               "top_margin_visible#10291": v("Bool", False), "bottom_margin_visible#10292": v("Bool", False)})


def document(spec, project, binary, shader, history=None, glow=None, feed=None):
    """history: the compiled history split unit when spec["history"] is set (common/history.py); glow: the compiled
    spectrum analysis when spec["glow"] is set (common/glow.py); feed: the compiled common/spectrum_feed.py
    when spec["spectrum_before"] names the output trim the spectrum shouldn't follow, or spec["spectrum_fit"] is set
    for a unit without one."""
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

    g = geometry(spec)
    if spec.get("shared_frame"):      # True, or the name of a second shared file that goes after it
        here = Path(__file__).resolve().parent
        extra = (here / spec["shared_frame"]).read_text(encoding="utf-8") if isinstance(spec["shared_frame"], str) else ""
        shader = (here / "frame.sksl").read_text(encoding="utf-8") + extra + shader
    input_proxy = proxy()
    input_owner = connection()
    input_owner["Object"]["fields"]["source_component#248"] = v("Object", input_proxy)
    audio_source = obj(2000, "audio_source_atom", {
        "settings#6194": settings([input_owner]), "channel_count#607": v("Byte", 0),
        "oversampling#608": v("Byte", 0), "port_color#10378": v("Int16", 999),
        "name#3639": v("String", "In"), "preset_identifier#3640": v("String", "IN")})
    compensation = obj(1371, "delay_compensation_atom", {
        "settings#6194": settings([wire(input_proxy)]), "channel_count#607": v("Byte", 0), "oversampling#608": v("Byte", 0)})
    decs = [parameter(d[0], d[1], d[2], d[3], d[4], d[5]) for d in spec["decimals"]]
    for d, atom in zip(spec["decimals"], decs):
        vt = atom["fields"]["value_type#702"]["value"]["fields"]
        if d[1] in spec.get("log_params", ()):   # as EB WaveFilter: stored as ln(value)
            vt["domain#294"] = v("Byte", spec.get("log_domain", 1))
            if "log_engine_domain" in spec:
                vt["engine_domain#295"] = v("Byte", spec["log_engine_domain"])
        if d[1] in spec.get("units", {}):
            vt["unit#296"] = v("Byte", spec["units"][d[1]])
    chs = [integer_parameter(c[0], c[1] + spec.get("stepped_suffix", ""), c[2], c[3], spec["integer_choices"][c[1]]) if c[1] in spec.get("integer_choices", {})
           else indexed_parameter(c[0], c[1], c[2], c[3]) for c in spec["choices"]]
    tgs = [boolean_parameter(t[0], t[1], t[2]) for t in spec.get("toggles", [])]
    n_dec = len(decs)
    inputs = [nitro_port("in", 0, 2, output=False)]
    inputs += [nitro_port(d[7], 1 + i, 1, output=False) for i, d in enumerate(spec["decimals"])]
    inputs += [value_port(c[5], 1 + n_dec + i, boolean=False) for i, c in enumerate(spec["choices"])]
    inputs += [value_port(t[4], 1 + n_dec + len(chs) + i, boolean=True) for i, t in enumerate(spec.get("toggles", []))]
    vectors = spec.get("vectors", 1)
    outputs = [nitro_port("out", 0, 2, output=True)] + [nitro_port("display" if i == 0 else f"display{i + 1}", 1 + i, 4, output=True) for i in range(vectors)]
    dsp = obj(1721, "nitro_atom", {
        "settings#6194": settings([wire(compensation), *(wire(p) for p in decs), *(wire(c) for c in chs), *(wire(t) for t in tgs)]),
        "channel_count#607": v("Byte", 0), "oversampling#608": v("Byte", 0),
        "fft_order#6567": v("Byte", 0), "code_storage#10421": v("ByteArray", [0, *binary]),
        "is_code_storage_binary_ast#14616": v("Bool", True),
        "use_code_path#11360": v("Bool", False), "code_path#11357": v("String", ""),
        "nitro_inputs#15756": v("ObjectList", owned(*inputs)),
        "nitro_outputs#15757": v("ObjectList", owned(*outputs))})
    native_eq = spec.get("native_display") == "eq"
    native = spec.get("native_display") in ("eq", "spectrum")
    hist = spec.get("history")
    # with a history, its vector feeds the history's split unit, not the main drawing
    # (with "feeds", the history reads display vectors the main drawing also uses)
    main_vectors = [i for i in range(vectors) if not hist or "feeds" in hist or i + 1 != hist["vector"]]
    drawing_inputs = [wire(dsp, 1 + i) for i in main_vectors] + [connection() for _ in range(9 - len(main_vectors))]
    drawing = obj(5512, "", {
        "settings#6194": settings(drawing_inputs),
        "channel_count#607": v("Byte", 0), "name#374": v("String", ""),
        "prevent_parent_from_sleeping#11002": v("Bool", spec.get("drawing_awake", False)),
        "preset_identifier#701": v("String", "PANEL_DRAWING"), "#16316": v("WideString", shader)})
    analyser = None
    display_item, expressions = None, ()
    heard = dsp                       # what the spectrum and its colours analyse
    if native and feed:
        trims = [decs[[d[1] for d in spec["decimals"]].index(spec["spectrum_before"])]] if spec.get("spectrum_before") else []
        heard = obj(1721, "nitro_atom", {
            "settings#6194": settings([wire(dsp, 0), *(wire(t) for t in trims)]),
            "channel_count#607": v("Byte", 0), "oversampling#608": v("Byte", 0),
            "fft_order#6567": v("Byte", 0), "code_storage#10421": v("ByteArray", [0, *feed]),
            "is_code_storage_binary_ast#14616": v("Bool", True),
            "use_code_path#11360": v("Bool", False), "code_path#11357": v("String", ""),
            "nitro_inputs#15756": v("ObjectList", owned(nitro_port("in", 0, 2, output=False), *(nitro_port("output", 1, 1, output=False) for _ in trims))),
            "nitro_outputs#15757": v("ObjectList", owned(nitro_port("out", 0, 2, output=True), nitro_port("plain", 1, 2, output=True)))})
    if native:
        analyser = obj(1851, "spectrum_analyser_component", {
            "settings#6194": settings([wire(heard, 0)]), "channel_count#607": v("Byte", 0), "name#374": v("String", "Output"),
            "prevent_parent_from_sleeping#11002": v("Bool", False), "oversampling#13595": v("Byte", 0),
            "overlap#6571": v("Double", 0.5), "window_function#6573": v("Byte", 12)})
        if native_eq:
            display_item, raw = eq_display(ref(analyser), ref)
            expressions = [obj(1728, "panel_expression", {"expression#6274": v("String", e), "panel_item#6275": ref(t),
                               "attribute_id#6316": v("Int16", a)}) for e, t, a in raw]
        else:
            # The old range (-42, 18) was for the output lifted by SPECTRUM_LIFT_DB; the same picture in true dBFS:
            display_item = spectrum_display(ref(analyser), spec["native_x"],
                                            spec.get("native_y", spectrum_feed.RANGE if feed else (-42.0 - SPECTRUM_LIFT_DB, 18.0 - SPECTRUM_LIFT_DB)),
                                            0.0 if feed else 4.5)
    glow_atoms, glow_drawing = [], None
    if native and spec.get("glow"):
        from devices.common import glow as glow_mod
        spectro = obj(1721, "nitro_atom", {
            "settings#6194": settings([wire(heard, 0 if heard is dsp else 1)]),
            "channel_count#607": v("Byte", 0), "oversampling#608": v("Byte", 0),
            "fft_order#6567": v("Byte", 0), "code_storage#10421": v("ByteArray", [0, *glow]),
            "is_code_storage_binary_ast#14616": v("Bool", True),
            "use_code_path#11360": v("Bool", False), "code_path#11357": v("String", ""),
            "nitro_inputs#15756": v("ObjectList", owned(nitro_port("in", 0, 2, output=False))),
            "nitro_outputs#15757": v("ObjectList", owned(*[nitro_port(n, i, 4, output=True) for i, n in enumerate(("feed", "glow", "glow2"))]))})
        glow_drawing = obj(5512, "", {
            "settings#6194": settings([wire(spectro, 1), wire(spectro, 2)] + [connection() for _ in range(7)]),
            "channel_count#607": v("Byte", 0), "name#374": v("String", ""),
            "prevent_parent_from_sleeping#11002": v("Bool", False),
            "preset_identifier#701": v("String", "GLOW_DRAWING"),
            "#16316": v("WideString", glow_mod.shader((15.0, 135.0) if native_eq else spec["native_x"]))})
        glow_atoms = [spectro, glow_drawing]
        # the spectrum line in white over the colours, as EB Visualizer's
        sp = display_item["fields"]["items#6221"]["value"][0]["Object"]["fields"]
        sp["color#6577"] = v("Byte", 6)
    in_vu = vu_meter([wire(compensation)]) if spec["meters"].get("in") else None
    out_vu = vu_meter([wire(dsp, 0)]) if spec["meters"].get("out") else None
    # A unit that delays its audio declares it with one latency marker after the DSP, as EB TableShaper and polarity's
    # Multiband FX-4 do (docs/solved-problems.md). spec["latency"] = (delay, unit), unit 0 (samples). Unit 1
    # (placeholder_delay_unit SAMPLES_AT_44KHZ) doesn't help: Bitwig compensated its raw number at 48 kHz (EB Limiter
    # null test, macOS 6.1.10, 2026-12-16), so a reported latency is a fixed number of samples at every rate.
    latency = None
    if spec.get("latency"):
        delay, unit = spec["latency"]
        latency = obj(1437, "processing_delay_placeholder_component", {
            "settings#6194": settings([wire(dsp, 0), connection()]),
            "delay_in_samples#5331": v("Int32", delay), "placeholder_delay_unit#5333": v("Byte", unit),
            "include_input_latency#6435": v("Bool", False), "include_output_latency#5334": v("Bool", False),
            "include_block_size#7158": v("Bool", False)})
    output_proxy = proxy(output=True)
    output_proxy["fields"]["settings#6194"] = settings([wire(latency if latency else dsp, 0)])
    disp_h = spec.get("display_h", PANEL_HEIGHT - 2 * TOP)
    frames = [(g["disp_x"] - .3, TOP - .3, g["disp_x"] + g["dw"] + .3, TOP + disp_h + .3)]
    if spec.get("layout") == "bar":
        frames.append((g["side_x"] - .5, TOP - .2, g["width"] - 1.5, PANEL_HEIGHT - TOP + .2))
    else:
        frames.append((g["knob_x"] - .8, TOP - .3, g["width"] - .3, PANEL_HEIGHT - TOP + .3))
    shader_src = RETRO_WELL if "retro" in spec else backdrop_shader(g["width"], frames)
    backdrop = obj(5512, "", {
        "settings#6194": settings([connection() for _ in range(9)]),
        "channel_count#607": v("Byte", 0), "name#374": v("String", ""),
        "prevent_parent_from_sleeping#11002": v("Bool", False),
        "preset_identifier#701": v("String", "BACKDROP"), "#16316": v("WideString", shader_src)})
    def overlay(rects):
        items, exprs = [], []
        for kx, ky, kw, kh, dec in rects:
            its, rules = knob_overlay((kx, ky, kw, kh), (kw / 2.0, CAP_CY), CAP_R, dec[1], dec[2], dec[3])
            items += its
            exprs += [obj(1728, "panel_expression", {"expression#6274": v("String", e), "panel_item#6275": ref(t),
                       "attribute_id#6316": v("Int16", 6309)}) for e, t in rules]
        return items, exprs
    hist_atoms, hist_display = [], None
    if hist:
        # Bitwig's scope observer, as EB Visualizer's level history (common/history.py): a split unit puts input level,
        # output level and reduction on their own outputs; a scope observer records each; one display draws the three.
        split = obj(1721, "nitro_atom", {
            "settings#6194": settings([wire(dsp, f) for f in hist.get("feeds", [hist.get("vector")])]),
            "channel_count#607": v("Byte", 0), "oversampling#608": v("Byte", 0),
            "fft_order#6567": v("Byte", 0), "code_storage#10421": v("ByteArray", [0, *history]),
            "is_code_storage_binary_ast#14616": v("Bool", True),
            "use_code_path#11360": v("Bool", False), "code_path#11357": v("String", ""),
            "nitro_inputs#15756": v("ObjectList", owned(*([nitro_port(f"feed{i}", i, 4, output=False) for i in range(len(hist["feeds"]))]
                                                       if "feeds" in hist else [nitro_port("feed", 0, 4, output=False)]))),
            "nitro_outputs#15757": v("ObjectList", owned(*[nitro_port(n, i, 2, output=True) for i, n in enumerate(("lv_in", "lv_out", "gr"))]))})
        scopes = [obj(1996, "scope_observer_component", {
            "settings#6194": settings([wire(split, i)]), "channel_count#607": v("Byte", 0), "name#374": v("String", n),
            "prevent_parent_from_sleeping#11002": v("Bool", False), "samples#7108": v("Int32", 1024)})
            for i, n in enumerate(("Input", "Output", "Reduction"))]
        hist_atoms = [split, *scopes]
        plots = [obj(1997, "display_scope_observer_panel_item", {
            # a fixed grid filling the display (the preflight's height check wants one; EB Visualizer used a stack layout)
            "layout_settings#6226": v("Object", grid_layout(0, 0, hist["w"], hist["h"])), "is_visible#6309": v("Bool", True), "is_enabled#6310": v("Bool", True),
            "tooltip_text#6867": v("String", tip), "is_interactive#6499": v("Bool", False),
            "limit_to_display_range#11117": v("Bool", False), "color#6518": v("Byte", col), "label#7100": v("String", ""),
            "component#7101": ref(sc), "numeric_domain_x#7102": v("Byte", 0), "numeric_domain_y#7103": v("Byte", 0),
            "numeric_domain_z#7104": v("Byte", 0), "draw_x_line#7105": v("Bool", False), "draw_y_line#7106": v("Bool", False),
            "dot_size#7107": v("Double", 1.0)})
            for sc, col, tip in zip(scopes, hist.get("colors", (4, 0, 1)),
                                    ("Input level", "Output level", "Gain reduction, hanging from the top"))]
        hist_display = obj(1804, "display_panel_item", {
            "layout_settings#6226": v("Object", grid_layout(*(a + b for a, b in zip(spec["retro"]["window"][:2] if "retro" in spec else (g["disp_x"], TOP), (hist["x"], hist["y"]))), hist["w"], hist["h"])),
            "is_visible#6309": v("Bool", True), "is_enabled#6310": v("Bool", True),
            "help_id#10543": v("String", hist.get("help", "")), "help_location#10546": v("Byte", 0),
            "items#6221": v("ObjectList", owned(*plots)), "brightness#6245": v("Byte", 3),
            "x_min#6504": v("Double", 0.0), "x_max#6505": v("Double", 1.0), "x_domain#6506": v("Byte", 0), "x_unit#6507": v("Byte", 0),
            "y_min#6508": v("Double", 0.0), "y_max#6509": v("Double", 1.0), "y_domain#6510": v("Byte", 0), "y_unit#6511": v("Byte", 0),
            "left_margin_visible#10289": v("Bool", False), "right_margin_visible#10290": v("Bool", False),
            "top_margin_visible#10291": v("Bool", False), "bottom_margin_visible#10292": v("Bool", False)})
    panel = retro_panel(spec, [ref(p) for p in decs], [ref(c) for c in chs], drawing, ref(backdrop),
                        [ref(t) for t in tgs], ref, hist_display, display_item, expressions, glow_drawing) if "retro" in spec else main_panel(spec, g, [ref(p) for p in decs], [ref(c) for c in chs], ref(drawing) if drawing else None,
                       ref(in_vu) if in_vu else None, ref(out_vu) if out_vu else None, display_item, expressions, ref(backdrop), overlay, [ref(t) for t in tgs])
    if hist_display is not None and "retro" not in spec:
        panel["fields"]["root_item#6212"]["value"]["fields"]["items#6221"]["value"].append({"Object": hist_display})
    identity = project["identity"]
    children = [backdrop, audio_source, compensation, *decs, *chs, *tgs, dsp] + ([heard] if heard is not dsp else []) + ([latency] if latency else []) + ([drawing] if drawing else []) + ([analyser] if analyser else []) + [m for m in (in_vu, out_vu) if m] + hist_atoms + glow_atoms
    body = obj(151, "device_contents", {
        "child_components#173": v("ObjectList", owned(*children)),
        "panels#6213": v("ObjectList", owned(panel)),
        "proxy_in_ports#177": v("ObjectList", [ref(input_proxy, list_entry=True), *owned(proxy(note=True))]),
        "proxy_out_ports#178": v("ObjectList", owned(output_proxy)),
        "device_UUID#385": v("Uuid", identity["uuid"]), "device_name#386": v("String", project["name"]),
        "description#2057": v("String", project["presentation"]["description"]),
        "creator#387": v("String", identity["creator"]), "category#390": v("String", identity["category"]),
        "suggest_for_note_input#4846": v("Bool", False), "suggest_for_audio_input#4847": v("Bool", True),
        "settings#6194": v("NullObject"), "fft_order#6566": v("Byte", 0),
        "analysis_fft_order#11047": v("Byte", 11), "analysis_fft_fall_speed#11110": v("Byte", 1),
        "device_revision#13647": v("Byte", spec.get("revision", 7)), "sleep_level_threshold#1977": v("Double", -96.0),
        "sleep_level_timeout#1978": v("Double", 0.05), "prevent_sleep#14608": v("Bool", False),
        "comment#388": v("String", ""), "keywords#389": v("String", spec["keywords"]),
        "device_type#391": v("Byte", 0), "has_been_modified#392": v("Bool", True),
        "color_tint#13354": v("Color", [0.0, 0.0, 0.0, 0.0])})
    object_ids = {id(item): index for index, item in enumerate(iter_owned_objects(body), 1)}
    for wrapper, key, target in bindings:
        wrapper[key] = object_ids[id(target)]
    revision = hashlib.sha1(f"{identity['uuid']}/v{spec.get('revision', 7)}".encode("utf-8")).hexdigest()
    from devices.common import help_ids
    return help_ids.apply({"header": {"format_version": 3, "serialization_format": 2, "document_version": 207,
                       "object_offset": 0, "resources_offset": 0, "flags": 0},
            "metadata": metadata(project, revision), "body": body, "meta_nonce": "0" * 32, "body_nonce": "0" * 32},
        project["name"].replace("EB ", "").replace("-", "").lower())
