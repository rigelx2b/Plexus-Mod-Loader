# ADR-0048: Quilt Standard Libraries (QSL) and Quilt Config for Quilt mods before 26.1

- Status: Accepted (2026-11-08); decision 5 amended by ADR-0066
- Related: [ADR-0019](0019-obfuscated-minecraft-versions.md), [ADR-0027](0027-quilt-mods-on-poly-mod-loader.md), [ADR-0037](0037-translate-intermediary-mods-on-the-players-machine.md), [ADR-0046](0046-fabric-api-provision.md), [ADR-0049](0049-loader-hook-calls.md), [ADR-0066](0066-stop-when-loader-files-cannot-be-downloaded.md)

## Context

Most Quilt mods for Minecraft 1.20.1, 1.20.4 and 1.21.1 need a module of Quilt Standard Libraries (QSL) or Quilted Fabric API (QFAPI). Both come in one download under Apache-2.0. Builds exist for these three versions only; there is none for 1.21.11 or 26.x.

QSL mostly uses Quilt Loader's public API, which the Fabric bridge already had. Four things were missing or wrong:

- QSL's registry module uses `org.quiltmc.loader.api.config.v2.QuiltConfig` and the Quilt Config library (`org.quiltmc:quilt-config`). Other Quilt mods use them directly too.
- `quilt_base` runs the `init` and `server_init` entrypoints itself, from Mixins. The bridge already ran some of the same entrypoints as Fabric initializers (`PLEXUS-COMPAT-311`), so QSL ran into a cast error.
- The translation of intermediary names (ADR-0037) also rewrote Mixin annotation strings that are keys of the mod's reference map, so Mixin no longer found the entry. This affected Fabric mods as well.
- Mixin 0.8.7 infers local variables from stack map frames. The remapped game jar had recomputed frames, so an implicit `@ModifyVariable` of QSL found no candidate and stopped every start.

## Decision

1. **Quilt Config.** The Fabric bridge jar packs `org.quiltmc:quilt-config` 1.3.3 with its license as `LICENSE_quilt-config`, and Quilt Loader's `org/quiltmc/loader/api/config/**` (v1 and v2) with the JSON5 serializer. The bridge has its own `org.quiltmc.loader.impl.config.QuiltConfigImpl`, which saves to `QuiltLoader.getConfigDir()`, adds `config_serializer` entrypoints and reads `loader.defaultConfigExtension` and `loader.globalConfigExtension`. `org.quiltmc.config.` is a shared library package, so every mod sees one copy.

   Quilt Loader's TOML serializer is not packed because it needs NightConfig, a further third-party library. Without `loader.defaultConfigExtension`, config files are therefore `.json5` instead of `.toml`.
2. **`QuiltLoaderImpl#getModsDir()`** returns `<game>/<loader.modsDir>` (default `mods`) and creates the folder if it is missing, as Quilt Loader does.
3. **QSL entrypoints run once.** `QuiltLoader.getEntrypointContainers` leaves out a QSL entrypoint (`init`, `client_init`, `server_init`) that the bridge already runs because its class implements Fabric's initializer (`311`). A class that implements QSL's own initializer is left to QSL. Quilt Loader would stop with a cast error in the first case; Plexus Mod Loader is more lenient.
4. **Mixin names in translated mods.** A string in a Mixin annotation stays as written when it is a key of that Mixin class in the jar's reference maps; the map's values are translated. When the intermediary name in an `@Accessor` or `@Invoker` is used by unrelated classes (`PLEXUS-COMPAT-145`), the member is looked up in the classes the `@Mixin` targets, by field type or method descriptor.
5. **Quilted Fabric API is downloaded when it is needed.** `QuiltedFabricApiProvision` acts when an installed Quilt mod requires a QSL or QFAPI module that no installed or nested jar provides. It downloads the build pinned in `quilted-fabric-api-releases.properties`, checks its SHA-512, keeps it in `.plexus/quilted-fabric-api/` and loads it as a Quilt mod. This runs before the Fabric API download (ADR-0046), because QFAPI also provides `fabric-api`.
   - It is not added next to Forge or NeoForge, when Fabric API is installed (`PLEXUS-COMPAT-117` otherwise), or on a version without a build. `PLEXUS-DISCOVERY-006` reports the download and, when it is not added, the reason.
   - `-Dplexus.qsl` is `auto` by default: on, except in development launches. `on` and `off` force it.
   - A failed download stops the launch with `PLEXUS-DISCOVERY-009` (ADR-0066). The older code `PLEXUS-DISCOVERY-007` is retired.
   - Plexus Mod Loader ships no part of QSL or QFAPI.
