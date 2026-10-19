package dev.voidmodloader.api.client;

import dev.voidmodloader.api.entity.PlayerView;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;
import dev.voidmodloader.api.world.WorldView;
import java.util.Optional;

/** The client's state during a callback. Valid only during the call, on the client thread. */
@ApiStability(StabilityLevel.PREVIEW)
public interface ClientView {

    /** The local player, when in a world. */
    Optional<PlayerView> player();

    /** The client's copy of the current world, when in one. */
    Optional<WorldView> world();

    /** Shows a message above the hotbar (the action bar). */
    void showActionBar(String text);

    /** Opens {@code screen}, replacing any open screen. */
    void openScreen(ModScreen screen);

    /** Closes the open screen, if any, returning to the game. */
    void closeScreen();

    /** Whether any screen (menu, inventory, chat, mod screen) is open. */
    boolean isScreenOpen();
}
