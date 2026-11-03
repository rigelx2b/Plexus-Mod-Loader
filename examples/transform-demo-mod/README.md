[English](README.md) | [한국어](README.ko.md)

# transform-demo-mod

## What this module does
Transforms Minecraft 26.2 through declarations in `plexus.mod.json`.

- `transform_demo_mod:storage_format_name`: Changes the return value of `LevelStorageSource.getName()` from `"Anvil"` to `"Anvil (Plexus Mod Loader transform demo)"`. Works through declarations alone without Java code.
- `transform_demo_mod:tick_start_nanos`: Replaces the first `Util.getNanos()` call in `MinecraftServer.tickServer` with `TickHooks.tickStartNanos()` (`redirect_call`). Because the Plexus Mod Loader built-in rules `plexus:server_tick_events` and `plexus:server_tick_end` hook the start and end of the same method, ordering is declared with `"after": ["plexus:server_tick_end"]`.
- Access widening: Makes `MinecraftServer.tickCount` (a private field) public (`accessWidenings`). Verified and logged via reflection when the hook is first called.

## What it owns
`plexus.mod.json` (two transform rules, one access widening), `TickHooks` (call-redirect hook)

## What it does not do
Does not affect gameplay. The storage format name is a display string. The hook returns the same clock (`System.nanoTime`) as the original.

## Dependencies
SLF4J (`compileOnly`). Declares permissions `internal.bytecode.transform`, `internal.callsite.intercept`, and `internal.member.access`. Because it does not compile against the Minecraft jar, a call without game types in the hook signature (`()J`) was chosen.

## Main entry points
None (only declarative rules and a hook class)

## Build and test
```powershell
.\gradlew.bat :plexus-bootstrap:worldCreateSaveTest
```

Verify the following in the game test server log. Starting from the second run, `from cache` is appended.

- `Transformed net/minecraft/world/level/storage/LevelStorageSource with [transform_demo_mod:storage_format_name]`
- `Transformed net/minecraft/server/MinecraftServer with [plexus:server_brand, plexus:server_tick_events, transform_demo_mod:tick_start_nanos, …, access widening by transform_demo_mod]`
- `[transform_demo_mod] tickServer start time comes from the mod hook; MinecraftServer.tickCount is public: true`

## Representative flow
Metadata validation (permissions, namespace, action, order) → `ModTransformRules` converts them into engine rules and access widenings → Matched against actual bytecode during the planning phase and orders rules for the same method → Applied at class load time, or reused from cache

## Known limitations
- If the target method changes, the rule is disabled (`disable_rule`). Access widening is `skip`.
- The target is locked to Minecraft 26.2. On other versions, it is skipped with `PLEXUS-TRANSFORM-006`.
