# ADR-0060: One mod list for every loader, and which left-out mods the player is told about

- Status: Accepted (2026-11-28)
- Related: [ADR-0026](0026-neoforge-on-poly-mod-loader.md), [ADR-0030](0030-refuse-fabric-mixins-that-do-not-fit-a-host-patch.md), [ADR-0031](0031-host-modules-for-fabric-api-on-neoforge.md), [ADR-0037](0037-translate-intermediary-mods-on-the-players-machine.md)

## Context

- The Mods screen of Forge or NeoForge shows only the host's mods. Plexus Mod Loader runs Fabric, Quilt and Plexus mods next to them, and no screen listed those.
- Next to NeoForge 21.1, 17 modules bundled in Fabric API are left out on every launch (`PLEXUS-COMPAT-224`). This is expected, since Fabric API itself loads. The title-screen notice still listed all 17, and a mod the player had installed came last.
- The notice showed mod IDs without a code or a reason.
- Fabric mods before 26.1 run from a translated copy (ADR-0037). The copy is not in the mods folder, so a translated mod that failed did not count as installed and was never named.

## Decision

1. **The runtime lists every mod of the launch** (`LaunchedModList`): Plexus mods, the host's mods, and all mods the bridges looked at, bundled ones included. An entry has the ID, name, version, loader, state, the first blocking code, and the mod it is bundled in.
2. **A mod that does not run has one of two states.**
   - `NOT_LOADED`: the player installed it, and it was left out.
   - `LEFT_OUT`: the exclusion is expected. This is a mod bundled in another mod's jar, a mod for the other side (`108`), a mod of which another copy runs (`122`), a mod whose ID a loaded mod has, or a mod the host's own build replaces (`139`).
3. **The notice names only `NOT_LOADED` mods**, at most six, each as `Name version (Loader) - CODE: reason`. A line then says how many more there are and where the full reasons are. When only `LEFT_OUT` mods are missing, there is no notice. The log keeps every line.
4. **The counts on the title and loading screens follow the same rule** and do not count bundled modules.
5. **A copy that a bridge made of an installed jar counts as installed**, so translated mods are named and counted like any other.
6. **The mod list is Plexus Mod Loader's own screen** (`PlexusModListScreen`, in every version's game layer). It shows installed mods that do not run first, with code and reason, then the mods that run with what is bundled in them, then the other expected exclusions. It opens from a "Plexus Mods" button on the title screen and on the host's Mods screen, and from the notice. The button is added from the client tick, not by a transformation rule, because the hosts patch the title screen and their Mods screen is not in the game jar.
7. **The notice fits the window.** Its text wraps, and when it is too high it ends with a line that points to the mod list.

## Alternatives considered

- **Add the mods to the host's Mods screen.** That screen reads the host's own mod containers. Other loaders' mods would need fake containers, which host code and host mods also read.
- **Show one line per container** ("Fabric API: 17 modules"). The player cannot act on it, so it would still be noise on every launch.
- **Decide by code alone.** A bundled module and an installed mod can have the same code. What matters is whether the player installed the jar.

## Consequences

- A player with Fabric API next to NeoForge 21.1 sees a notice only when a mod they installed is missing.
- The reasons in the notice are a short list of kinds (`NotLoadedReasons`), in English and Korean. A code without a kind gets a general sentence. A new kind needs a change there and in both language files.
