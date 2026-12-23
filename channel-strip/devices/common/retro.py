"""The EB hardware look: a painted steel faceplate, black fluted knobs with aluminium caps, jewel lamps, engraved text.

One picture (a panel image item, class 1719) covers the whole panel, over Bitwig's own controls, with holes where
something underneath must show: a display window, and a ring around each knob for Bitwig's value arc (which also shows
modulation). Images take no clicks, so the native controls below keep the mouse, automation, pop-up values and help.
The knobs are small pictures of their own. What moves is a small image shown by a panel expression: one pointer per step over each knob, one lit jewel per lamp.
Expressions run in the interface, so they follow the controls while the device is bypassed or asleep.

spec["retro"] = {
  "width": grid units,
  "window": (x, y, w, h),                     # the display drawing, seen through a glass window
  "window_labels": [(x, y, height, text)],
  "extra_windows": [(x, y, w, h)],            # more windows on the same drawing (its shader tells them apart by shape)
  "knobs": {IDENT: {"x", "y", "size", "caption", "marks": (low, middle, high)}},   # x, y of the native knob item
                                              # a choice's IDENT gives a stepped knob: "detents": (label, ...) around it
  "choosers": {IDENT: {"rect": (x, y, w, h), "caption"}},                          # the native dropdown in a frame
  "lamps": {IDENT: {"rect": (x, y, w, h), "at": (cx, cy), "caption"}},             # rect is what can be clicked
                                              # "caption_at": (x, y) puts the caption's left end beside the lamp
  "grooves": [(x0, y0, x1, y1)], "text": [(cx, y, height, text)],
  "glass": [(x, y, w, h)],                    # thin-framed windows with a light shadow (a strip of text close to a knob)
  "screws": [(cx, cy)],                       # in place of the four corners
}
A knob's "scale": False leaves out its marks (only the well); size 3 is a size 1 knob in a 9 x 9 item.
All positions are in grid units (one is 4 interface pixels).
"""
from __future__ import annotations

import base64
import io
import math
from functools import lru_cache

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

from devices.common.glyphs import DIGITS, GLYPHS, arc
from devices.common.metal_knob import SWEEP, UNIT_PX, _num, _wrap, image_item

H = 53                  # panel height
PX = 12                 # picture pixels per grid unit
SS = 2                  # drawn at this multiple, then reduced
STEPS = 55              # pointer positions (odd: one is the middle)

CREAM, AMBER = (226, 219, 198), (255, 170, 58)
PAINT = np.array([47, 57, 63], float)

# Bitwig's knob sizes: item width and height, the arc's centre in the item, the arc's inner and outer radius. Measured on
# screenshots (1: EB Gain 1.0; 2: EB TableShaper). knob_style as those devices use it.
KNOBS = {1: dict(w=13, h=12, cx=6.5, cy=3.5, arc=(2.98, 3.50), style=3),
         2: dict(w=19, h=15, cx=9.3, cy=5.45, arc=(5.0, 5.5), style=2),
         # knob_size 1 in a 9 x 9 item, no title room (EB BlackStrip's slot knobs: metal_knob.knob_overlay's centre)
         3: dict(w=9, h=9, cx=4.5, cy=3.55, arc=(2.98, 3.50), style=3, native=1)}

_TEXT = dict(GLYPHS)
_TEXT.update({str(d): s for d, s in DIGITS.items()})
_TEXT.update({
    "+": [[(.5, .55), (.5, 1.45)], [(.1, 1.0), (.9, 1.0)]],
    "-": [[(.15, 1.0), (.85, 1.0)]],
    ".": [[(.5, 1.9), (.5, 1.91)]],
    "/": [[(.15, 1.94), (.85, .06)]],
    "Ø": [arc(.5, 1.0, .52, .52, 0, 360, 36), [(-.05, 1.85), (1.05, .15)]],
    " ": [],
})
ADVANCE = {"I": .62, "1": .8, " ": .7, ".": .5, "M": 1.18, "W": 1.25, "Ø": 1.35}


def text_width(text, h):
    return sum(ADVANCE.get(c, 1.0) * h / 2 * 1.02 for c in text)


