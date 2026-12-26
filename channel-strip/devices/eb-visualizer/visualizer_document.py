"""EB Visualizer: six displays, four of which can show at once, chosen with the buttons on the left.

Spectrum (Bitwig's own, with level as colour and the strongest tone), spectrogram, waveform (three scope observers
coloured by pitch), level (momentary loudness and peak over time), goniometer, and the stereo field in eight bands.
Panel expressions put each display that is on into the next free place and hide the buttons of the others at four.

DSP: levels.nitro passes the audio on and feeds the rest, which only feed displays. The spectrogram and the goniometer
need more data than a drawing's twelve floats, so each is made of chains of small units with a drawing each (gen_units.py). Each unit stops working while its display is off. The
device sleeps 4.5 s after silence, so the histories scroll out. Bitwig's sonogram and lightweight oscilloscope items
stayed blank in a Patchbay device (2026-11-27)."""
from __future__ import annotations

import hashlib
from itertools import combinations
from devices.common.document_graph import iter_owned_objects
from devices.common import spectrum_feed
from devices.common.panel_helpers import connection, grid_layout, obj, value as v
import unit_document2 as u
from gen_shaders import COLS, GROUPS, TILE_H, TILE_W, TRAILS

owned, settings, proxy, nitro_port, metadata = u.owned, u.settings, u.proxy, u.nitro_port, u.metadata
PANEL_HEIGHT = 53
REVISION = 12


def stack():
    return v("Object", obj(1803, "stack_panel_item_layout_settings", {"width#6217": v("Byte", 1), "height#6218": v("Byte", 1)}))


def common():
    return {"layout_settings#6226": stack(), "is_visible#6309": v("Bool", True), "is_enabled#6310": v("Bool", True)}


def display(items, x_range, y_range, x_domain=0, y_domain=0, x_unit=0, y_unit=0):
    return obj(1804, "display_panel_item", {**common(), "items#6221": v("ObjectList", owned(*items)),
               "brightness#6245": v("Byte", 3), "x_min#6504": v("Double", x_range[0]), "x_max#6505": v("Double", x_range[1]),
               "x_domain#6506": v("Byte", x_domain), "x_unit#6507": v("Byte", x_unit), "y_min#6508": v("Double", y_range[0]),
               "y_max#6509": v("Double", y_range[1]), "y_domain#6510": v("Byte", y_domain), "y_unit#6511": v("Byte", y_unit),
               "left_margin_visible#10289": v("Bool", False), "right_margin_visible#10290": v("Bool", False),
               "top_margin_visible#10291": v("Bool", False), "bottom_margin_visible#10292": v("Bool", False)})


def axes():
    return obj(1805, "display_axes_panel_item", {**common(), "show_x_axis#6888": v("Bool", True), "show_y_axis#6889": v("Bool", True),
               "clip_x_axis_lines#6890": v("Bool", False), "clip_y_axis_lines#6891": v("Bool", False),
               "show_x_axis_label#6516": v("Bool", True), "show_y_axis_label#6517": v("Bool", False),
               "show_info_on_hover#6714": v("Bool", True)})


def label(text, x, y, w):
    return obj(1683, "label_panel_item", {"layout_settings#6226": v("Object", grid_layout(x, y, w, 4)),
               "text#6219": v("String", text), "color#6520": v("Int16", 1),
               "horizontal_alignment#6400": v("Byte", 1), "vertical_alignment#6401": v("Byte", 1)})


def place(item, x, y, w, h, help_id=None):
    item["fields"]["layout_settings#6226"] = v("Object", grid_layout(x, y, w, h))
    if help_id:
        item["fields"]["help_id#10543"] = v("String", help_id)
        item["fields"]["help_location#10546"] = v("Byte", 0)
    return item


def nitro(binary, connections, outputs, inputs):
    return obj(1721, "nitro_atom", {
        "settings#6194": settings(connections),
        "channel_count#607": v("Byte", 0), "oversampling#608": v("Byte", 0),
        "fft_order#6567": v("Byte", 0), "code_storage#10421": v("ByteArray", [0, *binary]),
        "is_code_storage_binary_ast#14616": v("Bool", True),
        "use_code_path#11360": v("Bool", False), "code_path#11357": v("String", ""),
        "nitro_inputs#15756": v("ObjectList", owned(*inputs)),
        "nitro_outputs#15757": v("ObjectList", owned(*[nitro_port(n, k, ch, output=True) for k, (n, ch) in enumerate(outputs)]))})


