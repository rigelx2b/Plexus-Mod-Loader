package dev.voidmodloader.api.content.block;

import dev.voidmodloader.api.content.item.ItemDefinition;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;
import java.util.Objects;
import java.util.Optional;

/**
 * Properties of a mod block. Created with {@link #builder()}; immutable.
 *
 * @param hardness time factor to break the block; {@code -1} is unbreakable
 * @param explosionResistance resistance to explosions
 * @param requiresCorrectTool whether the block drops only when mined with the right tool (tool tags
 *     such as {@code minecraft:mineable/pickaxe} come from the mod's data pack)
 * @param sound sound type
 * @param lightLevel emitted light, 0–15
 * @param friction slipperiness; the game's default is 0.6, ice is 0.98
 * @param collision whether entities collide with the block
 * @param occludes whether the block hides the faces of its neighbours; turn off for see-through blocks
 * @param behavior interaction callbacks
 * @param item the block item to declare with the same ID, or empty for no item
 */
@ApiStability(StabilityLevel.PREVIEW)
public record BlockDefinition(
        float hardness,
        float explosionResistance,
        boolean requiresCorrectTool,
        BlockSound sound,
        int lightLevel,
        float friction,
        boolean collision,
        boolean occludes,
        BlockBehavior behavior,
        Optional<ItemDefinition> item) {

    public BlockDefinition {
        if (hardness < 0 && hardness != -1) {
            throw new IllegalArgumentException("hardness must be >= 0, or -1 for unbreakable: " + hardness);
        }
        if (explosionResistance < 0) {
            throw new IllegalArgumentException("explosionResistance must be >= 0: " + explosionResistance);
        }
        if (lightLevel < 0 || lightLevel > 15) {
            throw new IllegalArgumentException("lightLevel must be 0-15: " + lightLevel);
        }
        if (friction <= 0 || friction > 1) {
            throw new IllegalArgumentException("friction must be in (0, 1]: " + friction);
        }
        Objects.requireNonNull(sound, "sound");
        Objects.requireNonNull(behavior, "behavior");
        Objects.requireNonNull(item, "item");
    }

    /** A builder with the game's defaults for a plain stone-like block that has a block item. */
    public static Builder builder() {
        return new Builder();
    }

    /** Builds a {@link BlockDefinition}. */
    public static final class Builder {

        private float hardness = 1.5f;
        private float explosionResistance = 6.0f;
        private boolean requiresCorrectTool;
        private BlockSound sound = BlockSound.STONE;
        private int lightLevel;
        private float friction = 0.6f;
        private boolean collision = true;
        private boolean occludes = true;
        private BlockBehavior behavior = new BlockBehavior() {};
        private Optional<ItemDefinition> item =
                Optional.of(ItemDefinition.builder().build());

        private Builder() {}

        /** Sets hardness and explosion resistance (stone is 1.5 / 6.0). */
        public Builder strength(float hardness, float explosionResistance) {
            this.hardness = hardness;
            this.explosionResistance = explosionResistance;
            return this;
        }

        /** The block drops only when mined with the correct tool. */
        public Builder requiresCorrectTool() {
            this.requiresCorrectTool = true;
            return this;
        }

        /** Sets the sound type. */
        public Builder sound(BlockSound sound) {
            this.sound = sound;
            return this;
        }

        /** Sets the emitted light level, 0–15. */
        public Builder lightLevel(int lightLevel) {
            this.lightLevel = lightLevel;
            return this;
        }

        /** Sets the friction (0.6 default, 0.98 ice). */
        public Builder friction(float friction) {
            this.friction = friction;
            return this;
        }

        /** Entities pass through the block. */
        public Builder noCollision() {
            this.collision = false;
            return this;
        }

        /** The block does not hide its neighbours' faces (glass-like blocks). */
        public Builder noOcclusion() {
            this.occludes = false;
            return this;
        }

        /** Sets the interaction callbacks. */
        public Builder behavior(BlockBehavior behavior) {
            this.behavior = behavior;
            return this;
        }

        /** Sets the properties of the block item declared with the block. */
        public Builder item(ItemDefinition item) {
            this.item = Optional.of(item);
            return this;
        }

        /** Declares no block item. */
        public Builder noItem() {
            this.item = Optional.empty();
            return this;
        }

        /** Creates the definition; invalid values throw {@link IllegalArgumentException}. */
        public BlockDefinition build() {
            return new BlockDefinition(
                    hardness,
                    explosionResistance,
                    requiresCorrectTool,
                    sound,
                    lightLevel,
                    friction,
                    collision,
                    occludes,
                    behavior,
                    item);
        }
    }
}
