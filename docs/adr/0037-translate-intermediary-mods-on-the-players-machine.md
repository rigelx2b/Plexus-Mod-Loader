# ADR-0037: Translate Fabric intermediary names on the player's machine

- Status: Accepted (2026-11-05)
- Related: [ADR-0014](0014-cross-loader-dependencies-and-link-check.md), [ADR-0015](0015-fabric-nested-jars.md), [ADR-0018](0018-fabric-class-tweakers.md), [ADR-0019](0019-obfuscated-minecraft-versions.md), [ADR-0020](0020-fabric-mixin-and-runtime-fidelity.md), [ADR-0027](0027-quilt-mods-on-poly-mod-loader.md), [ADR-0035](0035-promote-early-minecraft-versions-to-supported.md)

## Context

Plexus Mod Loader runs Minecraft 1.20.1, 1.20.4, 1.21.1 and 1.21.11 on a game jar with Mojang's names (ADR-0019). Fabric mods for these versions use other names. Fabric's build tools remap a mod to FabricMC's *intermediary* names (`net/minecraft/class_1937`, `method_8320`, `field_9`), and Fabric Loader runs the game under those names. Quilt mods built with `net.fabricmc:intermediary` do the same.

Without a translation, only libraries that touch no game class load. The link check leaves out every other mod with `PLEXUS-COMPAT-112`, because the classes it names do not exist.

Intermediary names appear in class files, in the strings of Mixin annotations, in Mixin reference maps, in class tweaker files, and in strings a mod passes to `FabricLoader.getMappingResolver()`.

FabricMC publishes the mappings of each version as `net.fabricmc:intermediary:<minecraft>:v2`, under CC0-1.0.

### Options

- **Translate each mod to Mojang's names on the player's machine** (chosen). The link check, the transform planner, Mixin, class tweakers and the Native API keep one namespace.
- **Run the game under intermediary names.** Rejected for the reasons in ADR-0019. Plexus mods and the transformation rules are written in Mojang's names.
- **Ship translated copies of popular mods.** Rejected. It would redistribute other people's mods, and names from Mojang's mappings with them, which ADR-0019 does not allow.

## Decision

1. **Unit.** A Fabric or Quilt mod jar is translated as a whole into a copy. `IntermediaryTranslations.prepare(Path)` returns the copy, or the jar itself when the game is not obfuscated or the jar has no intermediary names. Nested jars stay as they are inside the copy; each is translated when it is extracted (ADR-0015).
2. **What is rewritten** (`ModJarTranslator`):
   - class files: names in declarations and references, signatures, record components, `invokedynamic`, class values in annotations
   - string constants and annotation strings that hold an intermediary name
   - the reference maps that the jar's Mixin configurations name
   - class tweaker files: the `intermediary` namespace becomes `official`

   Signature files in `META-INF` are left out of the copy, because the bytes they sign have changed.
3. **Name resolution.** Names go from intermediary to obfuscated with FabricMC's file, then to Mojang's names with Mojang's mappings. A member is looked up by owner, name and descriptor, then by name and descriptor alone. If that pair names more than one member, the class hierarchy of the game jar decides (`GameParents`). What cannot be decided stays as written and is reported. A name that Mojang's mappings do not list keeps its obfuscated name, as it does in the remapped game jar.
4. **Mixin conventions** (`SelectorAwareClassRemapper`):
   - A bare selector such as `method = "method_5699"` names one method, but its Mojang name can have several overloads. When the method has one descriptor, the selector is written with that descriptor.
   - `@Accessor` and `@Invoker` without a value take the target from the accessor's own name. That name stays, and the translated target is written as the annotation's `value`.
5. **Inputs.** Mojang's mappings are the file the installer or the build keeps next to the game jar. FabricMC's `intermediary-<version>-v2.jar` is kept in the same folder. If it is missing, it is downloaded once from `https://maven.fabricmc.net` and checked against the SHA-1 published there. `plexus.mojangMappings`, `plexus.intermediaryMappings` and `plexus.intermediaryUrl` override these. Mappings and translated jars never leave the machine.
6. **Cache.** Copies are in `<reportDir>/translated-mods/<minecraft>/` (`.plexus` by default). The key covers the jar's size and modification time, both mapping files and `IntermediaryTranslations.REVISION`. A jar that needs no translation gets a marker, so it is not scanned again.
7. **Findings.**

   | Code | Blocks the mod | Meaning |
   |---|---|---|
   | `PLEXUS-COMPAT-142` | no | the mod runs from a translated copy |
   | `PLEXUS-COMPAT-143` | yes | the mod uses intermediary names and the mappings are not available |
   | `PLEXUS-COMPAT-144` | yes | the translation failed |
   | `PLEXUS-COMPAT-145` | no | some names were left as written |

   `PLEXUS-COMPAT-126` still means a class tweaker in a namespace other than `official`.
8. **Mapping resolver.** On these versions `FabricLoader.getMappingResolver()` and `QuiltLoader.getMappingResolver()` answer for the `intermediary` namespace. The runtime namespace is `official`.
9. **Runtime hook.** The runtime calls `ModLoaderBridge.prepareJar(Path)` for every jar of a loader, nested jars included, before `assess`, and uses the returned jar from then on. By default it returns the same jar. Mod lists and diagnostics name a copy by the jar it stands for.
10. **Lifetime of the name tables.** The combined tables take 33 to 48 MB of heap. They are read only when a copy has to be made or a mod asks the mapping resolver. They are released when all mods are prepared, or 30 seconds after the last use. A launch whose copies all exist does not read them.

## Consequences

- Fabric and Quilt mods for these versions are judged by what they use, not by the names they were built with.
- The first launch with such mods needs the network once, unless the intermediary file is already there. Without it only the mods that need the translation are left out, with `143`.
- Mixin reads local variables from the stack map frames of the game jar. The remapper therefore keeps the frames of the obfuscated jar as they are. The transform engine widens them only in methods that a Plexus rule changes.
- Remaining limits:
  - A name that a mod builds at run time, for example by joining strings, is not translated.
  - A mod that uses a member the game version does not have is still left out by the link check.
  - A Mixin whose target changed between Minecraft versions fails, as it does under Fabric Loader.