def drawing(connections, name, shader):
    return obj(5512, "", {
        "settings#6194": settings(connections + [connection() for _ in range(9 - len(connections))]),
        "channel_count#607": v("Byte", 0), "name#374": v("String", ""),
        "prevent_parent_from_sleeping#11002": v("Bool", False),
        "preset_identifier#701": v("String", name), "#16316": v("WideString", shader)})


def shader_item(ref_, x, y, w, h):
    return obj(5517, "", {
        "layout_settings#6226": v("Object", grid_layout(x, y, w, h)),
        "is_visible#6309": v("Bool", True), "is_enabled#6310": v("Bool", True),
        "tooltip_text#6867": v("String", ""), "help_id#10543": v("String", ""),
        "help_location#10546": v("Byte", 0), "data_model#6220": ref_})


# The displays in the order they take the four places, with their parameter, default and title. A display can only land
# in a place its order allows (the first is always leftmost), so each needs at most four copies of its items.
# The spectrogram comes first because it has by far the most items: this way it needs one copy.
DISPLAYS = [("SPECTROGRAM", "SHOW_SPECTROGRAM", True, "Spectrogram"), ("SPECTRUM", "SHOW_SPECTRUM", True, "Spectrum"),
            ("WAVEFORM", "SHOW_WAVEFORM", False, "Waveform"), ("LEVEL", "SHOW_LEVEL", True, "Level"),
            ("GONIOMETER", "SHOW_GONIOMETER", True, "Goniometer"), ("BANDS", "SHOW_BANDS", False, "Bands")]
PLACES, PLACE_W, RAIL_W = 4, 51, 20
UNITS = ("levels", "split", "wave", "field", "spectro", "feed", *(f"sono_head{g}" for g in range(GROUPS)), "sono",
         "gonio", "trail_head", "trail")


def visible(i, place):
    """Display i is in this place: it is on, and exactly `place` of those before it are."""
    before = [d[1] for d in DISPLAYS[:i]]
    terms = [" && ".join([DISPLAYS[i][1], *(n if n in on else "!" + n for n in before)]) for on in combinations(before, place)]
    return " || ".join(f"({t})" for t in terms)


def selectable(i):
    """Four at most: a button that is off can be pressed only while two of the other five are off."""
    others = [d[1] for j, d in enumerate(DISPLAYS) if j != i]
    return " || ".join([DISPLAYS[i][1], *(f"(!{a} && !{b})" for a, b in combinations(others, 2))])


def blocked(i):
    """The opposite of selectable(i): it is off and four of the others are on."""
    others = [d[1] for j, d in enumerate(DISPLAYS) if j != i]
    return " || ".join("(" + " && ".join(["!" + DISPLAYS[i][1], *on]) + ")" for on in combinations(others, 4))


def shader_sources(here):
    frame = (here.parent / "eb-unit" / "frame.sksl").read_text(encoding="utf-8")
    names = ["glow", "axis", "grid", "scope", "field", "sono", *(f"trail{i}" for i in range(TRAILS))]
    return {n: ("" if n.startswith(("sono", "trail")) else frame) + (here / f"{n}.sksl").read_text(encoding="utf-8") for n in names}