6. **The remapped game jar keeps the original stack map frames.** Remapper revision 4 stopped recomputing frames but still made `this` and the parameters live in every frame. That broke other Mixins that read locals. Since revision 5, `MojangJarRemapper` does not change frames at all. `ParameterFrames` in the transformation engine makes `this` and the parameters live only in methods where a rule adds a hook before a return (`InvokeHookBeforeReturn`).
7. **Hooks that can end a method run after Mixin.** Head hooks that may cancel or return a value, and hooks before a return, are applied in the late pass (`ClassTransformExecutor.transformLate`), after the loader bridges' Mixins. Applied earlier, their extra `return` shifted the ordinals that mods such as Apoli inject at.
8. **A nested copy that is the only copy of its own mod ID wins.** When several nested jars provide one ID, `CrossLoaderModResolver` keeps the jar whose own mod ID exists nowhere else. Otherwise a newer `fabric-api-base` nested in another mod replaced `quilted_fabric_api_base`, and all of QFAPI was left out.
9. **Registry freeze in the game test server.** `GameTestMain` freezes pending registries in the way each QFAPI build expects. On 1.20.1 and 1.20.4 it calls only `freeze` and `validate`, because a second `BuiltInRegistries.bootStrap()` would run QSL's `init` entrypoints twice. On 1.21.1 it calls `bootStrap()`, because QFAPI 11.0.0-alpha.3 runs them only from there.

## 2026-12-05 decisions

1. **A mod whose entrypoints use a nested mod that is not loaded is blocked, with `PLEXUS-COMPAT-146`.** Before, such a mod loaded "in part" (`PLEXUS-COMPAT-124`) and then stopped the game in `init` with `NoClassDefFoundError`. Quilt Loader refuses such a set too.
   - The check starts at the mod's entrypoint classes and follows class references through the mod's own classes. Entrypoints that another mod runs count as well; for Quilt mods these are QSL's `init`, `client_init` and `server_init`.
   - The mod is blocked when the check reaches a class that only a nested mod that is not loaded holds. Mods that need the blocked mod are left out in turn.
   - Only nested mods that `124` counts are considered. `124` keeps its meaning for mods whose entrypoints do not reach the missing classes.
   - The check does not know which branches run. A class reached only through a guarded optional integration still counts, so a mod that would have run can be blocked.
   - On a dedicated server, code that can only run on a client does not count: methods that take a client class, and lambda bodies that only such code creates.
   - Only the mod's own nested mods count. A mod that uses another mod's nested copy without declaring it is not covered.

## Consequences

- Quilt mods that need QSL run on 1.20.1, 1.20.4 and 1.21.1, and Quilt mods that use Quilt Config load on every supported version before 26.1.
- The Quilt corpus runs on these three versions keep QSL. Mods left out of them are listed with reasons in `plexus-bootstrap/build.gradle.kts` (`quiltBrokenOnGame`, `quiltBrokenOnServer`, `quiltDataBrokenOnGame`, `quiltBrokenWithQsl`). Many load client classes in a common entrypoint or are built for another Minecraft version.
- `quiltLoaderReference` starts the same jars with the real Quilt Loader, to tell a mod's own failure from a limit of Plexus Mod Loader.

## Limits

- QSL does not run next to Forge or NeoForge. In a trial on 1.20.4, the Mixins of 16 QSL and QFAPI modules did not fit NeoForge's patched classes (`PLEXUS-COMPAT-224`), so QFAPI was left out.
- CristelLib 1.1.2 on 1.20.1 does not work together with QSL. QSL's resource loader Mixin is not applied to `PackResources`, and the start stops with `NoSuchMethodError` for `PackResources.getActivationType`. The likely cause is that CristelLib's Mixin plugin loads the class while Mixin is still preparing its configurations. The real Quilt Loader runs this set.
- Mods that need QSL are left out on 1.21.11 and 26.x (`PLEXUS-COMPAT-114` with `308`), because QSL has no build there.

## Alternatives considered

- **Ship QSL with the installer.** Rejected: the jars are large, and every QSL update would need a loader release.
- **Write the QSL modules again in the bridge.** Rejected: QSL is large and built on Mixins, and it runs as published once the frames match.
