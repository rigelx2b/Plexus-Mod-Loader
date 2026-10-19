package dev.voidmodloader.api.client;

import dev.voidmodloader.api.resource.ResourceId;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;
import java.util.Objects;

/**
 * A render pipeline with a mod's own core shader: GLSL files {@code assets/<namespace>/shaders/<path>.vsh}
 * and {@code .fsh} in the mod's resources, for quads with a position and a colour per vertex.
 *
 * <p>The vertex shader receives {@code in vec3 Position} and {@code in vec4 Color}. Use the game's
 * uniform blocks for the transforms and time, as the game's {@code core/position_color} shader does:
 * {@code #moj_import <minecraft:dynamictransforms.glsl>} and {@code <minecraft:projection.glsl>} for
 * {@code ModelViewMat}, {@code ProjMat} and {@code ColorModulator}, and {@code <minecraft:globals.glsl>}
 * for {@code GameTime}. A shader that fails to compile is reported in the log, and its quads are
 * skipped.
 *
 * @param shader the shader files' location without extension, for example {@code my_mod:core/glow}
 * @param blend how the quads mix with what is behind them
 * @param cull whether quads facing away from the camera are skipped
 * @param depthTest whether blocks in front hide the quads
 * @param depthWrite whether the quads hide what is drawn behind them later
 */
@ApiStability(StabilityLevel.PREVIEW)
public record ShaderPipelineDefinition(
        ResourceId shader, Blend blend, boolean cull, boolean depthTest, boolean depthWrite) {

    public ShaderPipelineDefinition {
        Objects.requireNonNull(shader, "shader");
        Objects.requireNonNull(blend, "blend");
    }

    /** How a pipeline's colours mix with the scene. */
    public enum Blend {
        /** Replaces what is behind; alpha is ignored. */
        OPAQUE,
        /** Mixes by alpha, like stained glass. */
        TRANSLUCENT,
        /** Adds light, for glows. */
        ADDITIVE
    }

    /** A translucent, double-sided pipeline that blocks hide and that hides nothing. */
    public static Builder builder(ResourceId shader) {
        return new Builder(shader);
    }

    /** Builds a {@link ShaderPipelineDefinition}. */
    public static final class Builder {

        private final ResourceId shader;
        private Blend blend = Blend.TRANSLUCENT;
        private boolean cull;
        private boolean depthTest = true;
        private boolean depthWrite;

        private Builder(ResourceId shader) {
            this.shader = shader;
        }

        /** How colours mix; {@link Blend#TRANSLUCENT} by default. */
        public Builder blend(Blend blend) {
            this.blend = blend;
            return this;
        }

        /** Skips quads facing away from the camera. */
        public Builder cull() {
            this.cull = true;
            return this;
        }

        /** Draws the quads in front of blocks. */
        public Builder noDepthTest() {
            this.depthTest = false;
            return this;
        }

        /** The quads hide what is drawn behind them later, like solid geometry. */
        public Builder depthWrite() {
            this.depthWrite = true;
            return this;
        }

        /** Creates the definition. */
        public ShaderPipelineDefinition build() {
            return new ShaderPipelineDefinition(shader, blend, cull, depthTest, depthWrite);
        }
    }
}
