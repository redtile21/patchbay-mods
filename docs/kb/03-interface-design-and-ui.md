# 03 — Interface Design (Native Devices, SkSL Shaders & Custom Mod UIs)

Great Bitwig devices and mods **look native**. Use Bitwig's own widgets (knobs, choosers, toggles, Inspector rows) wherever possible, reserve custom rendering for displays/meters/curves, and keep one consistent palette, font, and layout grammar across a device family.

---

## 1. Native Device Panel Layout (`.bwdevice`, `.bwmodulator`, `.bwmodule`)

### Coordinate System & Sizing
- **Standard Device Face:** Fixed height of **53 grid units**. `1 grid unit = 4 interface pixels`.
- **Modulators:** Main face is **17 × 17** grid units (can add an expanded panel like Bitwig's native LFO, as in Polarity's *Key Quantizer*).
- **Grid Modules:** Keep Inspector controls inside a fixed panel **≤ 39 grid units wide**; module sort order must be in **−9 to +9**.
- **SVG Images in Panel Items:** 1 SVG unit = 1 interface pixel regardless of the SVG's declared width/height — author SVG coordinates at **4 SVG units per grid unit**.
- **Framing:** Keep frames close to the panel edge (**0.3–0.8 grid units** inset). Wide margins immediately look "non-Bitwig."
- **Panel List Order:** The first entry in the device's `panels` list is the device face; subsequent entries are popups or the `maximized_panel`.

### Native Widgets & Styling Reference
- **Panel Colour Enum:** `0` red, `1` orange, `2` yellow, `3` green, `4` blue, `5` purple, `6` white, `7` black, `8` light grey, `9` lime, `10` mint, `11` turquoise, `12` dark grey, `13` grey.
- **Chooser (Dropdown) Styles:** `0` button (centred text), `1` display, `2` value field, `4` flat, `5` underline, `6` stepper, `7` plain.
- **Toggles Over Dropdowns:** Prefer boolean toggles over Off/On dropdowns. For **native icon toggles**, use a `boolean_parameter` with a toggle button item:
  - icon name = bare filename from Bitwig's `icons/device` resources (no folder prefix),
  - label style `1` (icon only), style `2` (borderless), and an "on" colour (grey when off).
  - Titled toggles on Grid modules must have visible text or an actual icon.
- **No Invisible Clickable Buttons:** No Bitwig button style draws nothing, and a hidden button takes no clicks. (Workaround used by `bo3k`: place reset buttons directly behind dark readout boxes that cover them.)
- **Keep Opaque Artwork Off Knobs:** Give knobs and shader drawings separate grid rectangles, or ensure transparent hit-pass-through so drags aren't blocked.

### Reactive Panel Expressions
- Panel expressions can show/hide controls based on parameter values.
- **Non-negative literal rule:** Literals must be non-negative — shift negative ranges (e.g., `GAIN+24` instead of `GAIN >= -24`).
- **Indexed parameters:** In reactive panel expressions, an indexed parameter like `GRID` evaluates directly as an integer (`GRID == 1`), **not** `GRID.value` (Ramona actions use `.value`; reactive panel expressions do not — `PANEL021` catches this).
- **Popup panels ignore expression-bound visibility:** Popups cannot dynamically swap controls by mode.

### Native Device Features You Can Enable
- **Header Expanded-View Icon:** Give device contents a `maximized_panel` reference to a second panel and set `is_allowed_to_show_maximized_panel`. A companion mod can also hook the click to open its own custom window.
- **Working Native Display Items:**
  - **Spectrum analyser** item (works reliably; if it looks too quiet, feed it a boosted tap outport, e.g. +34 dB as in *EB EQ*).
  - **Scope observer** item fed by a scope observer component (scrolling ~6 s time plot).
  - *(Caution: in Patchbay device tests, native sonogram and lightweight oscilloscope items stayed blank.)*
- **F1 Help (All 3 Requirements Mandatory):**
  1. Every documented control needs a string `help_id` (Bitwig looks up `<help_id>.title` and `<help_id>.desc` — answered by a companion mod, `framework-device-help` sidecar `*.help.properties`, or `resources/<module>/resources.properties` for Grid modules).
  2. Every documented control needs a non-zero `help_location` (`0` = none/hidden, `1` = left, `2` = right, `3` = top, `4` = bottom). Place callouts on the side of the panel where the control sits.
  3. Controls must sit inside a **section** (a group item with a non-empty `help_id` below the panel root). Plain knobs aren't help items; Bitwig attaches them to their nearest section.
  - *UX tip:* For repeated controls (6 slots, 4 EQ bands), document one representative control and note that it applies to all of them.
- **Remote Control Pages:** Live in **presets**, not `.bwdevice` files. A new device without a preset gets them from a `Default.bwremotecontrols` file, which a mod can supply (`eb-strip-console/gen_remote_pages.py`).

---

## 2. SkSL Display Shaders

SkSL shaders draw custom meters, transfer curves, response graphs, goniometers, and live value readouts inside Bitwig's drawing components.

### Data Flow & Packing
- A display shader reads **only** the three `f32<4>` audio outputs of its Nitro unit (`audioLow`, `audioMedium`, `audioHigh`). Leave unused drawing inputs unconnected.
- **Never feed a scalar** to a drawing input — it requires a 4-lane vector (`f32<4>`), or it can crash the engine (`ABI035` catches this).
- **Bit-packing multiple values into one float32 lane:** Pack integers as exact fractions divided by `2^24` (exact in IEEE-754 float32), e.g., `((a*64 + b)*64 + c)*64 + d`, then unpack in SkSL.
- **Reusing one shader across multiple panel items:** One drawing atom can feed both a wide display and a tall label strip — branch inside SkSL on `iResolution.x / iResolution.y` (aspect ratio).