def _strokes(text, cx, y, h):
    """The text's strokes as point lists in grid units, centred on cx, top at y."""
    u = h / 2
    x = cx - text_width(text, h) / 2
    for c in text:
        if c not in _TEXT:
            raise ValueError(f"no engraved letter for {c!r} in {text!r}")
        a = ADVANCE.get(c, 1.0) * u * 1.02
        for path in _TEXT[c]:
            yield [(x + a / 2 + (px - .5) * u, y + py * u) for px, py in path]
        x += a


def _line_mask(size, paths, width, k):
    im = Image.new("L", size)
    d = ImageDraw.Draw(im)
    r = width * k / 2
    for path in paths:
        pts = [(px * k, py * k) for px, py in path]
        if len(pts) > 1:
            d.line(pts, fill=255, width=max(1, round(2 * r)))
        for (px, py) in pts:
            d.ellipse((px - r, py - r, px + r, py + r), fill=255)
    return np.asarray(im, float) / 255


class _Plate:
    """A picture in grid units, drawn with numpy (colour 0..255, alpha 0..1)."""

    def __init__(self, w, h, x0=0.0, y0=0.0):
        self.k = PX * SS
        self.w, self.h = w, h
        n, m = round(w * self.k), round(h * self.k)
        yy, xx = np.mgrid[0:m, 0:n].astype(float)
        self.x, self.y = x0 + (xx + .5) / self.k, y0 + (yy + .5) / self.k
        self.x0, self.y0 = x0, y0
        self.rgb = np.zeros((m, n, 3))
        self.a = np.zeros((m, n))

    def cover(self, sd):
        """Coverage 0..1 of the region where the distance sd (grid units) is below zero."""
        return np.clip(.5 - sd * self.k / SS, 0, 1)

    def paint(self, colour, cover):
        """Put a colour over what is there; cover may be soft."""
        cover = np.clip(cover, 0, 1)[..., None]
        a = self.a[..., None]
        out = cover + a * (1 - cover)
        colour = np.broadcast_to(np.asarray(colour, float), self.rgb.shape)
        self.rgb = np.where(out > 1e-6, (colour * cover + self.rgb * a * (1 - cover)) / np.maximum(out, 1e-6), self.rgb)
        self.a = out[..., 0]

    def light(self, amount):
        """Lighten (> 0) or darken (< 0) the colour."""
        self.rgb = np.clip(self.rgb + np.asarray(amount)[..., None] * 255, 0, 255)

    def cut(self, cover, leave=0.0):
        self.a = self.a * (1 - np.clip(cover, 0, 1) * (1 - leave))

    def lines(self, paths, width):
        m = _line_mask((self.a.shape[1], self.a.shape[0]), [[(px - self.x0, py - self.y0) for px, py in p] for p in paths], width, self.k)
        return m

    def disc(self, cx, cy):
        dx, dy = self.x - cx, self.y - cy
        return np.hypot(dx, dy), np.arctan2(dy, dx)

    def box(self, x, y, w, h, r):
        qx = np.abs(self.x - (x + w / 2)) - w / 2 + r
        qy = np.abs(self.y - (y + h / 2)) - h / 2 + r
        return np.hypot(np.maximum(qx, 0), np.maximum(qy, 0)) + np.minimum(np.maximum(qx, qy), 0) - r

    def png(self, few_colours=False):
        a = np.clip(self.a, 0, 1)
        pre = np.dstack([self.rgb * a[..., None], a * 255])
        m, n = a.shape
        pre = pre.reshape(m // SS, SS, n // SS, SS, 4).mean((1, 3))
        al = pre[..., 3:] / 255
        rgb = np.where(al > 1e-4, pre[..., :3] / np.maximum(al, 1e-4), 0)
        out = np.dstack([rgb, pre[..., 3:]])
        im = Image.fromarray(np.clip(out + .5, 0, 255).astype(np.uint8), "RGBA")
        if few_colours:    # 256 (with their transparency): a sixth of the size; the paint's grain hides the steps
            im = im.quantize(256, method=Image.Quantize.FASTOCTREE, kmeans=3, dither=Image.Dither.NONE)
        buf = io.BytesIO()
        im.save(buf, "PNG", optimize=True)
        return buf.getvalue()


def _smooth(x, a, b):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def _engrave(p, text, cx, y, h, colour=CREAM, width=None):
    paths = list(_strokes(text, cx, y, h))
    w = width or max(.20, h * .115)
    p.paint((12, 15, 17), .55 * p.lines([[(a + .02, b + .11) for a, b in q] for q in paths], w))
    p.paint(colour, p.lines(paths, w) * .95)


def _screw(p, cx, cy, angle, r=1.05):
    d, th = p.disc(cx, cy)
    p.paint((8, 10, 12), .55 * (1 - _smooth(np.hypot(p.x - cx, p.y - cy - .18), r * .9, r * 1.45)))
    p.paint((14, 17, 19), p.cover(d - r * 1.10))
    lit = .5 + .5 * np.cos(th + 2.2)
    dome = 92 + 78 * lit - 34 * (d / r) ** 3
    p.paint(np.stack([dome * 1.0, dome * .985, dome * .94], -1), p.cover(d - r))
    c, s = math.cos(math.radians(angle)), math.sin(math.radians(angle))
    u, v_ = (p.x - cx) * c + (p.y - cy) * s, -(p.x - cx) * s + (p.y - cy) * c
    slot = np.maximum(np.abs(v_) - .16, np.abs(u) - r * .86)
    p.paint((168, 164, 152), .5 * p.cover(np.maximum(np.abs(v_ - .13) - .16, np.abs(u) - r * .86)))
    p.paint((20, 22, 24), p.cover(slot))


def _groove(p, x0, y0, x1, y1):
    if x0 == x1:
        along, d = p.cover(np.abs(p.y - (y0 + y1) / 2) - abs(y1 - y0) / 2), p.x - x0
    else:
        along, d = p.cover(np.abs(p.x - (x0 + x1) / 2) - abs(x1 - x0) / 2), p.y - y0
    p.paint((15, 19, 22), along * p.cover(np.abs(d) - .13))
    p.paint((96, 108, 114), .55 * along * p.cover(np.abs(d - .25) - .09))


def detent_angles(n):
    """A stepped knob's positions in degrees, spread over the sweep as Bitwig's arc shows index / (n - 1)."""
    return [-SWEEP / 2 + SWEEP * j / (n - 1) for j in range(n)]


def _dial(p, cx, cy, size, marks, detents=None, scale=True):
    """The scale on the plate and the well that shows Bitwig's value arc."""
    k = KNOBS[size]
    a0, a1 = k["arc"]
    well = a1 + .20
    big = a1 / 3.5
    d, th = p.disc(cx, cy)
    # scale: eleven marks, the ends and the middle longer
    r0 = well + .42
    for longer in ((False, True) if scale else ()):
        paths = []
        angles = [(a, True) for a in detent_angles(len(detents))] if detents else \
                 [(-SWEEP / 2 + SWEEP * i / 10, i in (0, 5, 10)) for i in range(11)]
        for deg, long_ in angles:
            if long_ != longer:
                continue
            a = math.radians(deg)
            ln = (.95 if longer else .60) * big ** .5
            paths.append([(cx + r * math.sin(a), cy - r * math.cos(a)) for r in (r0, r0 + ln)])
        p.paint(CREAM if longer else (168, 166, 154), p.lines(paths, .26 if longer else .19) * .9)
    r_text = r0 + .95 * big ** .5
    h = 1.75
    for text, a in () if not scale else (zip(detents, detent_angles(len(detents))) if detents else zip(marks, (-SWEEP / 2, 0, SWEEP / 2))):
        if not text:
            continue
        sx, sy = math.sin(math.radians(a)), -math.cos(math.radians(a))
        if abs(a) < 1:
            _engrave(p, text, cx, cy - r_text - .45 - h, h, (200, 195, 178))
        else:
            off = text_width(text, h) / 2 + .15
            _engrave(p, text, cx + sx * r_text + math.copysign(off, sx), cy + sy * r_text - .55, h, (200, 195, 178))
    # the well: an edge catching the light below, then a hole down to the native arc
    p.paint((104, 116, 122), .6 * p.cover(np.hypot(p.x - cx, p.y - cy - .12) - well - .10))
    p.paint((10, 12, 14), p.cover(d - well - .08))
    p.cut(p.cover(d - well))


@lru_cache(maxsize=None)
def _knob_png(size):
    """The knob (pointer apart) with its shadow, as big as the native knob item."""
    k = KNOBS[size]
    p = _Plate(k["w"], k["h"])
    cx, cy = k["cx"], k["cy"]
    a0, a1 = k["arc"]
    well, skirt = a1 + .20, a0 - .14
    big = a1 / 3.5
    d, th = p.disc(cx, cy)
    # the shadow it throws over plate and well
    sh = np.hypot(p.x - cx - .12 * big, p.y - cy - .42 * big)
    p.paint((0, 0, 0), .55 * (1 - _smooth(sh, skirt * .86, skirt * 1.17)) * (d < well * 1.6))
    # fluted black skirt
    flutes = 18 if size == 2 else 12
    edge = skirt - .10 * big * (.5 + .5 * np.cos(th * flutes)) ** 2
    lit = np.cos(th + 2.15)                          # light from the upper left
    ridge = np.sin(th * flutes)
    black = 34 + 16 * lit + 12 * ridge * lit
    black = black + 46 * np.exp(-((d - skirt * .80) / (.10 * big)) ** 2) * np.clip(lit, 0, 1) ** 1.5
    black = np.where(d < skirt * .78, 27 + 9 * lit, black)
    p.paint(np.stack([black * .97, black, black * 1.03], -1), p.cover(d - edge))
    # spun aluminium cap
    cap = skirt * .62
    rho = d / cap
    rng = np.random.default_rng(5)
    ring = np.interp(d * PX / 1.1, np.arange(200), rng.normal(0, 1, 200))
    lobe = .5 + .5 * np.cos(2 * (th + 2.2))
    met = 128 + 78 * lobe ** 1.6 + 5 * ring
    met = np.where(rho > .86, 150 + 66 * lit, met)
    p.paint((9, 10, 11), p.cover(d - cap - .09 * big))
    p.paint(np.stack([met, met * .99, met * .965], -1), p.cover(d - cap))
    return p.png()


def _lamp(p, cx, cy, on):
    r = 1.62
    d, th = p.disc(cx, cy)
    lit = np.cos(th + 2.2)
    if on:
        glow = np.exp(-(np.maximum(d - r, 0) / 1.15) ** 1.4) * .62 * (d < 4.4)
        p.paint((255, 138, 30), glow)
    else:
        p.paint((0, 0, 0), .5 * (1 - _smooth(np.hypot(p.x - cx, p.y - cy - .25), r * 1.05, r * 1.6)))
    rim = 96 + 62 * lit
    p.paint((10, 12, 13), p.cover(d - r - .46))
    p.paint(np.stack([rim, rim * .98, rim * .93], -1), p.cover(d - r - .36))
    p.paint((10, 9, 8), p.cover(d - r - .02))
    q = np.clip(d / r, 0, 1)[..., None]
    if on:
        core = np.array([255, 236, 168.]) * (1 - _smooth(q, 0, .62)) + np.array([255, 160, 44.]) * _smooth(q, 0, .62)
        col = core * (1 - .38 * _smooth(q, .62, 1.0))
    else:
        col = np.array([92, 50, 20.]) * (1 - .58 * _smooth(q, .25, 1.0))
        low = np.clip((p.y - cy) / r, 0, 1)[..., None] * (q < .86)
        col = col + np.array([46, 24, 6.]) * low
    p.paint(col, p.cover(d - r))
    shine = np.exp(-(((p.x - cx + .52) / .50) ** 2 + ((p.y - cy + .66) / .30) ** 2))
    p.paint((255, 250, 236), (.75 if on else .42) * shine)


def _face(conf):
    w = conf["width"]
    p = _Plate(w, H)
    rng = np.random.default_rng(21)
    m, n = p.a.shape
    # fine paint grain in picture pixels, in few levels so the picture stays small
    g = np.round(rng.normal(0, 1.0, (m // SS, n // SS))).clip(-1, 1) * 2.0
    g = np.repeat(np.repeat(g, SS, 0), SS, 1)
    wear = Image.fromarray(rng.uniform(0, 255, (7, max(4, w // 8))).astype(np.uint8)).resize((n, m), Image.Resampling.BICUBIC)
    shade = 1.10 - .20 * p.y / H + (np.round(np.asarray(wear, float) / 16) / 16 - .5) * .035
    p.rgb = np.clip(PAINT * shade[..., None] + g[..., None], 0, 255)
    p.a[:] = 1
    edge = p.box(.15, .15, w - .3, H - .3, .7)
    p.light(.16 * np.exp(-((edge + .32) / .13) ** 2) * np.clip(1.25 - 2.2 * p.y / H, -.6, 1))
    p.paint((9, 11, 12), 1 - p.cover(edge))
    for gr in conf.get("grooves", ()):
        _groove(p, *gr)
    for x, y, ww, wh in tuple(conf[k] for k in ("window",) if k in conf) + tuple(conf.get("extra_windows", ())):
        b = p.box(x, y, ww, wh, .7)
        p.paint((100, 112, 118), .7 * p.cover(p.box(x - .42, y - .30, ww + .84, wh + .9, 1.1)))
        p.paint((13, 16, 18), p.cover(p.box(x - .45, y - .50, ww + .9, wh + 1.0, 1.1)))
        p.cut(p.cover(b))
        # the window's own shadow over the display, darkest at the top
        inside = p.cover(b)
        p.paint((0, 0, 0), inside * .75 * np.exp(-np.clip(p.y - y, 0, 9) / .55))
        p.paint((0, 0, 0), inside * .5 * np.exp(-np.clip(p.x - x, 0, 9) / .4))
    for x, y, ww, wh in conf.get("glass", ()):
        # a shallow recess: light catching its lower lip, a fine dark line round it, a soft shadow under the top edge
        b = p.box(x, y, ww, wh, .45)
        p.paint((112, 124, 130), .55 * p.cover(p.box(x - .16, y - .05, ww + .32, wh + .30, .55)))
        p.paint((18, 22, 25), .8 * p.cover(p.box(x - .16, y - .16, ww + .32, wh + .32, .55)))
        p.cut(p.cover(b))
        inside = p.cover(b)
        p.paint((0, 0, 0), inside * .30 * np.exp(-np.clip(p.y - y, 0, 9) / .3))
    for cx, y, h, text in conf.get("text", ()):
        _engrave(p, text, cx, y, h, (176, 172, 158))
    for k in conf["knobs"].values():
        g_ = KNOBS[k["size"]]
        cx, cy = k["x"] + g_["cx"], k["y"] + g_["cy"]
        _dial(p, cx, cy, k["size"], k.get("marks", ("", "", "")), k.get("detents"), k.get("scale", True))
        if k.get("caption"):
            _engrave(p, k["caption"], cx, k["caption_y"], k.get("caption_h", 2.4))
    for l in conf.get("lamps", {}).values():
        cx, cy = l["at"]
        _lamp(p, cx, cy, False)
        if "caption_at" in l:
            _engrave(p, l["caption"], l["caption_at"][0] + text_width(l["caption"], 2.1) / 2, l["caption_at"][1], 2.1)
        else:
            _engrave(p, l["caption"], cx, l.get("caption_y", cy + 2.75), 2.1)
    for c in conf.get("choosers", {}).values():
        x, y, ww, wh = c["rect"]
        if c.get("caption"):
            _engrave(p, c["caption"], x + ww / 2, y - 3.3, 2.1)
        p.paint((100, 112, 118), .7 * p.cover(p.box(x - .30, y - .16, ww + .60, wh + .66, .75)))
        p.paint((11, 13, 15), p.cover(p.box(x - .32, y - .32, ww + .64, wh + .64, .75)))
        p.cut(p.cover(p.box(x + .06, y + .06, ww - .12, wh - .12, .45)))
    corners = ((1.9, 1.9), (w - 1.9, 1.9), (1.9, H - 1.9), (w - 1.9, H - 1.9))
    for (cx, cy), a in zip(conf.get("screws", corners), (35, -20, -50, 70, 10, -65)):
        _screw(p, cx, cy, a)
    return p.png(few_colours=True)


@lru_cache(maxsize=None)
def _lit_png():
    p = _Plate(9, 9, -4.5, -4.5)
    _lamp(p, 0, 0, True)
    return p.png()


def _svg_picture(png, w, h):
    uri = "data:image/png;base64," + base64.b64encode(png).decode()
    return _wrap(w, h, f'<image x="0" y="0" width="{w * UNIT_PX}" height="{h * UNIT_PX}" href="{uri}" xlink:href="{uri}"/>')


def pointer_lines(size, step, steps=STEPS):
    """The pointer at a step: [(x0, y0, x1, y1, width, colour)] in grid units inside the knob item."""
    k = KNOBS[size]
    skirt = k["arc"][0] - .14
    a = math.radians(-SWEEP / 2 + SWEEP * step / (steps - 1))
    sx, sy = math.sin(a), -math.cos(a)
    big = k["arc"][1] / 3.5
    at = lambda r0, r1, w, c: (k["cx"] + r0 * skirt * sx, k["cy"] + r0 * skirt * sy, k["cx"] + r1 * skirt * sx, k["cy"] + r1 * skirt * sy, w * big ** .7, c)
    return [at(.18, .56, .34, "#14171a"), at(.72, .93, .36, "#f4eeda")]


def _pointer_svg(size, step, steps=STEPS):
    k, u = KNOBS[size], UNIT_PX
    return _wrap(k["w"], k["h"], "".join(
        f'<line x1="{a * u:.2f}" y1="{b * u:.2f}" x2="{c * u:.2f}" y2="{d * u:.2f}" stroke="{col}" stroke-width="{w * u:.2f}" stroke-linecap="round"/>'
        for a, b, c, d, w, col in pointer_lines(size, step, steps)))


def step_rule(ident, lo, hi, j):
    """metal_knob.step_rule for this module's number of steps."""
    shift = -lo if lo < 0 else 0.0
    expr = f"{ident}+{_num(shift)}" if shift else ident
    a0, span, n = lo + shift, hi - lo, STEPS - 1
    a, b = a0 + span * (j - .5) / n, a0 + span * (j + .5) / n
    if j == 0:
        return f"{expr}<{_num(b)}"
    if j == n:
        return f"{expr}>={_num(a)}"
    return f"{expr}>={_num(a)} && {expr}<{_num(b)}"


def detent_rule(ident, n, j):
    """The expression for a stepped knob's position j of n: the parameter reads as its index."""
    if j == 0:
        return f"{ident}<0.5"
    if j == n - 1:
        return f"{ident}>={_num(j - .5)}"
    return f"{ident}>={_num(j - .5)} && {ident}<{_num(j + .5)}"


def overlay(conf, decimals, choices=(), suffix=""):
    """The picture items over the native controls: (items, [(expression, item)]). suffix: what the stepped knobs' saved
    names end in (spec "stepped_suffix")."""
    w = conf["width"]
    items, rules = [image_item(0, 0, w, H, _svg_picture(_face(conf), w, H))], []
    ranges = {d[1]: d[2:5] for d in decimals}
    stepped = {c[1]: (len(c[2]), c[3]) for c in choices}
    for ident, k in conf["knobs"].items():
        g = KNOBS[k["size"]]
        items.append(image_item(k["x"], k["y"], g["w"], g["h"], _svg_picture(_knob_png(k["size"]), g["w"], g["h"])))
        if ident in stepped:
            n, default = stepped[ident]
            for j in range(n):
                it = image_item(k["x"], k["y"], g["w"], g["h"], _pointer_svg(k["size"], j, n), visible=j == default)
                items.append(it)
                rules.append((detent_rule(ident + suffix, n, j), it))
            continue
        lo, hi, default = ranges[ident]
        start = round((default - lo) / (hi - lo) * (STEPS - 1))
        for j in range(STEPS):
            it = image_item(k["x"], k["y"], g["w"], g["h"], _pointer_svg(k["size"], j), visible=j == start)
            items.append(it)
            rules.append((step_rule(ident, lo, hi, j), it))
    for ident, l in conf.get("lamps", {}).items():
        cx, cy = l["at"]
        assert (cx - 4.5) % 1 == 0 and (cy - 4.5) % 1 == 0, "a lamp's centre must be at .5 so its image fits the grid"
        it = image_item(int(cx - 4.5), int(cy - 4.5), 9, 9, _svg_picture(_lit_png(), 9, 9), visible=False)
        items.append(it)
        rules.append((ident, it))
    return items, rules
