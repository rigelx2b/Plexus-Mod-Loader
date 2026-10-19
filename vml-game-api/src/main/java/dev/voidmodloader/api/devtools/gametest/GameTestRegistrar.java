package dev.voidmodloader.api.devtools.gametest;

import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/**
 * Registers in-game tests that run on Mojang's game test server ({@code net.minecraft.gametest.Main},
 * for example through the {@code vmlScenarios} Gradle tasks). Each test gets a fresh empty area; its
 * ID is {@code <mod id>:<name>}, so {@code --tests <mod id>:*} runs all of a mod's tests. Tests are
 * not offered in normal worlds: their generated data would mark every world as experimental.
 *
 * <p><b>When:</b> inside common entrypoints.
 */
@ApiStability(StabilityLevel.PREVIEW)
public interface GameTestRegistrar {

    /** Registers a required test that must finish within 100 ticks. */
    default void register(String name, GameTest test) {
        register(name, 100, test);
    }

    /**
     * Registers a required test.
     *
     * @param maxTicks ticks before the test fails with a timeout
     * @throws IllegalArgumentException for an invalid or already used name ({@code VML-GAMETEST-001})
     * @throws IllegalStateException after registration closed ({@code VML-GAMETEST-002})
     */
    void register(String name, int maxTicks, GameTest test);
}
