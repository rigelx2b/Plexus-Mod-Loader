[English](README.md) | [한국어](README.ko.md)

# plexus-system-api

## What this module does
Defines the public contracts for replaceable Plexus Mod Loader systems: system IDs, providers, lookups, extensions at system points, optional start and stop callbacks (ADR-0056), and the contracts of the first system, `plexus:game_brand`.

## What it owns
`dev.plexusmodloader.api.system`(`SystemId`, `PlexusSystem`, `SystemProvider`, `SystemContext`, `SystemLookup`, `SystemExtension`, `SystemLifecycle`), `...system.brand.GameBrandSystem`, `...system.brand.GameBrandExtension`

## What it does not do
Does not decide replacements or create implementations (that is `plexus-system-registry`). Does not expose Minecraft types.

## Dependencies
`plexus-runtime-api`(api)

## Key entry points
Mods: Implement `SystemProvider<T>` and declare it in `replacesSystems` in `plexus.mod.json` (with `point` to replace one point). Implement a point's extension contract and declare it in `extendsSystems` to add behaviour without replacing. Lookup is done via `ModContext.systems().get(Contract.class)`.

## Build and test
```powershell
.\gradlew.bat :plexus-system-api:check
```

## Typical flow
Mod declaration → Conflict resolution → Provider creation and validation → Version adapter hook uses the active implementation via `SystemLookup`.

## Known limitations
There is currently only one system, `plexus:game_brand`, with one point (`brand`). Points, dependencies between systems and lifecycle callbacks are exercised by unit tests with test systems until the systems of ADR-0057 and ADR-0059 arrive. There is no safe-mode start with the default yet (ADR-0056 open question).
