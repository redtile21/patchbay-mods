---
name: new-patchbay-project
description: Start a new Bitwig project for the redtile21 / Elodea Blackstar collection - a Patchbay (BML) mod, a native Nitro device (.bwdevice, "EB <Name>"), or both. Use when the user says things like "let's make a new Patchbay device that...", "new mod that...", "I want a Bitwig device/mod for...", or "start a new device". Reads the project docs, researches existing solutions, settles names, writes a design for approval, then scaffolds the folder from the closest existing project. Not for changing an existing mod or device.
---

# New Patchbay mod or device

The user has an idea for a new mod or device. Take it from idea to an approved design and a scaffold that builds.
The knowledge is in `~/dev/patchbay-mods/docs/`; this skill is the order to use it in. Where this file and the docs
disagree, the docs win: they are kept up to date.

Repositories: mods and docs in `~/dev/patchbay-mods` (github `redtile21/patchbay-mods`), devices in
`~/dev/Patchbay-devices` (`redtile21/Patchbay-devices`). Work from `~/dev/patchbay-mods` whatever folder the session
started in. This file is the repository's `.claude/skills/new-patchbay-project/SKILL.md`; `~/.claude/skills/` holds a
symlink to it (made by `dotfiles/bootstrap.sh`), so edit it in the repository.

## Steps

Keep the user's task list current with these steps.

### 1. Read (no questions yet)

Read, in this order:
1. `~/dev/patchbay-mods/CLAUDE.md` and `docs/README.md` (the task index).
2. `docs/new-project.md`: the checklist this skill follows.
3. `docs/solved-problems.md` and `docs/contracts.md`.
4. The field notes' "Rules for the agent" and "Design and UX that worked" (`docs/building-bitwig-devices-and-mods.md`).
5. For each part of the idea, the lessons for its area (the task index in `docs/README.md` has the same map):

   | Part | `docs/solved-problems.md` | Field notes section | Also |
   |---|---|---|---|
   | Device wiring, parameters, latency, FX slots | Devices: document, parameters and latency | Device documents | |
   | DSP | Devices: DSP | Nitro DSP (traps, limits, oversampling, reading Bitwig's own DSP) | |
   | Device panel, displays, meters, the look | Devices: panels and displays | Design and UX that worked; SkSL display shaders | |
   | Grid module | Grid modules | Grid modules | |
   | Presets, F1 help | Presets, defaults and help | Device documents (F1 help) | |
   | Mod hooks, project data, windows | Mods: talking to Bitwig | The mod (Java hooks); Check the mod offline | |
   | Mod panel UI | Mods: panel UI | | `docs/bitwig-ui-cheatsheet.md` (size budget) |
   | A mod and a device together | | Mods and devices reach different Bitwig versions | `docs/contracts.md` |
   | Wavetables | Wavetables | | `docs/contracts.md` |

   `docs/kb/` is a dated summary: use it only for background, and trust the files above where they differ.

Then `git -C ~/dev/patchbay-mods fetch` and `git -C ~/dev/Patchbay-devices fetch`: is either checkout behind,
dirty or off `main`? Another session may be working in it (`git worktree list`). Never switch a branch with
uncommitted changes in it: read the current docs with `git show origin/main:docs/<file>` instead, and when you get to
step 6, make your branch in a new worktree (`git worktree add ../<repo>-<branch> -b <branch> origin/main`).

### 2. Classify

From `docs/new-project.md` step 1: device, mod, or both. If the idea fits more than one, say which you'd pick and why,
and ask in the step 4 questions.

### 3. Research

Follow `docs/new-project.md` step 2. Be concrete: for each part of the idea (each control, each piece of UI, each
file format, latency, presets), find the closest existing solution:
- in `docs/solved-problems.md`, and the field-notes gotchas for that area (the table in step 1);
- in our projects (grep `~/dev/patchbay-mods` and `~/dev/Patchbay-devices`);
- in the repositories of `docs/sources.json` and the Launcher's catalog (`gh api`, or a shallow clone into
  `~/dev/_scratch/`). Also check whether someone already published this idea.
