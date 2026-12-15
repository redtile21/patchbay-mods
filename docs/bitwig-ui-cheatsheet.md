# Building mod UI from Bitwig's widgets

What we know about building panels, windows and Inspector blocks out of Bitwig's own widgets, and the size budget
every panel must meet. Learned on WigTable (2026-12-08 to 12-14); the source of truth is the code it points to.

Bitwig's internal names below are **macOS 6.1.10** names (what our sources compile against since 2026-12-12). They
change with every Bitwig build. When they disagree with the code, the code is right:
`wigtable/src/dev/redtile21/wigtable/bitwig/EditorView.java` (its imports name each class's role).

## The size budget

WigTable 0.5.0 was laid out on a large monitor and overflowed a laptop, first in width, then in height: two rounds of
rework. Design for the laptop from the start.

- **Width: at most about 1,000 layout units** for the widest row. A MacBook's Bitwig window leaves about 1,100 for a
  lower panel with the browser or Inspector open (measured from a screenshot: about 1.6 screen pixels per unit).
  Nothing in a row may need more than that; Bitwig clips what doesn't fit, it doesn't wrap.
  Every row is stretched to the widest one, so a single over-wide row clips **all** rows at the right: when the
  right edge is cut everywhere, add up each row from the code to find the one (WigTable 0.5.1: the dock, ~1,216).
- **Height: keep the fixed rows to about 300 units** so the main view keeps at least 200 on a laptop. A card with a
  heading over its controls costs about 55 units; a one-line card (heading beside the controls) about 30.
- **Estimate before building.** A button or toggle we size is `max(48, 7 × characters + 24)` units (`EditorView.width`),
  a label about 7 units a character, a card adds 22 (border and padding), each gap in a row 4–10, the root's padding 16.
  Add up the widest row on paper, or in a quick script, before the first build.
- **Text that varies** (names, device paths, status, hints) never sets a row's width: cut it to a fixed number of
  characters with "…" (`EditorView.cut`). Labels never shorten themselves, and one long hint widened a whole card.
- **Rarely used commands go in a dropdown** (a `Dropdown` whose `get` returns −1 works as a menu): WigTable's eight
  frame commands and five processing commands went from about 1,100 units of buttons to 240.
- **No text over the area the user edits.** Labels and readouts go in margins (`WaveCanvas.gutterLeft/gutterBottom`)
  or in a card above. Coordinates for editing must then use the drawing area, not the whole widget.
- **Ask for screenshots on both a laptop and a large monitor** at the first live test. Text and a screenshot are the
  fastest way to find what's cut off.

## Layout

| Role | macOS 6.1.10 | Notes |
|---|---|---|
| Row / column | `dXW.FUU(gap)` / `dXW.cyM(gap)` | Add with `gs(widget)`; `sxw(widget, 1.0f)` adds with weight (takes the spare width). `cyM(0.5f)` centres the children across. |
| Flexible gap | `row.dmb()` | Pushes what follows to the end of the row. A label with weight does not stretch a bar; a flexible gap does. |
| Remove all children | `container.vnG()` | Rows can be rebuilt at run time (e.g. a modifier's amounts). |
| Show / hide | `widget.t_(boolean)` | A hidden widget takes no space. |
| Padding | `doR.sxw(widget, a, b, c, d)`: four sides in layout units | WigTable's rows use `8, 8, 6, 0` (8 each side, 6 above). |
| Background colour | `container.cyM(egT)`; `egT.sxw("name", new iK(r, g, b))` | |
| Fixed width / height | `widget.a_(new SAo(units))` / text field `PDZ(new SAo(units))` | Buttons in a row share out the whole width unless they get a width. |
| A panel's opening height | `wigtable/.../bitwig/PanelHeight.java` | The lower panel's height is the saved position of the top/bottom splitter above it (`aly`, `sxw(viewSettings)` → `umn`), read by its mode `BEU()` (`dXp`): `sxw`/`PDZ` = first/second side's size in layout units, `oUy`/`upb` = first/second side's share. Seen live (macOS 6.1.10, Single Large Monitor, 2026-12-14): the lower panel's divider is `upb` (SECOND_PROPORTION), 0.333 by default. |

## Controls

| Role | macOS 6.1.10 | Where we use it |
|---|---|---|
| Label | `dwm.nRx(text)`, or `dwm.gou(text)` (the style WigTable uses for its name and link pill); change with `beK(text)` | Labels take no colour of ours. |
| Push button | `dBm.sxw(label, Runnable)` | `EditorView.button` (logs exceptions instead of throwing into Bitwig's loop) |
| Toggle bound to a boolean | `dBp.sxw(BcP)`, label `FUU(text)` | `EditorView.toggle`, `segment` for a segmented control |
| Checkbox | `dAK.sxw(label, BcP)` | |
| Text field | `eef.sxw(new eeF(cGB))` | Multi-line and takes any height: give it a height. `fieldBox` draws a frame around it. |
| Dropdown | `dDf.sxw(value, options)` over our own value | `Dropdown.java` (no framework offers one in a panel) |
| Value control | our own painted widget | `Amount.java` |

## Painting your own widget

`WaveCanvas`, `Amount`, `Caption`, `ApplyButton`, `FrameStrip` and `Table3D` all subclass `dXX` and paint
themselves. Read `WaveCanvas` for the full pattern:

- Size: `vN()` × `COd()` pixels. Convert layout units to pixels with `Cwy(units)` for every size, so the widget
  follows Panel Scale and HiDPI.
- Rectangles: the `rect` helper. Paths: save `Dmn()`, colour `oUy(iK)`, width `FUU(px)`, new path `Ac()`, move
  `PDZ(x, y)`, line `sxw(x, y)`, stroke `dKC()`, restore `Jib()`.
- Text: `Ink.font(widget)`, `Ink.text(...)`, `Ink.width`, `Ink.ascent` (Bitwig's own font, so it scales).
- Mouse: see `WaveCanvas`'s gesture class. Act on press, not on hover (Bitwig asks while hovering); compute drag
  points from the press point plus the event's movement; time double-clicks yourself (the click count is stale).
- Keys: `EditorKeys`; take focus on click and take it back for a moment, since Bitwig's own click handling takes it.

## Checklist before the first live test

- [ ] The widest row adds up to 1,000 units or less, the fixed rows to about 300 or less.
- [ ] Every text that varies is cut to a fixed length.
- [ ] No text covers what the user edits.
- [ ] A new, empty or default state shows no warning (WigTable's filter warning fired on every new table).
- [ ] `sh tools/check-offline.sh <mod-id> --install` ends in `CHECK_OFFLINE_OK`.
- [ ] Ask for one specific test and a screenshot (laptop and large monitor if layout changed).
