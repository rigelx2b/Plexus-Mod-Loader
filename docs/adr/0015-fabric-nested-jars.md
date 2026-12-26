# ADR-0015: Nested jars in Fabric mods

- Status: accepted, 2026-10-21

## Context

Fabric mods ship libraries and submodules as jars inside their own jar, listed under `jars` in `fabric.mod.json`. Fabric Loader treats each nested jar as a mod of its own. It considers a nested jar only if the outer mod is selected, and uses the highest version when there are several copies.

## Decision

- The bridge reports nested jars and the runtime unpacks them (`NestedJarExtractor`) into `.plexus/nested-jars/`, in folders named after a hash of the content. The same jar in two mods is stored once.
- Nested jars are judged like any other mod, up to 8 levels deep. A listed jar that is missing, unreadable or too deep blocks the outer mod (`PLEXUS-COMPAT-123`).
- If the outer mod is not loaded, neither are the mods inside it (`PLEXUS-COMPAT-121`).
- For several mods with one ID the order is: a Plexus mod, then a mod installed directly, then the nested copy with the highest version. The other copies are not loaded (`PLEXUS-COMPAT-122`). Two directly installed mods with the same ID are an error (`PLEXUS-COMPAT-117`).
- If only some of the nested mods load, the outer mod loads with the warning `PLEXUS-COMPAT-124`.

## Consequences

- A blocked submodule is reported on its own, so the reason is exact.
- Loaded nested mods get the same link check and dependency order as other mods ([ADR-0014](0014-cross-loader-dependencies-and-link-check.md)).
- `PLEXUS-COMPAT-103`, which blocked every mod with nested jars, is retired.
