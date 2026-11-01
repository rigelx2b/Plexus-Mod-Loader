[English](README.md) | [한국어](README.ko.md)

# minimal-native-mod

## What This Module Does
The smallest Plexus Mod. It only logs that the common and client entrypoints were called.

## What It Owns
`com.example.plexus.minimal`, `plexus.mod.json`

## What It Does Not Do
Does not add game content (blocks, items, etc.). The corresponding API does not exist yet.

## Dependencies
`plexus-lifecycle-api`, slf4j-api (both compileOnly; provided at runtime by Plexus Mod Loader and Minecraft)

## Key Entrypoints
`MinimalNativeMod` (common), `MinimalNativeModClient` (client)

## Build and Test
```powershell
.\gradlew.bat :plexus-bootstrap:serverBootSmokeTest
```

The smoke test verifies the `Hello from minimal_native_mod 0.1.0 on DEDICATED_SERVER` log.

## Typical Flow
Plexus Mod Loader reads and validates `plexus.mod.json` from the jar, verifies dependencies (`plexus >=1.0.0 <2.0.0`), and then calls the entrypoints.

## Known Limitations
Examples of accessing game objects will be added after Phase 4 (Native API expansion).
