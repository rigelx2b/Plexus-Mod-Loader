# ADR-0006: System replacement is declared in metadata and resolved before mods run

- Status: accepted, 2026-10-19. Extended by [ADR-0056](0056-system-contract-extensions.md)

## Context

A mod can replace a whole system of the game or the loader. If mods did this from code, the result would depend on the order in which they start, and a conflict would only show up while the game is running. `ServiceLoader` has the same problem, because its order follows the class path.

## Decision

- A mod declares a replacement in `plexus.mod.json` under `replacesSystems` and needs the capability `system.provider.replace` (`PLEXUS-METADATA-012` without it). There is no API to replace a system at run time.
- `SystemReplacementResolver` settles conflicts before any mod code runs. With no replacement the default is used, with one that one is used. With several, a mod wins only if it sets `override: true` and depends, directly or indirectly, on every other mod that replaces the system. Anything else stops the start with `PLEXUS-SYSTEM-001`.
- `SystemRegistry` checks each provider when it is created. A provider that fails, returns `null`, does not implement the contract or breaks the system's own checks stops the start with `PLEXUS-SYSTEM-003`. There is no silent return to the default.
- The version adapter connects a system to the game through transformation rules and static hooks. Mod code does not refer to Minecraft classes.

## Consequences

- The active systems and their providers are written to the log and to `.plexus/startup-report.json`.
- A new system needs a contract in `plexus-system-api`, a default provider and checks, and hooks in each version adapter.
- ADR-0056 added extensions, several replacement points per system, and an order between systems.
