package dev.voidmodloader.api.command;

import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/**
 * Registers server commands. VML adds them every time the server builds its command tree (server
 * start and {@code /reload}), on every server kind, including single player.
 *
 * <p><b>When:</b> inside common entrypoints. Registering a name that another mod or the game already
 * uses merges the trees as the game does; VML logs {@code VML-COMMAND-001} when two mods register the
 * same top-level name.
 */
@ApiStability(StabilityLevel.PREVIEW)
public interface CommandRegistrar {

    /**
     * Registers a top-level command. Do not change {@code command} or its children afterwards.
     *
     * @throws IllegalStateException after registration closed ({@code VML-COMMAND-002})
     */
    void register(LiteralCommand command);
}
