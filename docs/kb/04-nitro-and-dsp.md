# 04 — Nitro Language, DSP Architecture & Audio Engineering

Native Bitwig devices (`.bwdevice`), modulators (`.bwmodulator`), and Grid modules (`.bwmodule`) execute DSP in **Nitro**, Bitwig's JIT-compiled audio DSL, inside a serialized document object graph.

---

## 1. Document Object Graph Rules (`.bwdevice`)

A `.bwdevice` file is a serialized graph of typed objects with class IDs and `name#id` fields. Inspect built artifacts with `bwmodule-parser to-json file.bwdevice` (from `bitwig-devices-blueprint/tools/document_codec`).

- **No Forward References:** An `ObjectRef` must point to an object serialized **earlier** in the file. Forward references fail to load with `"Index N out of bounds"`.
- **Single Ownership:** Every object is owned in exactly one place. Embedding an object twice (e.g., an input proxy both embedded and listed) loads silently but **passes no audio**. Embed once, reference elsewhere.
- **Stable Identity:** Keep the device's **UUID** and every **parameter identifier** (e.g., `GAIN`, `SLOT1_TYPE`) identical across revisions, or saved projects and presets break. When starting a new device, always generate a fresh UUID.
- **Bump Revision Safely:** Bump the device `revision` / `revision_no` on each build so Bitwig and Patchbay Launcher notice updates. **Edit only the revision field** — never do a global find-and-replace on raw typed values like `Byte 3` (which can corrupt unrelated enum fields like knob styles).
- **Standard Audio FX Routing Contract:**
  1. Embedded stereo proxy → delay compensation → Nitro input 0 (root publishes audio proxy then note proxy in that order).
  2. Native decimal/boolean/indexed parameter atoms → Nitro inputs.
  3. Nitro output 0 → root stereo output.
  4. Nitro output 1 → drawing component input 0 (must be `f32<4>`).
- **Finding Unknown Enum Values:** Look up the enum class in `bitwig.jar` with `javap -c -p`; its static initializer lists enum constants in ordinal order (`0, 1, 2, ...`).

### Nitro Format Versions Across Bitwig 6.1.x
| Bitwig Version | Precompiled Nitro Format | Notes |
|---|---|---|
| **6.1.3 – 6.1.4** | Uncompressed Nitro payload | Build with the 6.1.3/6.1.4 profile. |
| **6.1.7+** | Raw DEFLATE compressed Nitro payload | Required on Windows, macOS, and Linux. Analyze the unpacked AST, then embed the compiler's raw-DEFLATE output. |
| **Source-embedded** (`bo3k/bo-bitwig`, `is_code_storage_binary_ast = false`) | Plain Nitro source text | Bitwig compiles on load; one file loads on both 6.1.4 and 6.1.7, at the cost of no offline semantic/LLVM check. |

---

## 2. Nitro Language Traps & Safe Patterns

Bitwig's offline syntax check does **not** catch semantic errors — semantic failures appear **only** in `BitwigStudio.log`, and the device silently passes no audio. (Use `bitwig-devices-blueprint`'s Windows 6.1.3/6.1.7 semantic/LLVM preflight when available.)

### Supported vs. Broken Built-ins
- **Trap (Constant-Fold Only):** `tan`, `tanh`, `sinh`, `cosh`, `asin`, `acos`, `fmod`, `exp10`, `clamp`, and `mix` fail on runtime values with `"Undeclared identifier"` (or are blocked by preflight rule `NITRO020`).
- **Safe Runtime Built-ins:** `sin`, `cos`, `atan`, `exp`, `exp2`, `log`, `log2`, `log10`, `pow`, `sqrt`, `fabs`, `floor`, `ceil`, `round`, `trunc`, `fmin`, `fmax`, `copysign`.
- **Safe Replacements:**
  - `clamp(x, lo, hi)` → `fmin(hi, fmax(lo, x))`
  - `mix(a, b, t)` → `a + (b - a) * t`
  - `tanh(x)` → `e = exp(2.0 * fmin(10.0, fmax(-10.0, x))); (e - 1.0) / (e + 1.0)`
  - `tan(x)` → `sin(x) / cos(x)`
  - Explicit casts: use `.f32` (e.g., `value.f32`) where types differ.

### Declaration & Scoping Traps
- **Port Order Matters:** Always declare **audio inports first** and **value inports last**. Reversing them triggers `"Recursion in semantic analysis"` on load.
- **Avoid Reading Ports Twice / Semantic Recursion:** Compute audio once into a local variable, then fan it out to the audio outport and display outport.
- **Reserved Words:** `range` is reserved in Nitro — name ports `range_db`, etc.
- **Unique Local Names & Flat Blocks:** Avoid bare `{ }` blocks and never reuse a local variable name within the same function.
- **Runtime Arrays:** Explicitly initialize arrays or guarantee write-before-read on every code path.
- **Booleans:** `boolean_parameter` + toggle UI item + `value_inport bool x;` works cleanly.
- **Grid Stereo Audio Jacks (6.1.7):** Carry 4 stereo frames per engine frame — declare `f32<2>[4]` (descriptor width 8) and write **all 8 samples** on every path, including idle.