### Rendering & Visual Craft
- **Fixed Design Coordinates:** Map `fragCoord / iResolution.xy` into fixed design coordinates (e.g., 4 px per grid unit) so artwork scales cleanly across HiDPI and Bitwig UI zoom levels.
- **Transparent Overlays:** Use premultiplied alpha with a transparent background to layer an SkSL response curve directly over a native Bitwig spectrum analyser.
- **Avoid Adjacent Translucent Seams:** Four translucent shader faces placed side-by-side overlap by 1 px when Bitwig rounds edges, creating dark vertical lines. Put the background/grid in **one** full-width drawing underneath, and draw only opaque/additive bars in the foreground drawings (`bo3k`'s *bo Spectrum* lesson).
- **Theme-Aware Greys:** SkSL shaders cannot query Bitwig's active theme. Draw greys as semi-transparent black or white over Bitwig's native background so the panel automatically adapts to light/dark themes (`bo3k`'s `theme_greys.py` pattern).
- **Shared Palette & Code Injection:** Maintain one linear-RGB palette (see `channel-strip/PALETTE.md`) and inject shared helpers (frames, meters, stroke font) at build time via markers like `// @frame`.
- **Stroke Fonts:** Draw text as line-segment glyphs and test **every character you render** — a missing glyph silently drops the letter (e.g., `"KHZ"` rendering as `"KH"`).
- **Offline Shader Preview:** Always compile and render shaders to PNG offline with `skia-python` (`skia.RuntimeEffect.MakeForShader` + `skia.RuntimeShaderBuilder`, prepending `uniform float3 iResolution;`) and visually inspect the PNG before building the `.bwdevice`.

---

## 3. Custom Mod Interfaces (Patchbay Frameworks & Native Windows)

### A. Inspector Blocks (`bml.inspector`)
- Use `bml.inspector.Rows` (`Rows.column`, `Rows.number`, `Rows.steps`, `Rows.choice`, `Rows.button`, `Rows.text`, `Rows.when`, `Rows.onUserChange`) so you need **zero** obfuscated Bitwig widget names for standard forms.
- **Delayed Project Resolution:** The Inspector builds blocks before attaching them to a window, so the active project may be null during initial `content(...)`. Populate asynchronously once shown (retry for a few UI frames) and refresh on field/undo changes.
- **Extending `Rows` (Polarity's `Ui.java` pattern):** When you need a dynamic-label button, two side-by-side buttons, or a directly clickable list, mix native Bitwig widgets into `Rows.column` and run custom updaters before `Rows.refresh(context)`.

### B. Panels (`bml.panels`) & Settings (`bml.preferences`)
- **Panels:** Register views with `panels.view(id, title).icon(resId).content(...)` to get a bottom-bar button, Show action, and 75–200% scaling automatically. Icons for Panels are **19 × 19** SVGs (action icons are **21 × 21** SVGs, black on transparent, tinted by Bitwig).
- **Settings:** Follow the community convention of placing mod settings on the shared `"mods"` page (`preferences.page("mods", "Mods")`) under a section titled with your mod's name (minus the category prefix). Remember: the Settings framework stores nothing — persist values with `MOD.settings()`.
- **Notifications (`bml.notifications`):** Use `Notifications.toast("My Mod: message")` for click replies, `Notifications.task(...)` for >300 ms jobs (always call `task.finish()`), and `Notifications.message(...)` for persistent outcomes/errors.

### C. Resizable Native Mod Windows & Dialogs (Battle-Tested Pitfalls)
From *EB Strip Console* and Polarity's *Multi Bus EQ*:
1. **Disambiguate Dialog Content Overloads:** In Bitwig's dialog class (6.1.4 `dtX`), `IwV(dve)` attaches dialog content, while `IwV(dWb)` creates a Hide button inside the box — passing a layout box without casting to `(dve)` produces an **empty window**. Always cast explicitly: `dialog.IwV((dve) root)`.
2. **Container Choice for Hit-Testing:** For manually positioned stacks of native panels, subclass a generic container (`dWc`), **not** a row/column (`dWb`) with overridden layout. `dWb`'s mouse hit-testing reads a sorted child cache populated only by its own layout; skipping it leaves visible controls unclickable.
3. **HiDPI Pixel Bounds:** Native widget bounds use **device pixels** (`Sxo()`, `yiX()`), not logical units (`pvS()`, `ASH()`). Passing logical getters into child bounds shrinks children on HiDPI displays.
4. **Preventing Clipped Graphs:** Give sidebars explicit fixed widths (e.g., 180 logical units, scrollable vertically) and set flexible graphs' preferred size to their **minimum** so the parent allocates remaining space. Always test at normal, maximized, and restored sizes, checking the rightmost handle and axis label.
5. **Custom Paint on Structural Containers:** Structural `dWc` containers skip their own paint unless `iO_()` returns `true`.
6. **Live Spectrum Overlays & Repaint Cadence:** Offscreen widgets don't keep their FFT readouts active — hold a balanced FFT request while visible and release it on hide/close. Match repaint timer cadence (e.g., 16 ms) with projection cache expiry (15 ms foreground / 30 ms background) so animation doesn't step at 10 Hz.
7. **Window & Project Lifetime (Crash Prevention):** A mod window displaying live device chains **will crash Bitwig** if it outlives the device or project:
   - Run a **100 ms watchdog** while the window is open to close it immediately if the target device leaves its parent chain.
   - Hook the project's **dispose method at `ENTRY`** to close all mod windows *while the document still exists* (closing after dispose crashes).
   - Open dialogs at the **end of the current UI event**, closing any older view first so reopening never requires two clicks.
