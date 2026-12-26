# ADR-0022: `LifecycleEvents.MODS_INITIALIZED`, an event after all mods are initialized

- Status: accepted (2026-10-22)
- Related: [ADR-0014](0014-cross-loader-dependencies-and-link-check.md), [ADR-0020](0020-fabric-mixin-and-runtime-fidelity.md)

## Context

Plexus mods run their entrypoints before Minecraft starts. Fabric mods run theirs later, after Minecraft's bootstrap (ADR-0020). A Plexus mod that depends on a Fabric library can therefore see the library's classes in its entrypoint, but not the values the library sets when it initializes.

## Decision

1. The public event `dev.plexusmodloader.api.event.lifecycle.LifecycleEvents.MODS_INITIALIZED` (`ModsInitializedListener`, `PREVIEW`) fires once per game start on the game's main thread, right after the entrypoints of the other loaders' mods.
   - It fires at the same point when no such mods are installed. If a version adapter has no such point, it fires right after the Plexus entrypoints.
   - A listener that throws is reported with `PLEXUS-EVENT-001` and turned off, as for other events.
2. Plexus entrypoints keep their time and stay the place for declarations. Moving them would change their relation to the registry freeze and break existing mods.
3. The name follows `<Area>Events.<STATE>`, with the state in the past tense because the event reports finished work.

One event per loader was rejected: a Plexus mod would have to know which loaders are installed.

## Consequences

- A Plexus mod that needs an initialized library of another loader registers a listener in its entrypoint and uses the library there.
- This record does not define the order between the event and FML's loading stages.
