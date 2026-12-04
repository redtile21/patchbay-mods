# 05 — Patchbay Mod Hooks, Bytecode Research & Document Safety

When none of Patchbay's 10 frameworks cover what you need, you write Java hooks with the Patchbay Mod Kit (`@Hook`, `@AddField`, `bml.api.Bml`).

---

## 1. Reading `bitwig.jar` Safely

Bitwig's internal classes and members are obfuscated (`dWb`, `HL`) and change on every release and platform.

- **Never extract `bitwig.jar` on Windows:** Obfuscated class names differ only by case (`dWb` vs `DWB`), so Windows' case-insensitive filesystem silently overwrites classes. Always inspect the JAR in place.
- **Signatures:** `javap -p -cp <compile.jar> bitwig.obf.<Class>` (compile jar has all members public, no bodies).
- **Implementation:** `javap -c -p -constants -cp <bitwig.jar> <Class>` (or `com.bitwig.pkg.Class` for packaged classes).
- **Fast Search (`docs/sdk/jarsearch.py` from Patchbay):**
  ```powershell
  python jarsearch.py <bitwig.jar> strings insert_silence --exact
  python jarsearch.py <bitwig.jar> callers <class> <member> [descriptor]
  python jarsearch.py <bitwig.jar> subclasses <class>
  ```
  - In PowerShell, always filter `javap` output with `Select-String -CaseSensitive`.
  - **Best Entry Points:** Action IDs (`insert_silence`), saved field names, controller API strings, icon filenames (`record_arm.svg`), and Settings preference IDs.
  - **Lambdas:** `invokedynamic` indices map to `lambda$...` methods listed under `BootstrapMethods` in `javap -v -p`.
