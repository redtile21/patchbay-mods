# 08 — Publishing for Patchbay & Patchbay Launcher

[Patchbay Launcher](https://github.com/arius77R/patchbay-launcher) discovers, installs, and updates mods, devices, and themes directly from public GitHub repositories — **only** when the repository follows its strict conventions ([upstream PUBLISHING.md](https://github.com/arius77R/patchbay-launcher/blob/main/docs/PUBLISHING.md)).

This project's own release steps (repositories, names, authors `redtile21` / Elodea Blackstar, Discord post) are in [../RELEASING.md](../RELEASING.md); follow that when cutting a release.

---

## 1. Mods vs. Devices: Different Discovery Paths

| Aspect | Patchbay Mods | Native Devices, Modulators & Grid Modules |
|---|---|---|
| **Artifact source** | ZIP assets attached to **published GitHub Releases** | Individual `.bwdevice`, `.bwmodulator`, `.bwmodule` files on the **default branch** |
| **Catalog metadata** | `<mod-id>/mod.json` at repo root (default branch), matching the ZIP | Filenames + root `README.md` 4-column table + `previews/<name>.png` |
| **Update detection** | Higher semantic `mod.version` for the same `mod.id` | Changed Git blob hash at the file path |
| **GitHub repo topic** | `patchbay-mod` | `patchbay-devices` *(or `patchbay-themes` for `.bte` themes)* |
| **Loading mechanism** | Patchbay loads mod + `requires` dependencies | `Framework: Nitro Devices` scans registered device folders |

> **Critical:** Never attach a devices-only ZIP to a Mods GitHub Release — the Launcher will try to read it as a mod. Publish devices on the default branch of a `patchbay-devices` repo (or keep device files on the default branch alongside mod releases without zipping devices into mod release assets).

---

## 2. Publishing Patchbay Mods

### Mandatory Rules
1. **One cross-platform ZIP per mod:**
   - Filename: `<mod-id>-<version>.zip` (e.g., `arrangements-0.5.1.zip`, `save-new-version-0.2.0-dev.3.zip`).
   - `<version>` must be `MAJOR.MINOR.PATCH` or `MAJOR.MINOR.PATCH-dev.N`.
   - **No OS or extra suffixes** (`-macos`, `-windows`, `-platform` are rejected).
   - Inside the ZIP: **exactly one top-level folder** named `<mod-id>/` containing `mod.json`, `helper.jar`, `README.md`, referenced `images/`, `package/` files, `src/`, `build.json`, `uses.tsv` (recommended), and `SHA256SUMS.txt`.
2. **Matching `<mod-id>/mod.json` at the repository root (default branch):**
   - `mod.id` and `mod.version` in `mod.json` must match the ZIP filename **exactly**.
   - `mod`, `built_against`, and `requires` in the repo's `<mod-id>/mod.json` must match the packaged ZIP's `mod.json`.
   - If a repo has any top-level `<mod-id>/mod.json` folders, any released mod without one is treated as **removed** and hidden.
3. **Exact `Category: Name` format in `mod.name`:**
   Use **exactly** one of the 15 official categories (case-sensitive — e.g., `Devices`, not `Device`):

   | Category | Scope | Category | Scope |
   |---|---|---|---|
   | `Arranger` | Timeline, tracks, track headers | `Inspector` | Inspector panel |
   | `Clip Launcher` | Clips in Clip Launcher | `Transport` | Transport, tempo |
   | `Piano Roll` | Note editing | `Interface` | Panels, notifications, appearance |
   | `Audio Editor` | Audio clip editing | `Commands` | Commands, keyboard shortcuts |
   | `Automation` | Automation lanes/points | `Project` | Project management, export |
   | `Mixer` | Mixer channels/strips | `Framework` | Shared libraries for other mods |
   | `Devices` | Device chain & parameters | `Other` | Anything else |
   | `Browser` | Side/pop-up browser | | |

4. **Declare EVERY dependency in `requires`:**
   - Include frameworks you only use via `registrations` (e.g., Actions and Menus, Settings, Inspector) — the Launcher installs dependencies from `requires` alone.
   - Format: `"requires": [ { "id": "action-menu-composition-framework", "min_version": "0.8.0-dev.1" } ]`.
5. **Unique `mod.id`:** Never republish another author's mod or framework under their `mod.id`.
6. **Published GitHub Release (not a draft):**
   - Attach each `<mod-id>-<version>.zip` as a separate release asset (prereleases work; multi-mod or one-release-per-mod both work).
   - **Never replace a ZIP under the same version** — any manifest or code change requires a bumped version.
   - Note: the Launcher reads up to 500 GitHub Releases (5 pages of 100), newest first; older releases are not seen.
   - **Recommended release description table:**
     ```markdown
     | Mod | Download |
     |---|---|
     | Arranger: Arrangements | `arrangements-0.5.1.zip` |
     ```
7. **README Images:** Must be **PNG, JPEG, or GIF** (no SVG, no external web URLs), referenced by relative path (`images/screenshot.png`), and shipped inside the ZIP. Take screenshots at the exact pixel size you want shown.

---

## 3. Publishing Native Devices, Modulators & Grid Modules

1. **Commit binaries to the default branch**, using lowercase extensions `.bwdevice`, `.bwmodulator`, or `.bwmodule`:
   - Recommended: place builds inside top-level **`Bitwig-<version>/`** folders (e.g., `Bitwig-6.1.3-6.1.4/`, `Bitwig-6.1.7/`).
   - **Build selection rule:** The Launcher reads the first version number in each `Bitwig-*` folder name and selects the newest starting version ≤ the user's Bitwig version. Once any `Bitwig-*` folder exists, files outside `Bitwig-*` folders are ignored — include **every** compatible device in each build folder (gaps are not filled from older folders).
   - Keep filenames and UUIDs stable across updates; bump `revision` / `revision_no` inside the device on each release.
2. **Root `README.md` Catalog Table (Required for Descriptions):**
   - Descriptions and types are parsed **only** from single-line Markdown table rows in the root `README.md` with **at least 4 columns** (`Name | Type | What it does | Panel`), where the first column's link text matches the **exact filename without extension**:
     ```markdown
     | Device | Type | What it does | Panel |
     | --- | --- | --- | --- |
     | [EB Compressor](Bitwig-6.1.7/EB%20Compressor.bwdevice) | Audio FX | Four-mode channel compressor with VCA, Opto, FET and Vari-Mu curves. | [Preview](previews/eb-compressor.png) |
     ```
   - Prose paragraphs or subfolder READMEs do **not** populate Launcher cards.
3. **Preview Images (`previews/`):**
   - Commit PNGs to a top-level `previews/` directory on the default branch.
   - Naming rule: take the artifact filename without extension, **lowercase**, replace **spaces with hyphens**, keep existing punctuation, append `.png`:
     - `EB Compressor.bwdevice` → `previews/eb-compressor.png`
     - `Multiband FX-4.bwdevice` → `previews/multiband-fx-4.png`
   - Scaled down (preserving aspect ratio) to fit within **282 × 280 px** in the Launcher details pane.

---

## 4. Discovery, Withdrawal & Removal

- **Auto-Discovery:** On GitHub, click ⚙ next to **About** and add topic `patchbay-mod`, `patchbay-devices`, or `patchbay-themes` (public, non-archived, non-fork repos appear automatically in Launcher's **Sources → Source list**).
- **Recommended Source List:** Open an issue or PR on [arius77R/bitwig-mods-list](https://github.com/arius77R/bitwig-mods-list) to be marked "recommended."
- **Withdrawing a Broken Mod or Device:** If a release crashes Bitwig or corrupts projects, add `withdrawn.json` at the repository root (the Launcher warns users in red and offers to disable it without deleting):
  ```json
  {
    "mods": [
      { "id": "my-mod", "reason": "Crashes Bitwig 6.1.7 when saving a project." }
    ],
    "devices": [
      { "file": "My Delay.bwdevice", "reason": "Clips output on loud input." }
    ]
  }
  ```
- **Cleanly Removing a Mod:** Simply delete `<mod-id>/` from the default branch; existing users see "removed" and keep their installed copy without updates.

---

## 5. Pre-Release Checklist & Verification

- [ ] **Mods:** `<mod-id>-<version>.zip` has no OS suffix; single top-level `<mod-id>/` folder; includes `src/`, `build.json`, `SHA256SUMS.txt`.
- [ ] **Mods:** `<mod-id>/mod.json` on default branch matches the ZIP's `mod.json` (`mod`, `built_against`, `requires`).
- [ ] **Mods:** `mod.name` uses an exact category from the 15-item list (`Category: Name`); every dependency is in `requires`; `mod.id` is globally unique.
- [ ] **Mods:** Offline `PREPARE_OK` passed (and retargeted to `windows 6.1.4` if built on a newer build); tested via **Mods → Add Mod…** in Patchbay.
- [ ] **Devices:** Every `.bwdevice`/`.bwmodulator`/`.bwmodule` in `Bitwig-*` has a matching 4-column row in root `README.md` and a `previews/<lowercase-hyphenated>.png`.
- [ ] **GitHub:** Release is **published** (not draft), topic `patchbay-mod` / `patchbay-devices` is set, and no Bitwig files are included.
- [ ] **Launcher Check:** Open Patchbay Launcher → **Sources → Mods (or Devices) → + Add** → enter `owner/repository` → **Check** (leave "Which release files" empty) → confirm `"Mods found: N"`, descriptions, previews, and compatibility status.
