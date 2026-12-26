# ADR-0046: Add Fabric API for Fabric mods on first launch

- Status: Accepted (2026-11-07), amended by [ADR-0047](0047-host-final-method-overrides.md) and [ADR-0066](0066-stop-when-loader-files-cannot-be-downloaded.md)
- Related: [ADR-0021](0021-forge-on-polyloader.md), [ADR-0026](0026-neoforge-on-poly-mod-loader.md), [ADR-0037](0037-translate-intermediary-mods-on-the-players-machine.md), [ADR-0048](0048-qsl-and-quilt-config-before-26-1.md)

## Context

Almost every Fabric mod needs Fabric API, and players often forget to install it. The mods that need it are then left out.

## Decision

1. **Add it during mod discovery.** `FabricApiProvision` runs after the mods folder is scanned. If there are Fabric or Quilt mods, and no jar is or provides `fabric-api`, the loader adds Fabric API as if it were in the mods folder. Quilted Fabric API counts as providing it. A jar that the host loader runs itself does not count as a Fabric mod. The added jar goes through the same checks as any Fabric mod.
2. **One pinned build per Minecraft version.** `fabric-api-releases.properties` in `plexus-runtime-impl` lists the version, the Modrinth address and the SHA-512. It is the build that the real-mod corpus runs on that version.
3. **Download once.** The jar is downloaded from Modrinth, checked against the hash and kept in `<game directory>/.plexus/fabric-api/`. Later launches only check the hash. Plexus Mod Loader ships none of Fabric API's files.
4. **Show it, and stop when it fails.** The early loading window shows the download, and the log has `PLEXUS-DISCOVERY-004` for the download and for the added jar. A failed download or a wrong hash stops the launch with `PLEXUS-DISCOVERY-008` (ADR-0066). Before 3.0.0 the game started without Fabric API and logged `PLEXUS-DISCOVERY-005`, a code that is now retired.
5. **When it is not added:**
   - with `-Dplexus.fabricApi=off`
   - in development launches (mods from `-Dplexus.devModJars`), unless `-Dplexus.fabricApi=on` is set
   - next to NeoForge on 1.20.4 and 1.21.1; this is logged as `PLEXUS-DISCOVERY-004`, and a Fabric API jar in the mods folder is still used

   Forge on 1.20.1 and 1.20.4 was on this list too, until ADR-0047 let Fabric API run there.

### Alternatives considered

- **Download it in the installer.** The installer does not know which mods the player adds later.
- **Bundle the jars in the installer.** The installer would grow by 20 to 30 MB, and every Fabric API update would need a release.
- **Add it only when a mod declares a dependency on it.** Not chosen, because most Fabric mods need it anyway.

## Consequences

- The first launch with Fabric mods needs the network once, unless Fabric API is already there.
- The pinned build can be older than a mod requires. The mod then reports the version it needs, and a Fabric API jar in the mods folder is used instead of the pinned one.
- A new pin needs a release of the loader.
