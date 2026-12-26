# ADR-0026: NeoForge mods run by NeoForge's own code

Status: accepted, 2026-10-24. Later changes are included below.

## Context

NeoForge 26.2 patches more than 10,000 vanilla classes. FancyModLoader (FML) 11 finds mods, builds the game layer and starts Mixin in one method, `FMLLoader.create`. Unchanged, its class loader would own the Minecraft classes, so Plexus Mods and the game layer would not share them and Plexus transform rules could not run in a fixed order.

## Decision

- The NeoForge-patched game jar is built on the player's PC from NeoForge's own files. It is not distributed.
- Plexus Mod Loader's game class loader keeps owning the game classes ([ADR-0003](0003-game-class-loader.md)), as with Forge ([ADR-0021](0021-forge-on-polyloader.md)).
- FML's own startup runs. Plexus Mod Loader replaces only a few calls in it, and only when the bytecode has the shape that was checked.
- NeoForge runs by default; `-Dplexus.neoforge=off` turns it off. `neoforge-releases.properties` in `plexus-bridge-forge` names the release for each Minecraft version.
- NeoForge 20.4 and 21.1 use FML on ModLauncher instead: [ADR-0043](0043-neoforge-fml4-on-modlauncher.md).

## Numbered decisions

Code comments cite these numbers. Numbers that are not cited are left out.

- **5.** NeoForge mods were kept out when Fabric mods were present, because one class loader holds one Mixin. Replaced by 30, as was 22, which said the same for Fabric and Quilt.
- **6.** Built-in rules are checked again against the patched jar. Those that do not fit are turned off for that jar and reported.
- **27.** The API of a loader with no mods in the launch is hidden from game and mod code, because libraries use it to detect the loader.
- **29.** The link check does not block a mod that uses a NeoForge class its release lacks; it only warns.
- **30.** With Fabric or Quilt mods present, Fabric's Mixin also serves NeoForge's mods, and FML's Mixin does not start. If FML's Mixin startup does not have the checked shape, NeoForge mods are left out (`PLEXUS-COMPAT-216`).
- **31.** Fabric mods initialise with NeoForge's registries opened again, which are then frozen again. Changed later: servers, like clients, now do this after NeoForge's own registration.
- **32.** If a host patch stops one injection, injections of the same mixin that read the state it sets stop too.
- **33.** An argument the host computes itself is not replaced by a mod's injection.
- **34.** Forge and NeoForge cannot both patch one game, so with Forge mods present NeoForge mods are left out (`PLEXUS-COMPAT-221`). Changed by [ADR-0051](0051-forge-on-neoforge.md): on 26.1 to 26.3, NeoForge hosts the game and Forge mods run in it by default.
- **35.** A jar built for several loaders that FML would refuse runs by its Fabric metadata when Fabric's Mixin is shared.
- **36.** Fabric's `findPath` can find files of a mod the host runs. Its root paths stay empty so resources do not load twice.
- **37.** A mod whose Fabric and host builds spell its ID differently (`cloth-config`, `cloth_config`) runs once, as the host's build (`PLEXUS-COMPAT-139`). That build also meets dependencies on the other when it holds at least half of that build's classes.
- **38.** When Fabric API freezes the built-in registries a second time, tag binding is skipped for registries already frozen.
- **39.** An injection that uses a type only a left-out mixin would have added does not run.
- **40.** On a shared connection, each loader's networking handles the payloads it registered. Fabric API owns shared IDs such as `minecraft:register`.
- **41.** If a patched override newly calls `super`, an injection there skips the receivers it never saw in vanilla (`PLEXUS-COMPAT-222`). Other loaders' payloads also stay in packet bundles that NeoForge filters.
- **42.** If the host and a mod give one game interface conflicting default methods, the host's is used (`PLEXUS-COMPAT-223`).
- **43.** If a mixin target loaded before its configuration was selected, only the mixins into that class are skipped, not the whole configuration (`PLEXUS-COMPAT-220`).
- **44.** On 1.21.11 and 26.x, Plexus Mods' reload listeners are added through NeoForge's reload events.
- **45.** On 26.1 to 26.3, NeoForge's codec lookup also returns the codecs of Plexus channels. Elsewhere the launch stops when a Plexus Mod declares payloads (`PLEXUS-COMPAT-234`).

## Step labels

N0: survey. N2: patched game jar. N3: first start with NeoForge only. N6: real mods on the game test server. N7: client. N9: installed server and launcher profile. N10: the other supported versions, then the 26.1 line.

## Consequences

- NeoForge mods get NeoForge's own patches, events and loading stages.
- A NeoForge release with a different FML shape needs a new check before it can run.
- Work NeoForge does right after registration, such as sorting creative tabs, does not see entries from Fabric mods.
- Decision 41 covers only simple `@Inject` handlers, not `@Redirect` or `@WrapOperation`.
- The check in 45 cannot see synchronised world storage, because mods do not declare it in advance.
