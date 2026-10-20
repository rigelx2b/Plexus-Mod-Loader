package dev.polyloader.game.layer.v26_2.client;

import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.polyloader.api.client.ShaderPipeline;
import dev.polyloader.api.client.ShaderPipelineDefinition;
import dev.polyloader.api.client.VertexSink;
import dev.polyloader.api.resource.ResourceId;
import dev.polyloader.game.layer.v26_2.LayerState;
import dev.polyloader.game.layer.v26_2.Views;
import dev.polyloader.game.version.layer.NativeDeclarations.ShaderPipelineDeclaration;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Render pipelines with mods' core shaders, built into the game's {@link RenderPipeline} and {@link
 * RenderType} on first use on the render thread. A pipeline whose shaders do not compile is reported
 * once ({@code POLY-CLIENT-006}) and its quads are skipped.
 */
final class ModShaderPipelines {

    private static final Logger LOGGER = LoggerFactory.getLogger("PolyLoader");

    /** The render type per pipeline, or empty when it failed. */
    private static final Map<ResourceId, Optional<RenderType>> TYPES = new ConcurrentHashMap<>();

    private ModShaderPipelines() {}

    /** One quad batch: absolute or block-local vertices, already relative to the pose's origin. */
    record Quads(ShaderPipeline pipeline, float[] positions, int[] colors) {}

    /** Records the vertices a mod writes, shifted by {@code -originX/Y/Z}. */
    static Quads record(
            ShaderPipeline pipeline, Consumer<VertexSink> vertices, double originX, double originY, double originZ) {
        List<float[]> positions = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        VertexSink sink = new VertexSink() {
            @Override
            public VertexSink vertex(double x, double y, double z, int argb) {
                positions.add(new float[] {(float) (x - originX), (float) (y - originY), (float) (z - originZ)});
                colors.add(argb);
                return this;
            }
        };
        vertices.accept(sink);
        int complete = positions.size() - positions.size() % 4;
        float[] flat = new float[complete * 3];
        int[] argb = new int[complete];
        for (int i = 0; i < complete; i++) {
            System.arraycopy(positions.get(i), 0, flat, i * 3, 3);
            argb[i] = colors.get(i);
        }
        return new Quads(pipeline, flat, argb);
    }

    /** Submits {@code quads} with {@code poseStack}; skipped when the pipeline is unknown or broken. */
    static void submit(Quads quads, PoseStack poseStack, SubmitNodeCollector collector) {
        if (quads.colors().length == 0) {
            return;
        }
        renderType(quads.pipeline().id())
                .ifPresent(type -> collector.submitCustomGeometry(poseStack, type, (pose, buffer) -> {
                    float[] positions = quads.positions();
                    int[] colors = quads.colors();
                    for (int i = 0; i < colors.length; i++) {
                        buffer.addVertex(pose, positions[i * 3], positions[i * 3 + 1], positions[i * 3 + 2])
                                .setColor(colors[i]);
                    }
                }));
    }

    private static Optional<RenderType> renderType(ResourceId id) {
        return TYPES.computeIfAbsent(id, ModShaderPipelines::create);
    }

    private static Optional<RenderType> create(ResourceId id) {
        ShaderPipelineDeclaration declaration = LayerState.context()
                .flatMap(context -> context.declarations().shaderPipelines().stream()
                        .filter(candidate -> candidate.id().equals(id))
                        .findFirst())
                .orElse(null);
        if (declaration == null) {
            LOGGER.error("[PolyLoader] POLY-CLIENT-006 no shader pipeline {} is declared", id);
            return Optional.empty();
        }
        ShaderPipelineDefinition definition = declaration.definition();
        try {
            CompareOp depth = definition.depthTest() ? DepthStencilState.DEFAULT.depthTest() : CompareOp.ALWAYS_PASS;
            RenderPipeline.Builder builder = RenderPipeline.builder()
                    .withLocation(Views.id(ResourceId.of(id.namespace(), "pipeline/" + id.path())))
                    .withBindGroupLayout(BindGroupLayouts.GLOBALS)
                    .withBindGroupLayout(BindGroupLayouts.MATRICES_PROJECTION)
                    .withVertexShader(Views.id(definition.shader()))
                    .withFragmentShader(Views.id(definition.shader()))
                    .withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR)
                    .withPrimitiveTopology(PrimitiveTopology.QUADS)
                    .withDepthStencilState(new DepthStencilState(depth, definition.depthWrite()))
                    .withCull(definition.cull());
            switch (definition.blend()) {
                case OPAQUE -> builder.withColorTargetState(ColorTargetState.DEFAULT);
                case TRANSLUCENT -> builder.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT));
                case ADDITIVE -> builder.withColorTargetState(new ColorTargetState(BlendFunction.ADDITIVE));
            }
            RenderPipeline pipeline = builder.build();
            if (!RenderSystem.getDevice().precompilePipeline(pipeline).isValid()) {
                LOGGER.error(
                        "[PolyLoader] POLY-CLIENT-006 shader pipeline {} of {} did not compile ({}.vsh/.fsh); its quads are skipped",
                        id,
                        declaration.ownerModId(),
                        definition.shader());
                return Optional.empty();
            }
            RenderSetup.RenderSetupBuilder setup = RenderSetup.builder(pipeline);
            if (definition.blend() != ShaderPipelineDefinition.Blend.OPAQUE) {
                setup.sortOnUpload();
            }
            Method create = RenderType.class.getDeclaredMethod("create", String.class, RenderSetup.class);
            create.setAccessible(true);
            RenderType type = (RenderType) create.invoke(null, id.toString(), setup.createRenderSetup());
            LOGGER.info("[PolyLoader] Built mod shader pipeline {} ({})", id, definition.shader());
            return Optional.of(type);
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOGGER.error(
                    "[PolyLoader] POLY-CLIENT-006 cannot build shader pipeline {} of {}",
                    id,
                    declaration.ownerModId(),
                    e);
            return Optional.empty();
        }
    }
}
