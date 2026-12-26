# ADR-0032: Injections the host already covers, and calls with a neutral extra argument

- Status: accepted (2026-11-01)
- Extends: [ADR-0030](0030-refuse-fabric-mixins-that-do-not-fit-a-host-patch.md)

## Context

Next to Forge 26.2 and 26.3 clients, several Fabric API modules were refused because of a few injections, and Sodium with them, since it nests `fabric-renderer-api-v1`. In some places Forge had added an argument to the call. In others it called a method of its own instead, or its code already did what the Fabric handler does.

## Decision

- **`HOST_NEUTRAL_ARGUMENT`:** the host calls an overload with one extra argument, such as `ModelData`. The mod's `@Redirect` runs only when that argument has its neutral value (`ModelData.EMPTY`). Otherwise the host's call runs, so data from the host or its mods is not lost.
- **`HOST_COVERS`:** the host's code already does the work of one handler. That handler is taken out before Mixin starts, and the mod's other injections are checked and run as usual. The log names it with `PLEXUS-COMPAT-226`. These rules are never derived automatically: each is written by hand for one handler, after reading both sides, with a comment on what differs.
- **`HostTargetCalls`:** where vanilla calls a method of some object and the host calls a method of the target class instead, a bridge wraps the host's call and gives the handler the object it expects. The handler runs as written.

A general rule that skips injections when the host does something similar was rejected. It would bring back the partly working mods that ADR-0030 ended.

## Consequences

- These Fabric API modules, and Sodium for Fabric, load next to Forge on 26.2 and 26.3 clients.
- Next to Forge, a Fabric renderer API model that picks its sprite by position shows the default sprite in block marker particles and in the in-wall overlay.
- Fabric data generation next to Forge does not create block item models automatically.
- Every `HOST_COVERS` rule must be checked again for a new host version.
