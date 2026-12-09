# port-bitwig-names: move the mods' sources to a new Bitwig build

The mods' Java sources name Bitwig's obfuscated classes and members in the names of the Bitwig on the Mac they're
built on, and those names change with every Bitwig release. When the Mac's Bitwig is updated, `build.sh` no longer
compiles. These two tools rewrite the sources from the old build's names to the new one's, using the remap in
Patchbay's map pack for the new build (`maps/macos-<new>-map1/remap/macos-<old>__macos-<new>.tsv.gz`).

A text search and replace can't do this: `x.beI(...)` becomes `x.sxw(...)` or `x.oUy(...)` depending on what `x` is.
So javac resolves every name first, against a compile jar renamed back to the old names:

1. **StubRenamer.java** makes that jar from the new Bitwig's compile jar (`bml-modkit compile-jar`): every class,
   method and field the remap knows gets its old name; classes only the new build has move to `bitwig/onlynew/`.
   Check it: the unchanged sources must compile against it.
2. **Translate.java** compiles one mod's `src/` against it and rewrites, by symbol: class names (imports, qualified
   and simple), method and field uses, method references, the mod's own methods that override Bitwig's, and the
   strings of `@Hook(method = ..., call = ...)`, including a name-only `call` when every overload gets the same name.
   Comments keep the old names. Any name the remap doesn't know fails the run, and nothing is written.

## Run (Java 25)

```sh
J=$(/usr/libexec/java_home -v 25)/bin/java
PB=~/dev/BML-0.36.0-dev.17-macos
R=$PB/maps/macos-6.1.10-map1/remap/macos-6.1.7__macos-6.1.10.tsv.gz
BW="/Applications/Bitwig Studio.app/Contents/Java"
"$J" -jar $PB/modkit/bml-modkit.jar compile-jar "$BW/bitwig.jar" /tmp/compile-new.jar
"$J" --add-exports java.base/jdk.internal.classfile.components=ALL-UNNAMED tools/port-bitwig-names/StubRenamer.java \
    /tmp/compile-new.jar "$R" /tmp/compile-old.jar
# per mod, with the framework jars its build.json lists:
"$J" tools/port-bitwig-names/Translate.java "$R" "/tmp/compile-old.jar:$BW/libs.jar:$PB/modkit/bml-api.jar:<framework helper.jars>" <mod>/src
```

Then point `HERE_BUILD` in `retarget-mod.py` and the comments in each `build.sh` at the new build, and build.

## How the 6.1.7 → 6.1.10 port was checked (December 2026)

- Every mod's unchanged source compiled against the renamed jar; 2,312 edits in 31 files, then every mod compiled
  against Bitwig 6.1.10 itself.
- Each mod's build, retargeted to Windows 6.1.4, was compared with its released ZIP (built from the same source on
  6.1.7): identical code (`javap -c -p -s -constants`) and identical hooks, targets, fields and opens in
  `mod.json`. The only differences were the names of javac's private lambda methods (`lambda$<enclosing method>$n`,
  where the enclosing method overrides a Bitwig one) and the author already changed on main.
- Patchbay's offline prepare on Bitwig 6.1.10 with every enabled mod: `PREPARE_OK`, every target `MAPPED`, no
  remapper warnings.