- **Compare With a Native Feature:** When something doesn't behave as expected (e.g., F1 help, device insertion), log what Bitwig passes for a native device vs. yours and diff them.
- **Comment Every Bitwig Name:** Put a plain-English comment on every obfuscated import, field, and method call describing what it does (never put another Bitwig version's obfuscated name in the comment).

---

## 2. Hook Mechanics (`bml.api`)

All `@Hook` methods in a mod must live in **one** public class (the manifest's `helper.class`). Providers for frameworks live in separate classes in the same `helper.jar`.

| `At` Mode | When It Runs | Parameters | Return |
|---|---|---|---|
| `ENTRY` | Before first instruction | `@This`, `@Arg(n)` (primitives OK) | `void` |
| `BEFORE_RETURN` | Before final return (`allReturns = true` for all returns) | `@This`, `@Arg(n)` (**objects only**) | `void` |
| `WRAP_RETURN` | On return value (`allReturns = true` for all returns) | `@Return` first | Replacement return value |
| `REPLACE_CALL` | Replaces one call (`callOwner`, `call`, `occurrence`) | Receiver (if non-static) + call args (unannotated) | Call's return type |
| `OVERRIDE_AFTER_SUPER` | Adds override: `super` then hook | `@This`, `@Arg(n)` | `void` |
| `OVERRIDE_BEFORE_SUPER` | Adds override: hook then `super` | `@This`, `@Arg(n)` | `void` |
| `OVERRIDE_INSTEAD` | Adds override: hook only (use `findSpecial` if falling back to `super`) | `@This`, `@Arg(n)` | Exact overridden type |

### Critical Hook Pitfalls
1. **Prove a Hook Runs First:** Offline `PREPARE_OK` only proves bytecode validity, not that Bitwig executes that path. Ship a 1-line `AtomicBoolean` probe (`if (SEEN.compareAndSet(false, true)) MOD.log("reached");`) before building logic on a new hook.
2. **`Bad local variable type` (`DEEP_VERIFY_FAIL`):**
   - `WRAP_RETURN` must take **only** `@Return` (unless `allReturns = true`), because Bitwig's code may have overwritten `@This`/`@Arg` local slots before returning.
   - The **same failure** happens with `BEFORE_RETURN` on long methods where javac reused parameter slots!
   - **Fix:** Capture arguments in an `ENTRY` hook (stored in a `ThreadLocal` or UI-thread static field), or use `REPLACE_CALL` on calls inside the method where live values are directly on the stack.
3. **Avoid `Unsafe REPLACE_INVOKE overlap`:** Two mods **cannot** `REPLACE_CALL` the exact same virtual call.
   - *Real-world example:* Both *Arrangements* and Polarity's *Multi Bus EQ* initially hooked Bitwig's shared string field descriptor (`dgs`/`dfg`), colliding with *Lock States*. Both fixed it by hooking the **owning schema's** fallback/dispatch calls one level up instead.
   - Always test offline preparation alongside popular mods that extend document schemas.
4. **Always Catch `Throwable`, Never Just `RuntimeException`:**
   - Bitwig's compile stubs strip `throws` clauses, so `javac` won't warn you about checked exceptions like Bitwig's `SerializationException`. Catch `Throwable` (rethrow `Error` if appropriate), log with a rate cap (`if (n++ < 40)`), and never let exceptions escape into Bitwig's code or startup paths.
5. **Non-Public Members (`opens`):** The mod kit automatically records non-public Bitwig classes/members you access directly into `mod.json`'s `opens` array so BML opens them at load time. Never use `Class.forName` or `getDeclaredMethod("obfName")`!
6. **Non-Custom Actions Pitfall:** Don't construct Bitwig's action class with a human-readable label as its ID — Bitwig looks up `action.<id>.name` and logs localization errors. Use `Framework: Actions and Menus` (or `bml.actions.Clicks` for modifier-clicks).

---

## 3. Adding Instance Fields (`@AddField`)

Use `@AddField` on a `static final VarHandle` in a **separate holder class** (so loading your hook class doesn't eagerly load the Bitwig target class):
- **Naming Rule:** `<mod_id_underscored>$<fieldName>` (e.g., `my_mod$context` for mod `my-mod`). BML rejects any other prefix.
- **Restrictions:** Cannot be added to interfaces, records, enums, or `Serializable` classes.
- **Manifest Pitfall:** Ensure your manifest-building script copies `fields` from `hooks.json` into `mod.json`! If dropped, `PREPARE_OK` still passes, and Bitwig crashes at startup with `NoSuchFieldError`. Verify with `javap -p` on `loader/mod-runtime/deep-verify-replacements.jar`.
- **When to use a `VarHandle` field vs. Weak Map:** Use `@AddField` on hot paint paths or when the stored value references its owner (preventing GC in a weak-key map); otherwise Guava's `new MapMaker().weakKeys().makeMap()` (in `libs.jar`) touches zero Bitwig classes.

---

## 4. Safe Document Mutation & Undo

- **Always Wrap Edits in a Change Set:** Acquire a change set from the document root and **close it in `finally`**. An exception inside an unclosed change set leaves Undo half-open and crashes Bitwig later.
- **Use Bitwig's Own High-Level Methods:** Deleting a device through the chain's own delete method removes it from saved state; a low-level list remove only hides it until reload.
- **Re-Read Live Lists:** Never use a cached index or count for inserts/removals (`IndexOutOfBounds` inside a change set crashes Bitwig; removing a missing device gives index `-1` and crashes the audio engine).
- **Toggle Hooks May Read Old Values:** A hook on a toggle setter may observe the pre-click value — defer reading to Bitwig's "run at end of current UI event" scheduler.
- **Guard Against Feedback Loops & Undo Replay:**
  - Use a `syncing` / `ThreadLocal<Boolean>` flag when syncing two parameters so your own write doesn't re-trigger the hook.
  - Skip parameter listeners while Bitwig's history/Undo replay is active (otherwise Undo mirrors intermediate partner values back and corrupts history).
- **Wait for Object-Manager Attachment on Project Load:** Property deserialization can flush end-of-event tasks *before* the track tree and owned device references exist. Attach restored listeners after native object-manager attachment, and test edits after reopening a project *before* opening your mod's UI.
- **Identify by Stable ID, Never Walk Position:** Match slots/devices/lanes by UUID, `preset_identifier`, or parameter ID — internal runtime object IDs change on reload, and send lanes have empty `atom_name`s (fall back to `short_name` / `preset_identifier` / destination track UUID).

---

## 5. Persisting Custom Data in `.bwproject`

Lessons from *Arranger: Arrangements* and *Lock States*:
1. **Prefer a Custom String Field on a Schema** over a custom list field (a list field requires ~10 `REPLACE_CALL`s plus manual ownership, undo, dispose, and copy logic).
2. **Use Bitwig's Tagged Binary Format, Never Compact Format:** Compact binary serialization omits field IDs and breaks the moment another mod (e.g., *Lock States*) or a Bitwig update adds a field to a serialized class. Tagged format (`base.serial.binary.SJF`) embeds field IDs and types.
3. **Never Deserialize Whole Tracks With Devices From Raw Bytes:** Clips, automation points, tempo, and cue markers survive byte round-trips, but raw-deserialized devices come back without models and crash Bitwig when closing Undo. Use Bitwig's own loading path (paste, duplicate, `.bwclip`, or Chain presets) for devices.
4. **Never Edit Derived Timelines:** `arranger_measure_timeline` and `beat_marker_timeline` are derived from the Transport Time Signature lane; editing them freezes Bitwig.
5. **Protect Data When the Mod Is Off:** If a user opens and saves a project without your mod enabled, Bitwig drops unknown mod fields permanently. Write an atomic sidecar backup (`.tmp` → rename) next to `.bwproject` on every save, add a project-comment marker, and offer an explicit **Restore from Backup** action.
6. **Copy Hidden Sample References on Save As:** Files referenced only inside hidden/parked mod data are invisible to Bitwig's Save As and Collect and Save. On Save As, wait until the project's new folder is created, then copy referenced samples yourself (supporting both POSIX `/` and Windows `C:\` / `\\server\` paths).
