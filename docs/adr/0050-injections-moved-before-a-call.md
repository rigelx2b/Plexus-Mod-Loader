# ADR-0050: Injections moved before a call where the host's patch ends the scope of a captured local

- Status: Accepted (2026-11-12)
- Related: [ADR-0021](0021-forge-on-polyloader.md), [ADR-0032](0032-host-covered-injections-and-neutral-arguments.md), [ADR-0049](0049-loader-hook-calls.md)

## Context

MinecraftForge for 1.20.1 (47.4.28) recompiles `LevelChunk.setBlockEntity(BlockEntity)`. In the recompiled method, the local variable that holds the replaced block entity ends at the `setRemoved()` call. In vanilla it is still there after the call.

Fabric API's `WorldChunkMixin` injects right after that call (`shift = AFTER`) and captures the local with `CAPTURE_FAILEXCEPTION`, to fire its unload event for the replaced block entity. On Forge 1.20.1 the local was gone, so replacing a block entity in place threw an `InjectionError`.

Capturing the local by type, as `HostCapturedLocals` does elsewhere, does not work here. Two variables have the type `BlockEntity`, and the replaced one is not in scope after the call.

## Decision

1. `InjectionPointReplacement.Placement.BEFORE_CALL` moves one named `@Inject` handler from right after a call to right before it. Each rule is written after reading the handler, which must not need the call to have run.
2. `HostCapturedLocals` applies such a rule only when all of these hold. Otherwise the injection stays as it is, and `PLEXUS-COMPAT-212` gives the reason.
   - The handler's single `@At` is an `INVOKE` of exactly that call with `shift = AFTER`.
   - The patched method makes the call exactly once and has a local variable table.
   - The locals at the call are exactly the captured types, and they are no longer there right after it.
3. Applying the rule removes only the shift. The handler and its capture stay as written. The move is reported as `PLEXUS-COMPAT-212`, which does not block the mod.
4. `ForgeInjectionPoints` declares two rules, for the server and the client version of `WorldChunkMixin#onRemoveBlockEntity` in `LevelChunk.setBlockEntity`. They are declared for every Forge version and do nothing where the local is still in scope after the call.

## Alternatives considered

- **Take the injection out.** The mod would run, but no unload event would be fired for a block entity replaced in place.
- **Move such injections automatically.** Rejected: running a handler before a call instead of after it changes the order of effects, so each case has to be read first.

## Consequences

- On Forge 1.20.1 the unload event for a block entity replaced in place comes just before the block entity is marked as removed, not just after. The same Mixin already does this when a block entity is removed.
- Only declared handlers move. If a new host version changes the call or the locals, the rule does not apply and the log says why.
