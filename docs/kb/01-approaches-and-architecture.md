# 01 — Identifying Approaches & Ecosystem Architecture

Before writing code, decide **what kind of artifact** fits the problem. In the Bitwig + Patchbay ecosystem, choosing the simplest artifact that satisfies the requirement avoids unnecessary bytecode hooks, version fragility, and conflicts with other mods.

## 1. Decision Matrix: What Should You Build?

| Goal | Best Artifact | Loaded By | Needs Java Hooks? |
|---|---|---|---|
| Audio FX, Synth, Note FX, or Utility with custom DSP & SkSL display | **Native Device** (`.bwdevice`) | Framework: Nitro Devices (`custom-device-registrar`) | No |
| Polyphonic or per-device modulation source | **Native Modulator** (`.bwmodulator`) | Framework: Nitro Devices | No |
| Reusable module inside Poly/FX/Note Grid | **Grid Module** (`.bwmodule`) | Framework: Nitro Devices | No |
| Color scheme, custom Bitwig icons/images | **Theme** (`.bte` + optional `overlays/`) | Framework: Themes (`bte-theme-loader`) | No |
| Menu items, shortcuts, Commander actions, Settings, Inspector blocks, custom docked views, notifications | **Framework-only Patchbay Mod** | Patchbay + relevant framework(s) | No (providers only) |
| Altering Bitwig's existing UI, editing behavior, document persistence, or wiring custom devices dynamically | **Patchbay Mod with `@Hook`s** | Patchbay (BML) | Yes |
| Modular container / channel strip / metering panel that combines custom DSP with dynamic UI or device management | **Hybrid: Native Device(s) + Companion Mod** | Nitro Devices + Patchbay Mod | Yes |
| External media / native audio engine DSP (e.g., video playback, custom stretch algorithms) | **Mod + Native Library / Sidecar** | Patchbay Mod + bundled binary | Yes |

### Rule of Thumb: Use Frameworks First
Patchbay ships **10 official frameworks** that patch Bitwig once in a coordinated way. **Never write your own `@Hook` on Bitwig's menu, settings, inspector, panel, browser, or theme builders when a framework covers it** — custom hooks on shared builders collide with other mods and break ordering.

## 2. Patchbay's Ten Official Frameworks

| Framework | Mod ID (`requires` / `consumer`) | Java Package | Purpose |
|---|---|---|---|
| **Actions and Menus** | `action-menu-composition-framework` | `bml.actions` | Register Bitwig actions (shortcuts, Commander), menu items (`Menu.DEVICE`, `Menu.PARAMETER`, `Menu.SELECTION`, `Menu.CLIP_SLOT`, `Menu.BROWSER_ITEM`, `Menu.PLAY`), and modifier-clicks (`Clicks`). |
| **Settings** | `preferences-composition-framework` | `bml.preferences` | Add checkboxes, choices, dropdowns, numbers, sliders (including `.decibels()`) to Bitwig's Settings. Convention: put mod options on the shared `Page("mods", "Mods")` page. |
| **Inspector** | `inspector-composition-framework` | `bml.inspector` | Add blocks to Track, Device, Clip, Note, Module, Modulator, Cue Marker inspectors, rows to the Device block, or observe built blocks (`onBlockBuilt`). Includes `bml.inspector.Rows` helper. |
| **Panels** | `panel-management-framework` | `bml.panels` | Add custom views to Bitwig's layout (with bottom-bar button, Show action, and 75–200% scale), scale Bitwig's own panels, or define layout policies. Needs Actions & Menus + Settings. |
| **Notifications** | `notifications-framework` | `bml.notifications` | Post toasts, notification-centre messages (with action buttons), and cancellable progress tasks from any thread. Also supports watching/styling centre rows and intercepting toasts. |
| **Browser** | `browser-framework` | `bml.browser` | Hide browser parts, add file kinds, add custom side-browser views, search/insert/drag Bitwig library items, and list open project tracks/devices/clips. |
| **Piano Roll** | `piano-roll-framework` | `bml.pianoroll` | Extend note editing and piano roll visuals (note markings, helpers). |
| **Plug-in Panels** | `plugin-panels-framework` | — | Data-driven `.json` plug-in panel definitions in Patchbay's `components/` folder. |
| **Themes** | `bte-theme-loader` | — | Load `.bte` color themes and `overlays/` icon/image replacements with zero code. |
| **Nitro Devices** | `custom-device-registrar` | — | Scan user-selected folders recursively and register `.bwdevice`, `.bwmodulator`, and `.bwmodule` files in Bitwig's browser. |

