# ADR-0029: Plexus key codes are GLFW values, converted by the game layer

- Status: accepted (2026-10-25)
- Related: [ADR-0010](0010-native-api-game-layer.md), [ADR-0011](0011-multiple-minecraft-versions.md)

## Context

Minecraft 26.3 reads input through SDL instead of GLFW, and the two number keys differently. The ranges overlap: GLFW `A` is 65, which is `F8` as an SDL scancode, so a wrong value gives a wrong key without an error. The constants in `KeyCodes` are compiled into each mod, so changing them would not help mods that are already built.

## Decision

- A Plexus key code is the value of the GLFW key token on every Minecraft version. The values in `KeyCodes` do not change.
- The game layer converts it to the running version's key code. Versions up to 26.2 use the value as it is. The 26.3 layer has a table from GLFW tokens to SDL scancodes (`GameKeyCodes`). It covers all GLFW keyboard tokens, because a mod may pass `GLFW.GLFW_KEY_*` values directly.
- `KeyCodes.UNBOUND` (-1) becomes the version's own "no key" value, which is 0 on 26.3.
- A key the running version does not have starts unbound and logs a warning, `PLEXUS-CLIENT-008`. The game goes on, and the player can choose a key in the controls screen.
- Every API that takes or returns input codes follows the same rule. `MouseButtons` was added later and uses the GLFW button numbers.

## Consequences

- A mod that uses only the Native API gets the same default keys on 26.3 without being rebuilt.
- If a later version changes its key codes again, only that version's game layer needs a new table.
- Keys the player saved in `options.txt` are read by the game and are not affected.
