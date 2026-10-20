package dev.polyloader.api.devtools.gametest;

import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;

/** One in-game test. */
@ApiStability(StabilityLevel.PREVIEW)
@FunctionalInterface
public interface GameTest {

    /**
     * Starts the test on the server thread. The test passes when it calls
     * {@link GameTestContext#succeed()} (now or from a later tick) and fails when an assertion or the
     * code throws.
     */
    void run(GameTestContext context);
}
