# ADR-0018: Fabric class tweakers as Plexus Mod Loader access widenings

- Status: accepted (2026-10-21)
- Changed later by [ADR-0020](0020-fabric-mixin-and-runtime-fidelity.md); see "Later changes"
- Related: [ADR-0013](0013-transform-order-callsite-access.md) (access widening; point 5 amended here), [ADR-0014](0014-cross-loader-dependencies-and-link-check.md) (link check), [ADR-0015](0015-fabric-nested-jars.md) (nested jars)

## Context
A Fabric mod names a class tweaker (access widener) with `accessWidener` in `fabric.mod.json`. Before this decision the Fabric bridge blocked every such mod with `PLEXUS-COMPAT-102`, although ADR-0013 had already given the transform engine `AccessWidening` with the meaning of Fabric's access widener.

What Fabric Loader 0.19.5 does, checked with `javap` on its jar (`net.fabricmc.loader.impl.lib.classtweaker`):

- **Header.** The first line, split on whitespace, must be exactly three words: `accessWidener v1|v2 <namespace>` or `classTweaker v1|v2 <namespace>` (internal versions 1–4). The header may not carry a comment.
- **Lines.** `#` starts a comment; only in `accessWidener v1` is a commented line trimmed. An empty line is skipped. A line that starts with whitespace is an error. Words are split on `\s+` in v1 and on `[ \t]+` from v2 on.
- **Access lines.** `<access> class <c>`, `<access> method <c> <name> <desc>`, `<access> field <c> <name> <desc>`. The access is `accessible`, `extendable` or `mutable` (any case). From `accessWidener v2` on, any of them may be prefixed `transitive-`. Class names with `.` are errors. Classes and methods cannot be made mutable; fields cannot be made extendable.
- **Other directives.** From `classTweaker v1` on there is `[transitive-]inject-interface <class> <interface>`; from `classTweaker v2` on there is `[transitive-]extend-enum <class> <constant>`.
- **Meaning.**
  - A member made accessible also makes its class accessible; a member made extendable also makes its class extendable.
  - An extendable constructor becomes protected, and calls to it stay `invokespecial`.
  - A mutable static field of an interface stays final.
  - An accessible record class also gets an accessible canonical constructor.
  - Transitive and non-transitive lines apply alike at run time. `transitive-` only matters to Loom when it compiles dependent mods.
- **Namespace.** The file is read with the runtime namespace and refused if its header names another. Without mappings, which is the case for 26.x, the runtime namespace is `official`.

## Decision
1. **Bridges can read files the metadata points to.** `ModLoaderBridge.assess(metadata, side, ModJarContents)` is new. Its default calls the old two-argument method, and the runtime calls the new one with the entries of the same jar. `BridgeAssessment` gets `accessWidenings` (`BridgedAccessWidening`, `INTERNAL`). This vocabulary type keeps `plexus-bridge-api` free of the transform API.
2. **The parser follows Fabric Loader's grammar exactly** (`ClassTweakerFile`), including the version-dependent rules above.
   - It reports every line it refuses, with its line number, in Fabric Loader's wording. Fabric Loader stops at the first error.
   - It is also stricter in one respect: it refuses member names and descriptors that are not valid JVM names. Fabric Loader would keep such a line and never match it, while the transform engine requires valid descriptors.
3. **Translation.** Each access line becomes a widening of the same kind and access.
   - The implied class access is added: accessible for an accessible member, extendable for an extendable member.
   - Widenings of the same target are joined, and each keeps the `file:line` that first asked for it.
   - `transitive-` lines are applied like the others.
4. **What still blocks the mod**, each with its own new code:
   - `PLEXUS-COMPAT-125`: the named file is missing or unreadable, or has lines Fabric Loader would refuse. The finding lists `file:line message` for each.
   - `PLEXUS-COMPAT-126`: the namespace is not `official`. For example, `intermediary` would need mappings that 26.2 does not have, and Fabric Loader refuses such a file too.
   - `PLEXUS-COMPAT-127`: `inject-interface` or `extend-enum`, with the lines. Both change a class's shape (new interfaces, new enum constants) for code that usually also needs Mixin. Both are applied now; see "Later changes".
5. **Targets are checked before the mod loads, in the link check** (`ModLinkVerifier`, ADR-0014). The planner widens only members a class declares itself, so the check requires the exact class and member.
   - A class or member this game does not have blocks the mod (`PLEXUS-COMPAT-128`, blocking, with `file:line`). Its dependents are blocked in turn, as with any other link-check failure. A class outside the game jar also blocks with `128`, because Plexus Mod Loader transforms only game classes.
   - On a dedicated server, widenings of client classes are reported (`PLEXUS-COMPAT-130`, not blocking) and left out. The server has no such classes, just as such lines never apply there under Fabric Loader.
6. **Application.** For loadable mods, `ForeignAccessWidenings` turns the widenings into engine `AccessWidening`s for the running side and game version. It adds the record canonical constructor. The failure policy is `ABORT_STARTUP`: once the link check has passed, a planner rejection would mean the two disagree, and the mod would otherwise fail later with `IllegalAccessError`. The planner joins them with Plexus Mod Loader's and Plexus Mods' widenings (ADR-0013). Fabric mods have no permission model, so `internal.member.access` (required of Plexus Mods) does not apply to them. The class tweaker is their declaration.
7. **ADR-0013 point 5 is amended.**
   - `extendable` on a constructor is allowed. It makes the constructor at least protected and leaves calls to it as `invokespecial`.
   - `mutable` on an interface field leaves it final.
   - Engine revision 3 (cache key).
8. **`PLEXUS-COMPAT-102` is retired.** It meant "declares a class tweaker, which Plexus Mod Loader cannot apply". It is no longer emitted and the number is not reused. `PLEXUS-COMPAT-129` (not blocking) now summarises what a class tweaker widens.

## Tests
- `ClassTweakerFileTest`: the headers, whitespace and comment rules per version, every error with its line, and implied class access.
- `FabricBridgeTest`, `ModLinkVerifierTest` and `ForeignAccessWideningsTest`: the findings, the target check and the resulting widenings.
- `CallSiteAndAccessTest`: an extendable constructor, and an interface field that stays final.
- The `fabricClassTweaker` scenario on the game test server: a mod widens private members of game classes and uses them from its entrypoint.

## Later changes
- `inject-interface` and `extend-enum` lines are applied as Fabric Loader applies them. `PLEXUS-COMPAT-127` is retired.
- A class or member that this game does not have no longer blocks the mod. The line is left out and reported with `PLEXUS-COMPAT-137`. A class outside the game jar still blocks the mod with `PLEXUS-COMPAT-128`.
- On versions before 26.1, class tweakers in the `intermediary` namespace are translated first ([ADR-0037](0037-translate-intermediary-mods-on-the-players-machine.md)).

## Consequences
- Fabric mods and libraries whose class tweaker has only access lines can load.
- Differences from Fabric Loader that remain:
  - Plexus Mod Loader updates only a widened class's own `InnerClasses` entry, not the entries in other classes. The JVM's run-time access checks do not read them; javac and reflection on the outer class do.
  - `invokedynamic` handles (`REF_invokeSpecial`) to a method made extendable are not turned into virtual handles.