---

## 3. Core Limits & Scaling Complex DSP

- **Per-Core Port Limits:** Keep each Nitro core at **≤ 30 audio inports** and **≤ 3 audio outports**. Exceeding 3 audio outports crashed Bitwig's code generator; exceeding 30 inports causes silent process stubs or output-pointer faults.
- **Packing Display Data:** Don't burn outports on separate scalars — pack 4 floats into one `f32<4>` outport (`audioLow`), or pack multiple small integers into one float lane via `/ 2^24`.
- **Chaining vs. Container + Units:**
  - Keep **one Nitro core** per simple device when possible (cold multi-core compiler failures can pass a warm retest — always test multi-core graphs in a fresh Bitwig process).
  - For complex multi-stage processors (like a 6-slot channel strip), use a **container device with `nested_device_chain_slot`s** holding small, composable unit devices instead of one giant multi-core monolith. Each slot gets a delay-compensation placeholder so Bitwig reports total latency accurately.

---

## 4. Oversampling, Anti-Aliasing & Nonlinear DSP

- **2× Oversampling with Polyphase IIR Half-Band Filters:** Use HIIR-style allpass pairs (e.g., 8 coefficients, transition 0.04) for cheap, transparent 2× upsampling and downsampling. Generate the unrolled Nitro code from a Python script and verify it bit-for-bit against a Python/NumPy reference.
- **Phase-Align Dry Paths:** Any dry signal blended with an oversampled wet path (Mix knob, or a Delta "what was removed" audition) **must** pass through a matching up/down filter pair, or comb filtering / phase cancellation occurs due to the half-band filter's group delay.
- **DC Blocker:** Always place a DC blocker after any asymmetric waveshaper or bias stage.
- **Avoid Leaky Anti-Aliasing Shortcuts:** "Residual" ADAA tricks can leak an unsaturated, treble-heavy copy of the driven signal at extreme drive while looking fine on non-harmonic-only metrics; textbook ADAA1 is bounded but dulls highs. Always test **peak output level** as well as spectrum at extreme drive (e.g., +36 dB into a 3 kHz sine).
- **Metering & Loudness:** Peak meters need envelope/peak-hold ballistics in DSP (not raw instantaneous samples). For LUFS (ITU-R BS.1770), implement the K-weighting pre-filter + high-pass filter and ~3 s smoothing in Nitro.

---

## 5. Parameter Sync, Automation & Avoiding Undo Spam

- **Keep Persisted Controls & Runtime Buffers Separate:** Verify cold recall after restarting Bitwig without touching any knob — if audio restarts at the default while the knob shows the saved value, your Nitro default or parameter wiring is out of sync.
- **Never Write DSP Readouts to Parameters:** Sending DSP meter values into hidden document parameters triggers ~10 undoable document edits per second (`bo3k`'s *bo LUFS* lesson). Instead, pass live DSP readouts to a companion mod through Bitwig's native oscilloscope / scope-observer outputs, or to a shader through `f32<4>` drawing outputs.
- **Automating Nested Units Through a Container Device (*EB BlackStrip* Pattern):**
  - Mirroring a container macro knob to a nested unit's knob in Java works for mouse drags, but **breaks during playback automation** (writing to the document during playback fights automation and floods Undo).
  - **Solution:** Add a tiny Nitro scaler per slot that outputs `macro_knob - hidden_anchor` to a native `modulation_source_atom` on the container. The companion mod maps that modulation source onto the nested unit's target parameter (depth = parameter span in native units) and keeps the hidden, non-automatable anchor synced to the knob's **stored** value. Result: during playback, automation/modulation reaches the unit in the audio engine with zero document writes, the unit's own knob stays free, and Bitwig displays the live modulation ring.
  - Always sync knobs through **stored** values only — never copy display or modulated values back into the document.

---

## 6. Offline DSP Verification (Before Building)

Write a quick **Python + NumPy** model of every non-trivial DSP algorithm before compiling `.bwdevice`:
1. **Frequency & phase response:** verify filter cutoffs, shelf gains (catches 2× gain errors like +0.75 dB vs +1.5 dB immediately), and dry/wet phase alignment.
2. **Extreme settings:** sweep gain/drive/Q/threshold to min and max; check for NaN, Inf, denormals, and peak blow-ups.
3. **Aliasing:** drive nonlinear stages with high-frequency tones (e.g., 3 kHz, 10 kHz at +36 dB) and inspect both FFT and peak level.
4. **LLVM regression (`preflight.dspTest`):** In `bitwig-devices-blueprint`, wire DSP unit tests directly against emitted LLVM IR when supported.
