[English](README.md) | [한국어](README.ko.md)

# Crystal Garden

This is the Plexus Mod created in the web documentation tutorial [Creating Your First Plexus Mod](https://www.plexusmc.net/ko/docs/getting-started/first-mod/). Planting a crystal sprout grows it through 4 stages, and using a fully grown sprout yields crystals.

This folder is a **standalone Gradle project** that is not included in the Plexus Mod Loader repository build. It builds in the exact manner used by mod developers (mod plugin `dev.plexusmodloader.mod`, website Maven repository). It was created with `newPlexusMod`, and its code was populated according to the tutorial.

## Demonstrated Native APIs

| Feature | File |
|---|---|
| Item and block declarations, automatic resource generation via `plexusResources` | `CrystalGardenMod.java`, `build.gradle.kts` |
| Block state properties, per-state shape and brightness, ticking block entity, block behavior | `CrystalSprout.java` |
| Entity data (owner synchronization), world storage (client synchronization) | `CrystalSprout.harvest` |
| Commands, permission nodes | `GardenCommands.java` |
| Connection preparation phase exchange (guidance for clients without the mod) | `CrystalGardenMod.java`, `CrystalGardenClient.java` |
| Block entity rendering, HUD layer, key bindings | `CrystalGardenClient.java` |
| 4 in-game tests | `GardenTests.java` |

## Building and Testing

Plexus Mod Loader is retrieved from the website's Maven repository (`https://www.plexusmc.net/maven/`). To test with this mod after modifying Plexus Mod Loader, publish locally from the Plexus Mod Loader repository and append `-PplexusLocalSdk` to the commands below so Maven Local is checked first.

```powershell
.\gradlew.bat publishToMavenLocal
.\gradlew.bat -p build-logic publishToMavenLocal
```

In this folder:

```powershell
.\gradlew.bat build                                       # Compile + plexus.mod.json validation + resource generation and verification
.\gradlew.bat gameTests "-PplexusTests=crystal_garden:*"    # 4 in-game tests (headless)
.\gradlew.bat worldCreateSaveTest                         # World creation/saving and log verification (headless)
.\gradlew.bat clientWorldReloadTest                       # Open world with client, verify connection check passes (a window opens)
.\gradlew.bat runClient                                   # Try it out manually
```

## Limitations

- Textures and sprout models are borrowed from vanilla amethyst.
- Growth indicators and the HUD are only automatically verified up to the client connecting without errors via `clientWorldReloadTest`. The rendering itself is inspected visually with `runClient`.
