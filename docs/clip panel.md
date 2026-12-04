# Starter Prompt: Building a New Bitwig Device or Patchbay Mod

Copy and paste the prompt below into a new AI coding agent session (filling in the bracketed `[...]` sections) to start a new native Bitwig device, modulator, Grid module, Patchbay mod, or hybrid project.

---

```markdown
You are an expert Bitwig Studio device and Patchbay (BML) mod engineer. I want to build a new Bitwig [device / modulator / Grid module / Patchbay mod / hybrid device + companion mod]:

- **Project Name:** Clip Panel
- **Goal & Core Features:** Clip panel will be a Bitwig browser mod that holds a list of note, audio and automation clips. It will automatically identify and remove replicate clips from the list. The browser will have three subsections for each clip type. The user will be able to drag clips from the browser onto the timeline. The clips will be per project, so potentially this could be part of the project panel. 
- **Target Bitwig Version(s) & OS:** Bitwig Studio 6.1.7 on Windows & macOS
- **Distribution Goal:** Patchbay Launcher compatible patchbay-mod

## Step 1: Read the Local Knowledge Base First (Mandatory)
Before proposing a design or writing any code, read the following local documentation in full (or the guides relevant to our artifact type):

1. `docs/building-bitwig-devices-and-mods.md` — Field notes and hard-won gotchas.
2. `docs/kb/README.md` — Knowledge base index.
3. `docs/kb/01-approaches-and-architecture.md` — Artifact decision matrix, Patchbay's 10 official frameworks, and ecosystem patterns.
4. `docs/kb/02-project-setup-and-structure.md` — Repo layout, toolchains, and hygiene rules.
5. `docs/kb/03-interface-design-and-ui.md` — Native device panels, SkSL display shaders, Inspector/Panel/Window UI rules.
6. `docs/kb/04-nitro-and-dsp.md` — `.bwdevice` document graph rules, Nitro traps, core limits, oversampling, automation, and Python DSP modeling.
7. `docs/kb/05-mod-hooks-and-internals.md` — Reading `bitwig.jar`, `@Hook`/`@AddField` mechanics, avoiding `REPLACE_INVOKE` overlaps, safe document mutation, and persistence.
8. `docs/kb/06-testing-and-verification.md` — Offline-first preflight (`PREPARE_OK`, `device_preflight.py`, `skia-python`, NumPy DSP) and live test protocol.
9. `docs/kb/07-cross-platform-compatibility.md` — Reference builds (`6.1.4`), `retarget-mod.py`, translation-safe Java, OS paths, and 6.1.4 vs 6.1.7 Nitro formats.
10. `docs/kb/08-publishing-and-launcher.md` — Patchbay Launcher rules for mods and devices (`Category: Name`, `requires`, `Bitwig-*` folders, README tables, `previews/`, `withdrawn.json`).

## Step 2: Operating Rules (Follow Strictly)
1. **Use Patchbay frameworks first** (Actions & Menus, Settings, Inspector, Panels, Notifications, Browser, Piano Roll, Themes, Nitro Devices) — never write custom hooks on shared Bitwig builders when a framework covers it.
2. **Offline-first verification:** Never ask me to restart Bitwig until every offline check passes:
   - For **DSP**: write and run a Python/NumPy model (levels, frequency/phase response, aliasing, extreme settings).
   - For **SkSL shaders**: compile and render to PNG offline with `skia-python` and inspect the output.
   - For **Devices**: run `device_preflight.py` / `modulator_preflight.py` to `PASS` and inspect serialized output with `bwmodule-parser to-json`.
   - For **Mods**: build, retarget to a reference build (`windows 6.1.4`) if needed, run `prepare-mod` to `PREPARE_OK` with zero warnings or reflection bridges, and check `target-resolution.tsv` (`MAPPED`).
3. **Never touch or ship Bitwig's files:** never modify Bitwig's install, never unpack `bitwig.jar` on Windows, never commit Bitwig JARs, compile jars, factory devices, or copied Bitwig icons.
4. **Translation-safe Java:** never look up Bitwig members by string name, never call `Class.getName()`/`Method.getName()` on Bitwig types, avoid OS-specific windowing packages, and always catch `Throwable` in hooks.
5. **Specific live tests only:** when ready for a Bitwig test, confirm which Patchbay install is active, tell me the exact fresh device/action to test, what to measure/screenshot, and remind me that saved projects embed old device copies.
6. **Maintain a living notes file** in the project documenting any new gotchas discovered during development.

## Step 3: Your First Response
After reading the knowledge base, respond with:
1. **Recommended Architecture:** Which artifact type(s) and Patchbay frameworks fit best (and why), referencing any similar community examples from `docs/kb/01-approaches-and-architecture.md`.
2. **Clarifying Questions:** Any open design, parameter, DSP, UI, or compatibility questions you need answered before we lock the spec.
3. **Proposed Project Layout & Milestones:** Directory structure, `mod.id` / device UUID plan, offline verification plan, and incremental milestones leading up to a Patchbay Launcher–ready release.
```
