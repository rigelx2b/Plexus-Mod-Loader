package dev.voidmodloader.api.command;

import dev.voidmodloader.api.entity.PlayerView;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;
import dev.voidmodloader.api.world.BlockPos;
import dev.voidmodloader.api.world.WorldView;
import java.util.Optional;

/** Who or what ran a command: a player, the console, a command block, or a function. */
@ApiStability(StabilityLevel.PREVIEW)
public interface CommandSource {

    /** Display name, for example a player name or {@code Server}. */
    String name();

    /** Sends feedback text to the source. */
    void sendMessage(String text);

    /** Sends an error message (shown in red to players). */
    void sendFailure(String text);

    /** Whether the source has at least permission {@code level} (0–4). */
    boolean hasPermission(int level);

    /** The player who ran the command, if a player did. */
    Optional<PlayerView> player();

    /** The world the command runs in. */
    WorldView world();

    /** The block position the command runs at. */
    BlockPos blockPos();
}
