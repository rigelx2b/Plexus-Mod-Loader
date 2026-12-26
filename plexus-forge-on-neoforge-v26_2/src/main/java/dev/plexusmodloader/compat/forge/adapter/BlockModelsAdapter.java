package dev.plexusmodloader.compat.forge.adapter;

import java.util.List;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.BlockQuadOutput;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.model.data.ModelData;

/**
 * Forge's block model methods with {@code ModelData}, called through {@code BlockStateModel} by a Forge mod's classes
 * (ADR-0051 112). Forge's patch gives every block model these methods; on NeoForge only a Forge mod's models have them
 * ({@link ForgeBlockStateModel}). A mod model that wraps another calls them on the wrapped model, which may be a vanilla
 * or NeoForge model; the host turns those calls into calls of the static methods here ({@code ForgeMemberCalls} in the
 * bridge API), which call the Forge method on a Forge mod's model and NeoForge's method on any other.
 *
 * <p>NeoForge's methods for another model take the level, position and state of the block being drawn. A {@link
 * ForgeBlockStateModel} keeps them for the current thread while NeoForge's game asks it for its parts or its particle
 * sprite ({@link #enter}); outside such a call the model's methods without the level answer.
 *
 * <p>Thread: any; the block being drawn is kept per thread.
 */
public final class BlockModelsAdapter implements ForgeAdapter {

    /** The block a {@link ForgeBlockStateModel} is being asked about. */
    record Block(BlockAndTintGetter level, BlockPos pos, BlockState state) {}

    private static final ThreadLocal<Block> DRAWN = new ThreadLocal<>();

    /** The interface a Forge mod's block model implements on NeoForge; named so the host's check reads it. */
    static final Class<?> MODEL = ForgeBlockStateModel.class;

    /** Whether a model class declares NeoForge's {@code collectParts} with the level itself, not through a default. */
    private static final ClassValue<Boolean> COLLECTS_WITH_LEVEL = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                return !type.getMethod(
                                "collectParts",
                                BlockAndTintGetter.class,
                                BlockPos.class,
                                BlockState.class,
                                RandomSource.class,
                                List.class)
                        .getDeclaringClass()
                        .isInterface();
            } catch (NoSuchMethodException e) {
                throw new IllegalStateException(type + " is a BlockStateModel without NeoForge's collectParts", e);
            }
        }
    };

    @Override
    public void install(AdapterHost host) {
        // Nothing to listen to: the calls come to the static methods, and the models answer NeoForge's game.
    }

    /** In place of Forge's {@code model.collectParts(random, parts, data)}. */
    public static void collectParts(
            BlockStateModel model, RandomSource random, List<BlockStateModelPart> parts, ModelData data) {
        if (model instanceof ForgeBlockStateModel forge) {
            forge.collectParts(random, parts, data);
            return;
        }
        Block block = DRAWN.get();
        if (block == null) {
            model.collectParts(random, parts);
        } else {
            model.collectParts(block.level(), block.pos(), block.state(), random, parts);
        }
    }

    /** In place of Forge's {@code model.getModelData(level, pos, state, data)}: {@code data} for a model not a mod's. */
    public static ModelData getModelData(
            BlockStateModel model, BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        return model instanceof ForgeBlockStateModel forge ? forge.getModelData(level, pos, state, data) : data;
    }

    /**
     * The model data Forge's {@code ModelBlockRenderer.tesselateBlock} takes as its last argument, which NeoForge's form
     * does not (ADR-0051 114): what the model makes of the level's data for the block, as a {@link
     * ForgeBlockStateModel} works it out when NeoForge's game asks it for its parts. A Forge mod's mixin handler of
     * Forge's form gets it from here. The other arguments are those of NeoForge's form, which the rule passes on.
     */
    public static ModelData tesselatedModelData(
            BlockQuadOutput output,
            float x,
            float y,
            float z,
            BlockAndTintGetter level,
            BlockPos pos,
            BlockState state,
            BlockStateModel model,
            long seed) {
        return getModelData(model, level, pos, state, level.getModelData(pos));
    }

    /** In place of Forge's {@code model.particleMaterial(data)}. */
    public static Material.Baked particleMaterial(BlockStateModel model, ModelData data) {
        if (model instanceof ForgeBlockStateModel forge) {
            return forge.particleMaterial(data);
        }
        Block block = DRAWN.get();
        return block == null
                ? model.particleMaterial()
                : model.particleMaterial(block.level(), block.pos(), block.state());
    }

    /**
     * Forge's default {@code collectParts} with data, for a {@link ForgeBlockStateModel} that does not declare it: the
     * parts without data, through NeoForge's method with the level when a block is being drawn and the model's class
     * declares that method itself. Not otherwise, which would call back into the model's own default.
     */
    static void collectWithoutData(ForgeBlockStateModel model, RandomSource random, List<BlockStateModelPart> parts) {
        Block block = DRAWN.get();
        if (block != null && COLLECTS_WITH_LEVEL.get(model.getClass())) {
            model.collectParts(block.level(), block.pos(), block.state(), random, parts);
        } else {
            model.collectParts(random, parts);
        }
    }

    /** Keeps the block being asked about for this thread; returns the one kept before, for {@link #leave}. */
    static Block enter(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        Block previous = DRAWN.get();
        DRAWN.set(new Block(level, pos, state));
        return previous;
    }

    /** Puts back the block kept before {@link #enter}. */
    static void leave(Block previous) {
        if (previous == null) {
            DRAWN.remove();
        } else {
            DRAWN.set(previous);
        }
    }
}
