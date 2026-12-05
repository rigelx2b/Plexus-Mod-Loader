[English](README.md) | [한국어](README.ko.md)

# custom-system-mod

## What This Module Does
Replaces the `plexus:game_brand` system to change the brand reported by Minecraft to `plexus/example`, and extends the same point with an extension that sees the brand after the replacement (ADR-0056).

## What It Owns
`com.example.plexus.brand.ExampleBrandProvider`, `com.example.plexus.brand.ExampleBrandExtension`, `plexus.mod.json`

## What It Does Not Do
Does not reference Minecraft classes.

## Dependencies
`plexus-system-api`, SLF4J (compileOnly)

## Key Entry Points
`ExampleBrandProvider` (declared in `replacesSystems`, permission `system.provider.replace`). `ExampleBrandExtension` (declared in `extendsSystems` at point `brand`, permission `system.provider.extend`); it logs the brand once per side and returns it unchanged.

## Build and Test
```powershell
.\gradlew.bat :plexus-bootstrap:clientWorldReloadTest
```

Verify the client log `plexus:game_brand reported 'plexus/example' to Minecraft (CLIENT)`. Without a window, `:plexus-bootstrap:worldCreateSaveTest` checks `[custom_system_mod] Brand extension saw 'plexus/example' (DEDICATED_SERVER)`.

## Typical Flow
Plexus Mod Loader reads the replacement declaration from the metadata, verifies that there are no conflicts, and creates the provider, then the extension. When Minecraft asks for its brand, the version adapter's hook gets the replacement's `plexus/example`, the extension sees it and passes it on.

## Known Limitations
Because it is always included in development runs (such as `runClient`), the game brand appears as `plexus/example` during development.