### Notable Community Utility Frameworks
Before building common plumbing from scratch, check community frameworks in [sources.json](../sources.json):
- `framework-device-help` (`fchorney/sp-bitwig-mods`): lets Nitro devices ship their own F1 help strings via sidecar `*.help.properties` files.
- `framework-device-insert` (`fchorney/sp-bitwig-mods`): allows inserting Nitro devices by UUID programmatically, not only from the browser.
- `audio-analysis-runtime` (`shaboogen-dev/Mods`): shared audio analysis helper for stem separation / key detection / audio-to-MIDI mods.
- `minimal-dark-extension` (`cimmmusic/bitwig-mod-extensions`): drop-in helper so custom mod UIs follow Minimal Dark theme colors.

## 3. Architectural Patterns from Real-World Community Projects

Reviewing the repositories in [sources.json](../sources.json) reveals proven patterns for every category of Bitwig extension:

### A. Standalone Native Devices, Modulators & Grid Modules
- **Audio FX & Utilities:** `polarity/bitwig-devices` (*OTT*, *Halftime*, *Multiband FX-4*, *Normalizer*, *Orbit*, *SHARD*, *Spurlauf*, *Stutter*), `bo3k/bo-bitwig` (*bo Curve*, *bo Safety*, *bo LUFS*, *bo Spectrum*, *bo Scope*), `cimmmusic/bitwig-devices` (*VU Meter*).
- **Instruments & Note Generators:** `polarity/bitwig-devices` (*FILAR* additive synth, *Rivet* mono synth, *Chord Arp*, *Prism*, *Step Sequencer*).
- **Modulators:** `polarity/bitwig-devices` (*Gesture Loop* with 6.1.7 project/preset recall, *Key Quantizer* with polyphonic voice support and expanded panel).
- **Grid Modules:** `polarity/bitwig-devices` (*Audio Buffer*, *Sonogram*, *Vectorscope*).
- **Key lesson:** Keep each device focused and small so it stays within Nitro's per-core port limits (≤30 audio inports, ≤3 audio outports).

### B. Hybrid: Container Device + Unit Devices + Companion Mod
- **EB BlackStrip** (`eb-strip-console` + `channel-strip/`): A 6-slot channel strip container `.bwdevice` with 11 small, composable Nitro unit devices (*EB Gain*, *EB EQ*, *EB Compressor*, *EB Saturation*, *EB Limiter*, etc.). Putting all unit parameters in one monolithic device would exceed Nitro's 30-inport limit and break parameter automation on slot swaps. Instead, each slot holds a `nested_device_chain_slot`, and the companion Java mod handles unit swapping, macro-knob syncing, modulation-source routing for automation, F1 help text lookup, and an expanded multi-unit window.
- **bo Master** (`bo3k/bo-bitwig`): Pins a master-track strip panel (`Framework: Panels`) that reads live metering data from dedicated Nitro devices (*bo LUFS*, *bo Spectrum*, *bo Scope*) via Bitwig's native oscilloscope outputs rather than undo-spamming hidden parameters.
- **Mixer: Device Mini Panels** (`cimmmusic/bitwig-mods`): Renders interactive mini views under mixer devices, including a live mini needle meter when the companion *VU Meter* Nitro device is installed.

### C. Workflow, Editor & Project Mods
- **Actions & Menus / Inspector Mods:** *Save New Version*, *Default Tracks*, *Save Incrementally* (`bo3k`), *Insert Device via Shortcut* (`bo3k`), *Arrow Key Nudge* (`cimmmusic`), *Random Kit* (`cimmmusic`).
- **Project-Persistent Data Mods:** *Arranger: Arrangements* (`arrangements/`), *Lock States* (`polarity/bitwig-mods`), *Multi Bus EQ* (`polarity/bitwig-mods`), *Clip FX* and *Global Groove* (`cimmmusic`). These attach custom string fields to Bitwig document schemas so data saves with `.bwproject` and participates in native Undo/Redo.
- **Custom View / Window Mods:** *Rack View* (`arius77R/bitwig-mods`), *Multi Bus EQ* (`polarity/bitwig-mods`), *Mix Map* (`shaboogen-dev/Mods`), *Global Track View* (`noctaur-dev/noctweaks`).
- **Native Engine / External Tool Mods:** *Video Track* (`noctaur-dev/noctweaks`, bundling `ffmpeg`), *fatyzzz Engine / Stretch* (`fatyzzz/fatyzzz-tools`, bundling native libraries for audio-engine stretch modes), *External Audio Editor* & *Scalpel Stems* (`polarity/bitwig-mods`).
- **Developer / Automation Mods:** *Agent Bridge* (`polarity/bitwig-mods`, local CLI/MCP bridge), *fatyzzz Devtools* (`fatyzzz/fatyzzz-tools`, scripted Bitwig test driver).