- Bitwig's own devices: what does Bitwig call these controls, and how are they laid out?
- Bitwig's own DSP, for every DSP part of a device (filter, saturation, envelope, dynamics, delay, oscillator): read
  the native module that does the same thing with bitwig-nitro-tools (field notes, "Reading Bitwig's own DSP"):
  in `~/dev/_scratch/nitro-corpus-<bitwig version>/`, read `src/<category>/<Module>.nitro` and grep `src/` and
  `atlas/` to find modules by function, port or parameter name. If that folder is missing for the installed Bitwig,
  run `tools/nitro-corpus.py` as the field notes say (it reads only this Mac's own install). Write down the technique (with the module's name) and anything it shows about what Nitro accepts; never
  copy the decompiled text into our files.

Use a subagent (Explore) for wide searches across other people's repositories, so their code doesn't fill this
conversation (if you are a subagent yourself, search directly). Anything genuinely new (no existing solution found)
is a risk: list it as such; the design starts with a probe for it (`docs/new-project.md` step 5). Add what you found
to `docs/solved-problems.md`.

### 4. Ask (one message)

Ask only what you can't decide from the docs, in one `AskUserQuestion` call (up to 4 questions; without that tool,
in one message):
- the name (offer two or three: `EB <Name>` for a device, `Category: Name` and an id for a mod);
- the choices that change the design (device vs mod vs both; which features are in 0.1.0);
- anything the research turned up that the user should know (an existing mod that does this already).

Don't ask about things the docs settle (authors, folders, Bitwig version, build tools, release process).

### 5. Design for approval

Write the design doc in the project's folder (create the folder only; no other files yet):
- mod: `~/dev/patchbay-mods/<mod-id>/NOTES.md`; device: `~/dev/Patchbay-devices/EB <Name>/DESIGN.md`.

It holds: what it does (for the user), the features of 0.1.0 and later, the controls or UI (panels within the size
budget), how it works, **for each part the pattern it copies and where from** (a path, a URL, or the Bitwig module
whose technique it follows) and the gotchas from the docs that apply to it, the look (the EB hardware faceplate or
plain: ask in step 4 if it isn't clear), the Bitwig versions it serves (devices: one build per version; a companion
mod runs on all of them), the parameter identifiers another project will read, the risks (what is new, untested), contracts with other projects, and milestones (the smallest thing that loads in Bitwig first; one live
test each, with what to try and what to screenshot; probes for the risks first).

Show the user a short summary with the doc's path and ask for approval. **Stop here until they approve.**

### 6. Scaffold

After approval, follow `docs/new-project.md` step 4 for the kind of project:
- create the branch (`<mod-id>-0.1.0` in patchbay-mods, `eb-<name>` in Patchbay-devices) from an up-to-date `main`;
- copy the closest template project's files as the checklist lists them, then rename ids, names, packages, UUIDs
  (a fresh UUID for a device: `python3 -c "import uuid; print(uuid.uuid4())"`);
- the first build: a mod with one action that logs (`sh tools/check-offline.sh <mod-id>` → `CHECK_OFFLINE_OK`); a
  device with its parameters and an empty panel, and `ref.py` / `test_dsp.py` started (`build.sh` → `BUILD_OK`).

Don't commit unless the user asks. Report what was created, the check results, and the first milestone.

### 7. Keep the docs current

Anything this project teaches that another could hit goes into `docs/` as the project goes, in the file
`docs/RELEASING.md` ("Lessons") names for its kind: solved problems, gotchas, agent habits, layout and look, contracts,
new-project steps, release steps. If this checklist or `docs/new-project.md` was wrong or missing a step, fix it in the same
branch and say so.

## Never

- Invent a pattern when the research found a working one. If you deviate from a found pattern, say why in the design.
- Write Nitro before the DSP works in `ref.py`, or ask for a Bitwig test before the offline checks pass.
- Design DSP without first reading how Bitwig's own module (and the repositories of `docs/sources.json`) do it.
- Put keys, a decrypted corpus or decompiled Bitwig code in a repository, a release or a post.
- Put a new device in `channel-strip/devices`, or build devices inside the blueprint checkout.
- Write a generator for a Bitwig file format (a preset, saved state) from a guess: decode one the user saved first.
- Rename or remove a parameter another project reads without a fallback (`docs/contracts.md`).
- Commit, push or publish without the user asking.
