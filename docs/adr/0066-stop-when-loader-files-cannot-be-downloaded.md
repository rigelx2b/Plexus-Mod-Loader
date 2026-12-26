# ADR-0066: Stop the launch when loader files cannot be downloaded

- Status: Accepted (2026-12-24)
- Amends: [ADR-0046](0046-fabric-api-provision.md) and [ADR-0048](0048-qsl-and-quilt-config-before-26-1.md) decision 5
- Related: [ADR-0021](0021-forge-on-polyloader.md), [ADR-0026](0026-neoforge-on-poly-mod-loader.md), [ADR-0051](0051-forge-on-neoforge.md)

## Context

Plexus Mod Loader downloads MinecraftForge, NeoForge, Fabric API and Quilted Fabric API to the player's computer. Up to 2.6.1, a failed download only left out the mods that needed the files, and the game started without them. The game drops the blocks and items of missing mods when it saves a world, so one start with a broken connection could damage a world.

## Decision

1. A download that fails, or a file whose hash is not the pinned one, stops the launch. The message names the address and the cause, and asks the player to connect and start again.

   | Files | Code |
   |---|---|
   | MinecraftForge, NeoForge, and the Forge files for Forge on NeoForge | `PLEXUS-COMPAT-233` |
   | Fabric API | `PLEXUS-DISCOVERY-008` |
   | Quilted Fabric API | `PLEXUS-DISCOVERY-009` |

2. The bridges report this case with `DownloadFailedException`. Any other `IOException` while a host is prepared keeps its meaning and leaves the mods out (`PLEXUS-COMPAT-206`, `216`, `229`): for example, no NeoForge release for this Minecraft version, or a patch that does not apply.
3. Files that are already there with the right hash are used without a connection, so a player who has started once can play offline.
4. `PLEXUS-DISCOVERY-005` and `PLEXUS-DISCOVERY-007` are retired, and their numbers are not used again.
5. A world is backed up before it loads without a mod it had last time, whatever the mod's loader. This covers mods that are left out for other reasons.
   - When the backup fails, the world is not opened (`PLEXUS-BACKUP-002`). A new world is not affected.
   - A record of the world's mods that is empty, damaged or unreadable counts as missing mods.
   - Plexus Mod Loader never deletes a backup. The record in a world's folder can be copied, edited or out of date, and acting on a wrong one could delete a player's own backup.
   - `backup-on-mod-change=false` turns these backups off.

## Consequences

- The first launch needs a connection when the mods folder has Forge or NeoForge mods, or Fabric mods without Fabric API. `-Dplexus.fabricApi=off` and `-Dplexus.qsl=off` skip those two downloads.
- Old backups stay until the player deletes them.
- When a world is refused, the game itself has already rewritten `level.dat` and `level.dat_old`, because it does so each time it opens a world.
- MinecraftForge before 26.1 runs its own installer tools, which download Mojang's mappings. A failed download inside those tools is not told apart from other failures of the tools, so it still leaves the Forge mods out.
