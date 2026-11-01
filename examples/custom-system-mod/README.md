[English](README.md) | [한국어](README.ko.md)

# custom-system-mod

## What This Module Does
Replaces the `plexus:game_brand` system to change the brand reported by Minecraft to `plexus/example`.

## What It Owns
`com.example.plexus.brand.ExampleBrandProvider`, `plexus.mod.json`

## What It Does Not Do
Does not reference Minecraft classes.

## Dependencies
`plexus-system-api` (compileOnly)

## Key Entry Points
`ExampleBrandProvider` (declared in `replacesSystems`, permission `system.provider.replace`)

## Build and Test
```powershell
.\gradlew.bat :plexus-bootstrap:clientWorldReloadTest
```

Verify the client log `plexus:game_brand reported 'plexus/example' to Minecraft (CLIENT)`.

## Typical Flow
Plexus Mod Loader reads the replacement declaration from the metadata, verifies that there are no conflicts, and creates the provider. The 26.2 hook then returns `plexus/example` to Minecraft.

## Known Limitations
Because it is always included in development runs (such as `runClient`), the game brand appears as `plexus/example` during development.
