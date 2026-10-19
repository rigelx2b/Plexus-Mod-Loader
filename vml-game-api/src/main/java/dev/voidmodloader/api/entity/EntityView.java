package dev.voidmodloader.api.entity;

import dev.voidmodloader.api.resource.ResourceId;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;
import dev.voidmodloader.api.world.BlockPos;
import dev.voidmodloader.api.world.WorldView;
import java.util.UUID;

/**
 * An entity in a loaded world. Same thread and lifetime rules as {@link WorldView}.
 */
@ApiStability(StabilityLevel.PREVIEW)
public interface EntityView {

    /** Unique, persistent entity ID. */
    UUID uuid();

    /** Entity type, for example {@code minecraft:pig}. */
    ResourceId type();

    /** Display name as plain text. */
    String name();

    /** X coordinate. */
    double x();

    /** Y coordinate (feet). */
    double y();

    /** Z coordinate. */
    double z();

    /** The block the entity stands in. */
    BlockPos blockPos();

    /** The world the entity is in. */
    WorldView world();

    /** Whether the entity is alive and in a world. */
    boolean isAlive();

    /** Removes the entity without dropping loot; server side only. */
    void remove();

    /** Moves the entity within its dimension; server side only. */
    void teleport(double x, double y, double z);

    /**
     * Moves the entity to another dimension, for example {@code minecraft:the_nether} or a mod
     * dimension from data; server side only.
     *
     * @return the view of the entity in the new dimension (it may be a new object)
     * @throws IllegalArgumentException for an unknown or unloaded dimension
     */
    EntityView changeDimension(dev.voidmodloader.api.resource.ResourceId dimension, double x, double y, double z);
}