def document(project, binaries, shaders):
    """binaries: compiled Nitro by unit name (UNITS); shaders: shader_sources()."""
    bindings = []

    def ref(target):
        wrapper = v("ObjectRef", 0)
        bindings.append((wrapper, "value", target))
        return wrapper

    def wire(target, port=0):
        entry = connection(port=port)
        entry["Object"]["fields"]["source_component#248"] = ref(target)
        return entry

    input_proxy = proxy()
    input_owner = connection()
    input_owner["Object"]["fields"]["source_component#248"] = v("Object", input_proxy)
    audio_source = obj(2000, "audio_source_atom", {
        "settings#6194": settings([input_owner]), "channel_count#607": v("Byte", 0),
        "oversampling#608": v("Byte", 0), "port_color#10378": v("Int16", 999),
        "name#3639": v("String", "In"), "preset_identifier#3640": v("String", "IN")})
    compensation = obj(1371, "delay_compensation_atom", {
        "settings#6194": settings([wire(input_proxy)]), "channel_count#607": v("Byte", 0), "oversampling#608": v("Byte", 0)})
    shows = {name: u.boolean_parameter(title, ident, on) for name, ident, on, title in DISPLAYS}

    def unit(name, source, toggles, outputs):
        ports = [nitro_port("in", 0, 2, output=False)] + [u.value_port(n, 1 + k, boolean=True) for k, (n, _) in enumerate(toggles)]
        return nitro(binaries[name], [source, *(wire(shows[d]) for _, d in toggles)], outputs, ports)

    def link(name, sources, outputs):
        """A unit that only takes other units' four-lane outputs."""
        ins = ["feed"] if len(sources) == 1 else ["prev_low", "prev_mid", "prev_high"]
        return nitro(binaries[name], sources, outputs, [nitro_port(n, k, 4, output=False) for k, n in enumerate(ins)])

    levels = unit("levels", wire(compensation), [("show", "LEVEL")], [("out", 2), ("display", 4)])
    split = link("split", [wire(levels, 1)], [("loud", 2), ("peak", 2)])
    wave = unit("wave", wire(levels, 0), [("show", "WAVEFORM")], [("low", 2), ("mid", 2), ("high", 2)])
    field = unit("field", wire(levels, 0), [("show", "BANDS")], [("display", 4), ("display2", 4)])
    spectro = unit("spectro", wire(levels, 0), [("spectrum", "SPECTRUM"), ("spectrogram", "SPECTROGRAM")],
                   [("feed", 4), ("glow", 4), ("glow2", 4)])
    gonio = unit("gonio", wire(levels, 0), [("show", "GONIOMETER")], [("feed", 4), ("display", 4)])

    def chains(heads, name, source, steps):
        """One chain for each head unit; every further unit reads all three outputs of the one before it."""
        outs = [("low", 4), ("mid", 4), ("high", 4)]
        out = [link(h, [wire(source, 0)], outs) for h in heads]
        for _ in range(len(heads) * (steps - 1)):
            before = out[-len(heads)]
            out.append(link(name, [wire(before, k) for k in range(3)], outs))
        return out
    sono = chains([f"sono_head{g}" for g in range(GROUPS)], "sono", spectro, COLS)
    trail = chains(["trail_head"], "trail", gonio, TRAILS)
    # what Bitwig's spectrum draws, kept in its window; the colours, the note and the spectrogram read the audio itself
    feed = unit("feed", wire(levels, 0), [("show", "SPECTRUM")], [("out", 2), ("plain", 2)])
    analyser = obj(1851, "spectrum_analyser_component", {
        "settings#6194": settings([wire(feed, 0)]), "channel_count#607": v("Byte", 0), "name#374": v("String", "Output"),
        "prevent_parent_from_sleeping#11002": v("Bool", False), "oversampling#13595": v("Byte", 0),
        "overlap#6571": v("Double", 0.5), "window_function#6573": v("Byte", 12)})

    def scope(source, port, name):
        return obj(1996, "scope_observer_component", {
            "settings#6194": settings([wire(source, port)]), "channel_count#607": v("Byte", 0), "name#374": v("String", name),
            "prevent_parent_from_sleeping#11002": v("Bool", False), "samples#7108": v("Int32", 1024)})
    scopes = [scope(wave, 0, "Low"), scope(wave, 1, "Mid"), scope(wave, 2, "High"), scope(split, 0, "Loudness"), scope(split, 1, "Peak")]

    def plot(comp, color, tip):
        return obj(1997, "display_scope_observer_panel_item", {**common(), "tooltip_text#6867": v("String", tip),
                   "is_interactive#6499": v("Bool", False), "limit_to_display_range#11117": v("Bool", False),
                   "color#6518": v("Byte", color), "label#7100": v("String", ""), "component#7101": ref(comp),
                   "numeric_domain_x#7102": v("Byte", 0), "numeric_domain_y#7103": v("Byte", 0), "numeric_domain_z#7104": v("Byte", 0),
                   "draw_x_line#7105": v("Bool", False), "draw_y_line#7106": v("Bool", False), "dot_size#7107": v("Double", 1.0)})

    glow_d = drawing([wire(spectro, 1), wire(spectro, 2)], "GLOW_DRAWING", shaders["glow"])
    sono_d = [drawing([wire(s, k) for k in range(3)], f"SONO_{i}", shaders["sono"]) for i, s in enumerate(sono)]
    axis_d = drawing([], "AXIS_DRAWING", shaders["axis"])
    grid_d = drawing([wire(levels, 1)], "GRID_DRAWING", shaders["grid"])
    scope_d = drawing([wire(gonio, 1)], "SCOPE_DRAWING", shaders["scope"])
    trail_d = [drawing([wire(s, k) for k in range(3)], f"TRAIL_{i}", shaders[f"trail{i}"]) for i, s in enumerate(trail)]
    field_d = drawing([wire(field, 0), wire(field, 1)], "FIELD_DRAWING", shaders["field"])

    # Layout (grid units): the buttons on the left, then four places, each a title over a framed display.
    # The hardware look (common/retro.py): a steel faceplate over everything, with a glass window over each place (its
    # title shows at the top of the glass) and a framed recess for the buttons.
    TOP, H = 6, PANEL_HEIGHT - 8
    xs = [RAIL_W + 3 + k * (PLACE_W + 2) for k in range(PLACES)]
    width = xs[-1] + PLACE_W + 4

    def spectrum():
        item = u.spectrum_display(ref(analyser), (15.0, 135.0), spectrum_feed.RANGE, 0.0)
        item["fields"]["items#6221"]["value"][0]["Object"]["fields"]["color#6577"] = v("Byte", 6)   # white over the colours
        return item

    def build(name, x):
        """A display's items at x, bottom to top, and its help ID on the top one."""
        box = (x, TOP, PLACE_W, H)
        if name == "SPECTRUM":
            out = [place(spectrum(), *box), shader_item(ref(glow_d), *box)]
        elif name == "SPECTROGRAM":
            # Tiles from the right edge and up from the time marks, each drawn one grid unit larger all round.
            right, bottom = x + PLACE_W, TOP + 1 + TILE_H * GROUPS
            out = [shader_item(ref(d), right - TILE_W * (i // GROUPS + 1) - 1, bottom - TILE_H * (i % GROUPS + 1) - 1,
                               TILE_W + 2, TILE_H + 2) for i, d in enumerate(sono_d)]
            out.append(shader_item(ref(axis_d), *box))
        elif name == "WAVEFORM":
            out = [place(display([plot(scopes[0], 0, "Low, below 200 Hz"), plot(scopes[1], 3, "Mid, 200 Hz to 2 kHz"),
                                  plot(scopes[2], 4, "High, above 2 kHz")], (0.0, 1.0), (-1.0, 1.0)), *box)]
        elif name == "LEVEL":
            out = [place(display([plot(scopes[3], 4, "Momentary loudness (LUFS)"), plot(scopes[4], 1, "Peak level (dB)")],
                                 (0.0, 1.0), (0.0, 1.0)), *box), shader_item(ref(grid_d), *box)]
        elif name == "GONIOMETER":
            out = [shader_item(ref(d), *box) for d in (scope_d, *reversed(trail_d))]
        else:
            out = [shader_item(ref(field_d), *box)]
        out[-1]["fields"]["help_id#10543"] = v("String", f"eb.visualizer.{name.lower()}")
        return out

    items, expressions = [], []

    def rule(item, text):
        expressions.append(obj(1728, "panel_expression", {"expression#6274": v("String", text), "panel_item#6275": ref(item),
                                                          "attribute_id#6316": v("Int16", 6309)}))
    frames = [(x - .3, TOP - .3, x + PLACE_W + .3, TOP + H + .3) for x in xs]
    backdrop = drawing([], "BACKDROP", u.backdrop_shader(width, frames))
    items.append(shader_item(ref(backdrop), 0, 0, width, PANEL_HEIGHT))
    for i, (name, ident, on, title) in enumerate(DISPLAYS):
        button = obj(1702, "toggle_button_panel_item", {
            "layout_settings#6226": v("Object", grid_layout(1, TOP + 1 + 7 * i, RAIL_W, 6)),
            "is_visible#6309": v("Bool", True), "is_enabled#6310": v("Bool", True),
            "tooltip_text#6867": v("String", f"Show the {title.lower()} display. Four can be on at once: turn one off to choose another"),
            "data_model#6220": ref(shows[name]), "title#6241": v("String", title), "icon_name#6239": v("String", ""),
            "style#6240": v("Byte", 0), "label_style#6267": v("Byte", 0), "color#7527": v("Int16", u.TITLE_COLOR)})
        items.append(button)
        # is_enabled (6310) doesn't stop presses (Bitwig 6.1.10), so at four an off button gives way to a plain name.
        rule(button, selectable(i))
        full = label(title, 1, TOP + 2 + 7 * i, RAIL_W)
        full["fields"]["is_visible#6309"] = v("Bool", False)
        full["fields"]["tooltip_text#6867"] = v("String", "Four displays are on: turn one off to show this one")
        rule(full, blocked(i))
        items.append(full)
        for k in range(min(i + 1, PLACES)):
            for item in (label(name, xs[k], 2, PLACE_W), *build(name, xs[k])):
                item["fields"]["is_visible#6309"] = v("Bool", on and sum(d[2] for d in DISPLAYS[:i]) == k)
                rule(item, visible(i, k))
                items.append(item)
    from devices.common import retro
    face, _ = retro.overlay({"width": width, "knobs": {},
                             "extra_windows": [(x, 2, PLACE_W, TOP + H - 2) for x in xs],
                             "choosers": {"BUTTONS": {"rect": (1, TOP, RAIL_W, 43), "caption": "DISPLAYS"}}}, [])
    items.extend(face)
    grid = obj(1681, "grid_panel_item", {
        "layout_settings#6226": v("NullObject"), "items#6221": v("ObjectList", owned(*items)),
        "border_style#6228": v("Byte", 0), "title#6242": v("String", ""),
        "show_title#6243": v("Bool", False), "title_color#6522": v("Byte", 6), "brightness#6245": v("Byte", 0)})
    panel = obj(1680, "panel", {"name#6211": v("String", "Main"), "root_item#6212": v("Object", grid),
                "width#6232": v("Int16", width), "height#6233": v("Byte", PANEL_HEIGHT), "expressions#6277": v("ObjectList", owned(*expressions))})
    output_proxy = proxy(output=True)
    output_proxy["fields"]["settings#6194"] = settings([wire(levels, 0)])
    identity = project["identity"]
    children = [backdrop, audio_source, compensation, *shows.values(), levels, split, wave, field, spectro, *sono, gonio, *trail, feed, analyser,
                *scopes, glow_d, *sono_d, axis_d, grid_d, scope_d, *trail_d, field_d]
    body = obj(151, "device_contents", {
        "child_components#173": v("ObjectList", owned(*children)),
        "panels#6213": v("ObjectList", owned(panel)),
        "proxy_in_ports#177": v("ObjectList", [{"ObjectRef": 0}, *owned(proxy(note=True))]),
        "proxy_out_ports#178": v("ObjectList", owned(output_proxy)),
        "device_UUID#385": v("Uuid", identity["uuid"]), "device_name#386": v("String", project["name"]),
        "description#2057": v("String", project["presentation"]["description"]),
        "creator#387": v("String", identity["creator"]), "category#390": v("String", identity["category"]),
        "suggest_for_note_input#4846": v("Bool", False), "suggest_for_audio_input#4847": v("Bool", True),
        "settings#6194": v("NullObject"), "fft_order#6566": v("Byte", 0),
        "analysis_fft_order#11047": v("Byte", 11), "analysis_fft_fall_speed#11110": v("Byte", 1),
        "device_revision#13647": v("Byte", REVISION), "sleep_level_threshold#1977": v("Double", -96.0),
        "sleep_level_timeout#1978": v("Double", 4.5), "prevent_sleep#14608": v("Bool", False),
        "comment#388": v("String", ""), "keywords#389": v("String", "elodea blackstar EB visualizer analyzer scope spectrum"),
        "device_type#391": v("Byte", 0), "has_been_modified#392": v("Bool", True),
        "color_tint#13354": v("Color", [0.0, 0.0, 0.0, 0.0])})
    bindings.append((body["fields"]["proxy_in_ports#177"]["value"][0], "ObjectRef", input_proxy))
    object_ids = {id(item): index for index, item in enumerate(iter_owned_objects(body), 1)}
    for wrapper, key, target in bindings:
        wrapper[key] = object_ids[id(target)]
    revision = hashlib.sha1(f"{identity['uuid']}/v{REVISION}".encode("utf-8")).hexdigest()
    from devices.common import help_ids
    return help_ids.apply({"header": {"format_version": 3, "serialization_format": 2, "document_version": 207,
                       "object_offset": 0, "resources_offset": 0, "flags": 0},
            "metadata": metadata(project, revision), "body": body, "meta_nonce": "0" * 32, "body_nonce": "0" * 32}, "visualizer")
