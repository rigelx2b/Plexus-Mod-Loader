package dev.voidmodloader.api.devtools.gametest;

import dev.voidmodloader.api.entity.PlayerView;
import dev.voidmodloader.api.resource.ResourceId;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;
import dev.voidmodloader.api.world.BlockPos;
import dev.voidmodloader.api.world.WorldView;

/**
 * A running game test. Positions are relative to the test area; {@code (0, 0, 0)} is its lowest
 * corner and the area is at least 1×1×1 blocks plus room above.
 *
 * <p>Assertions throw an exception the game reports as a test failure with the position and message.
 */
@ApiStability(StabilityLevel.PREVIEW)
public interface GameTestContext {

    /** The world the test runs in. */
    WorldView world();

    /** Converts a test-relative position into a world position. */
    BlockPos absolute(BlockPos relative);

    /** Places the default state of {@code block} at a test-relative position. */
    void setBlock(BlockPos relative, ResourceId block);

    /** Fails unless the block at a test-relative position is {@code expected}. */
    void assertBlock(BlockPos relative, ResourceId expected);

    /** Fails with {@code message} unless {@code condition} holds. */
    void assertTrue(boolean condition, String message);

    /** Creates a survival-mode player in the test world that is not connected to any client. */
    PlayerView createMockPlayer();

    /**
     * Creates a survival-mode server player that is not connected and not in the world, for what
     * needs one, such as advancements.
     */
    PlayerView createMockServerPlayer();

    /** Makes {@code player} use (right-click) the block at a test-relative position with an empty hand. */
    void useBlock(BlockPos relative, PlayerView player);

    /**
     * Runs a command as the server at the test area's origin.
     *
     * @return the command's result value; 0 when it failed
     */
    int runCommand(String command);

    /** Runs {@code action} after {@code ticks} more ticks, on the server thread. */
    void runAfter(int ticks, Runnable action);

    /** Marks the test passed. */
    void succeed();

    /** Marks the test failed. */
    void fail(String message);
}
