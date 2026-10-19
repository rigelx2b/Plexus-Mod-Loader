package dev.voidmodloader.api.client;

import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/** Takes the vertices of quads drawn with a {@link ShaderPipeline}: four per quad, in order around it. */
@ApiStability(StabilityLevel.PREVIEW)
public interface VertexSink {

    /** Adds a vertex with a colour {@code 0xAARRGGBB}; the shader receives it as {@code Position} and {@code Color}. */
    VertexSink vertex(double x, double y, double z, int argb);
}
