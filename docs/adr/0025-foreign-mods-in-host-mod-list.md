# ADR-0025: Show other loaders' mods in the host loader's mod list

- Status: accepted (2026-10-23); extended to NeoForge (2026-10-24), to versions before 26.1 (2026-11-09) and with the Sodium addendum (2026-12-05)
- Related: [ADR-0016](0016-fabric-loader-api.md), [ADR-0021](0021-forge-on-polyloader.md), [ADR-0026](0026-neoforge-on-poly-mod-loader.md), [ADR-0043](0043-neoforge-fml4-on-modlauncher.md)

## Context

Mods ask their loader whether another mod is present and choose a code path from the answer. When Forge or NeoForge runs in the same game as Fabric and Plexus mods, each loader knew only its own mods. Physics Mod for Forge, for example, did not see the Fabric build of Sodium in FML's `ModList`, took its vanilla rendering path and drew debris wrongly.

FML's full mod lists also drive mod construction, events, resource packs and scan data, so adding foreign entries to them would make FML try to run those mods.

## Decision

**Host mods, seen by other loaders.** `GameHost.mods()` returns the mods the host runs, nested jars included. They come first in `BridgeLaunchContext.mods` with `runByHost = true`. Fabric Loader's API shows them as containers with an origin but no root paths, because the host already serves their resources and Fabric API would build a second pack from any root path.

**Other mods, seen by the host.** `GameHost.otherMods(...)` passes the Plexus, Fabric and Quilt mods to the host bridge. `ForeignModIndex` finds them by their own ID or by a `provides` ID; an own ID wins over a provided one. The host sees them through its own SPI types. Methods that only FML can answer, such as `getSecureJar` and `getScanResult`, throw `UnsupportedOperationException` with the reason.

**Only two `ModList` queries change.** `getModFileById` asks Plexus only when FML's answer is `null`, and `isLoaded` only when it is `false`, so FML's mods keep their IDs. `ForgeModListPatch` patches a method only if its bytecode has exactly the checked shape. Otherwise the method stays as it is, the game goes on, and the log has `PLEXUS-COMPAT-211` (Forge) or `PLEXUS-COMPAT-218` (NeoForge). There is one shape each for current Forge, Forge before 26.1, current NeoForge, and NeoForge on ModLauncher.

**Plexus mods see everything.** `ModContext.mods()` (`LoadedMods`, `PREVIEW`) lists the mods of all loaders. Loader names are lowercase strings (`plexus`, `fabric`, `minecraftforge`, `neoforge`), so a new loader does not change the API.

**Left unchanged on purpose:**

- `getModFiles`, `getMods`, `size`, the `forEach`/`apply` methods and `getAllScanData`: FML and Forge use them to load mods and resources.
- `getModContainerById`: a container is FML's lifecycle object, and foreign mods do not take part in that lifecycle.
- `LoadingModList.getModFileById`: it returns a concrete FML class that Plexus cannot create. Mods that ask it, often from a mixin plugin, still do not see foreign mods.

## Addendum: Sodium for NeoForge as the FRAPI renderer

With Fabric API's host modules ([ADR-0031](0031-host-modules-for-fabric-api-on-neoforge.md)) next to NeoForge, Sodium for NeoForge did not find `fabric-renderer-api-v1`, and Indigo did not see that Sodium is a renderer. Changing only one side gives no renderer or two, so `NeoForgeSodiumFrapi` changes three things together on 26.2 and 26.3 clients:

- Sodium's `requiredMods` ID `fabric_renderer_api_v1` is accepted as an alias of `fabric-renderer-api-v1`.
- Sodium's entry in the Fabric mod list carries `fabric-renderer-api-v1:contains_renderer`, so Indigo does not register.
- A transform rule passes the result of Sodium's `isModInLoadingList` through a hook that also knows the mods Plexus runs. `LoadingModList` itself does not change.

One check before launch reads Sodium's metadata and bytecode and the transformation plan. If anything does not match, all three stay off and the log gives the reason with `PLEXUS-COMPAT-232`.

## Consequences

- Optional integrations between mods of different loaders can now switch on. An integration that expects the other loader's build of a mod can fail with an error such as `NoClassDefFoundError`.
- A foreign mod answers presence queries only. The host does not construct it or send it lifecycle events.
- A new host version needs its `ModList` bytecode checked again.
