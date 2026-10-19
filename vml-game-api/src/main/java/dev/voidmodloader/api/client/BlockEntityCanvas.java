package dev.voidmodloader.api.client;

import dev.voidmodloader.api.resource.ResourceId;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/**
 * Draws in the world relative to a block: {@code (0, 0, 0)} is the block's lowest corner and
 * {@code (1, 1, 1)} its highest. Valid only during {@link BlockEntityPainter#paint}.
 */
@ApiStability(StabilityLevel.PREVIEW)
public interface BlockEntityCanvas {

    /**
     * Draws an item as in an item frame.
     *
     * @param scale 1 is a full block
     * @param yawDegrees turn around the vertical axis
     * @throws IllegalArgumentException for an unknown item
     */
    void item(ResourceId item, double x, double y, double z, float scale, float yawDegrees);

    /**
     * Draws text centred at the position, facing the camera.
     *
     * @param scale a line of text is 9 × scale blocks high (0.025 makes a small label)
     */
    void text(String text, double x, double y, double z, float scale, int argb);

    /** World time plus the partial tick, for smooth animation. */
    float animationTime();
}
