# ADR-0021: Run Forge mods with Forge's own code

- Status: accepted (2026-12-05; proposed 2026-10-22)
- Related: [ADR-0003](0003-game-class-loader.md), [ADR-0019](0019-obfuscated-minecraft-versions.md), [ADR-0020](0020-fabric-mixin-and-runtime-fidelity.md), [ADR-0024](0024-forge-file-systems-on-system-class-path.md)

## Context

MinecraftForge changes many vanilla classes with binary patches (1394 in Forge 26.2-65.1.5), and the patched game code drives mod loading by calling FML. Imitating FML alone would not give Forge mods the events they expect. FML, its Java language provider and Forge itself also depend on JPMS module layers. ModLauncher, which normally builds those layers, wants to own the game classes, and Plexus Mod Loader needs one class loader to own them for mods of every loader.

## Decision

Plexus Mod Loader runs Forge and FML themselves on a game jar patched on the player's computer. It replaces only ModLauncher, with its own implementation of the parts FML calls.

## Numbered decisions

1. When a Forge mod is loaded, Plexus Mod Loader applies Forge's binary patches to the vanilla jar on the player's computer and uses the result as the game jar. The patches and Forge's libraries come from Forge's Maven. Plexus Mod Loader does not distribute them.
2. The game class loader can define JPMS modules. Minecraft, Forge and the Forge mods are modules of a game layer whose classes this one loader transforms and defines. Plexus mods, Fabric mods and the game layer of Plexus Mod Loader stay in the unnamed module.
3. Plexus Mod Loader implements ModLauncher's service contracts from the public API, without copying its code. FML and Forge run unchanged on top. FML sees only the Forge mods that Plexus Mod Loader found. Access transformers and coremods run in the bridge's class transformation stage.
4. At first, Forge mods were not loaded next to Fabric mods. This no longer applies: see G8.
5. Built-in rules are checked again against the patched jar. A rule that does not fit is turned off for that jar and reported. For an optional rule this is information, not a warning.
6. Where Forge does the work of such a rule in its own code, the host supplies a rule written for that code (`GameHost.transformRules()`). Forge class names stay in `plexus-bridge-forge`. The mod count on the title screen is an example.
7. Injection points that Forge's patch moved are declared together with how they moved (`InjectionPointReplacement.Placement`). The Fabric bridge moves a mixin only after it has checked the patched class, and it does not branch on mod names.
   - `SAME_PLACE`: another call at the same place.
   - `AFTER_TRUE_RESULT`: the patch moved the call into a `boolean` helper that returns true only when it made the call. The handler runs after the helper returns true, so it runs after the vanilla call and not before it.

## Step labels

The work was done in steps. Code, build files and the changelog refer to them as "ADR-0021 G2" and so on.

- **G2:** build the patched game jar from the binary patches in Forge's installer (`ForgePatchSet`, `ForgeBinaryPatch`).
- **G3:** start Forge on Plexus Mod Loader's class loader.
  - **G3a:** the game class loader defines module layers.
  - **G3b:** the implementation of ModLauncher's service contracts (`PlexusModLauncher`).
  - **G3c:** Forge's files are downloaded, checked by SHA-1 and put together (`ForgeInstallation`).
  - **G3d:** a server starts with Forge alone.
- **G4:** FML loads a Forge test mod with its events and a registered item. FML gets only the mods that Plexus Mod Loader found.
- **G5:** access transformers and Forge mods' mixins.
- **G6:** real Forge mods, including the check of the requirements in `mods.toml` before FML loads anything, and jars built for several loaders.
- **G7:** Forge on the client.
- **G8:** Forge mods together with Fabric and Quilt mods in one game. One Mixin serves all of them. This step covers what the shared launch needs: mixins that meet members, calls, locals or enum constructors that the host's patch changed, registries opened while Fabric mods initialize, and a single MixinExtras.
- **G9:** Forge mods in an installed Plexus Mod Loader (launcher profile and dedicated server), with the Java agent of ADR-0024.

## Consequences

- Forge mods run with Forge's own patches, events and loading stages.
- FML can behave differently if the ModLauncher implementation calls services in another order, so a new Forge version has to be checked against it.
- Some Plexus Mod Loader features can be off on a patched jar (decision 5).
- A Fabric mod whose mixins cannot work on the patched classes is not loaded; see [ADR-0030](0030-refuse-fabric-mixins-that-do-not-fit-a-host-patch.md).
- Later records build on this one: [ADR-0026](0026-neoforge-on-poly-mod-loader.md) for NeoForge, [ADR-0038](0038-forge-neoforge-on-obfuscated-versions.md) for versions before 26.1 and [ADR-0051](0051-forge-on-neoforge.md) for Forge mods on NeoForge.
