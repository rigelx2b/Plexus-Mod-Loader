package dev.voidmodloader.api.content.entity.model;

import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * A box model for a mod mob, in the game's model space: units are pixels (1/16 block), y grows
 * downwards, and a root part with pivot y 24 stands on the ground. This is the layout that
 * Blockbench's "Modded Entity" projects use. The texture is the mob's texture with
 * {@code textureWidth × textureHeight} pixels.
 *
 * @param textureWidth texture width in pixels
 * @param textureHeight texture height in pixels
 * @param parts the parts; parents come before their children
 */
@ApiStability(StabilityLevel.PREVIEW)
public record EntityModelDefinition(int textureWidth, int textureHeight, List<ModelPartDefinition> parts) {

    public EntityModelDefinition {
        if (textureWidth < 1 || textureHeight < 1) {
            throw new IllegalArgumentException("Texture size must be >= 1");
        }
        parts = List.copyOf(parts);
        if (parts.isEmpty()) {
            throw new IllegalArgumentException("A model needs at least one part");
        }
        Set<String> seen = new HashSet<>();
        for (ModelPartDefinition part : parts) {
            if (part.parent().isPresent() && !seen.contains(part.parent().get())) {
                throw new IllegalArgumentException(
                        "Part " + part.name() + " names parent " + part.parent().get() + " before it is defined");
            }
            if (!seen.add(part.name())) {
                throw new IllegalArgumentException("Part " + part.name() + " is defined twice");
            }
        }
    }

    /** A builder for a model using a {@code textureWidth × textureHeight} texture. */
    public static Builder builder(int textureWidth, int textureHeight) {
        return new Builder(textureWidth, textureHeight);
    }

    /** Builds an {@link EntityModelDefinition}. */
    public static final class Builder {

        private final int textureWidth;
        private final int textureHeight;
        private final List<ModelPartDefinition> parts = new ArrayList<>();

        private Builder(int textureWidth, int textureHeight) {
            this.textureWidth = textureWidth;
            this.textureHeight = textureHeight;
        }

        /** Adds a part configured by {@code part}. */
        public Builder part(String name, Consumer<ModelPartDefinition.Builder> part) {
            ModelPartDefinition.Builder builder = new ModelPartDefinition.Builder(name);
            part.accept(builder);
            parts.add(builder.build());
            return this;
        }

        /** Creates the model; invalid parts throw {@link IllegalArgumentException}. */
        public EntityModelDefinition build() {
            return new EntityModelDefinition(textureWidth, textureHeight, parts);
        }
    }
}
