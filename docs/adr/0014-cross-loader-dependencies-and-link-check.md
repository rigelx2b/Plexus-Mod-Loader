# ADR-0014: Dependencies across loaders and a link check before the start

- Status: accepted, 2026-10-21

## Context

Mods of different loaders can depend on each other, and each loader has its own version rules. Metadata alone is not enough to decide: a mod can declare nothing unusual and still call a class or method that does not exist in this run. Such a mod would fail in the middle of a game.

## Decision

- A bridge reports the dependencies of its mods and judges version conditions by its own loader's rules. The runtime then decides across all loaders (`CrossLoaderModResolver`).
- A mod of another loader is loaded only if its required dependencies are met, nothing it `breaks` is present, its ID is unique and it passes the link check. If a mod is blocked, the mods that need it are blocked too, each with the reason.
- A Plexus mod may depend on a mod of another loader. If that mod is blocked, the start stops with `PLEXUS-DEPENDENCY-009`.
- `ModLinkVerifier` reads the class, method and field references of each candidate and compares them with what is present in this run. It blocks missing loader classes (`PLEXUS-COMPAT-111`), missing Minecraft classes or members (`PLEXUS-COMPAT-112`), unreadable classes (`PLEXUS-COMPAT-118`) and missing entrypoint classes (`PLEXUS-COMPAT-119`).
- References to mods that are not installed, or to client classes on a server, are only recorded (`PLEXUS-COMPAT-113`), because optional integrations are common.
- Entrypoints run in dependency order regardless of loader.
- Bad input never throws out of discovery. A broken jar is `PLEXUS-DISCOVERY-003`, and a bridge that fails on a jar blocks that jar with `PLEXUS-COMPAT-002`.

## Consequences

- Mods that cannot run are left out before game code starts, with a reason.
- The check covers references only. It does not follow execution paths and does not see classes found through reflection.
- `PLEXUS-COMPAT-104` is retired and its number is not reused.
