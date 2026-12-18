package dev.plexusmodloader.compat.forge.adapter;

import java.util.List;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.model.data.ModelData;

/**
 * A Forge mod's block model on NeoForge (ADR-0051 112). MinecraftForge's patch makes every {@code BlockStateModel} an
 * {@code IForgeBlockStateModel}, whose three methods take the block's {@code ModelData}; its game asks a model for its
 * data ({@link #getModelData}) and then for its parts with that data. NeoForge's game asks for the parts with the level,
 * position and state instead ({@link #collectParts(BlockAndTintGetter, BlockPos, BlockState, RandomSource, List)}).
 *
 * <p>The host renames Forge's {@code IForgeBlockStateModel} to this interface in a Forge mod's classes, and a mod class
 * that implemented {@code BlockStateModel} itself implements this interface in its place ({@code ForgeClassRenames} in
 * the bridge API). The three Forge methods default to what Forge's do. NeoForge's two methods with the level read the
 * block's data from the level as Forge's game does, ask the model for its data, and pass it to the Forge method; while
 * they run, the level, position and state are kept for the calls the model makes through {@code BlockStateModel}
 * ({@link BlockModelsAdapter}).
 *
 * <p>Thread: as the model's own methods; NeoForge draws block sections on its section compiling threads.
 */
public interface ForgeBlockStateModel extends BlockStateModel {

    /** Forge's: the data this model needs at {@code pos}, given the data the level keeps there; by default that data. */
    default ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        return data;
    }

    /** Forge's: the particle sprite for {@code data}; by default the model's own. */
    default Material.Baked particleMaterial(ModelData data) {
        return particleMaterial();
    }

    /**
     * Forge's: the parts for {@code data}. By default the parts without data, through NeoForge's method with the level
     * when one is being drawn and the model's class declares that method itself (vanilla's weighted and multipart models
     * do), so that the models inside get the level.
     */
    default void collectParts(RandomSource random, List<BlockStateModelPart> parts, ModelData data) {
        BlockModelsAdapter.collectWithoutData(this, random, parts);
    }

    /** NeoForge's: Forge's {@code collectParts} with this model's data for the block. */
    @Override
    default void collectParts(
            BlockAndTintGetter level,
            BlockPos pos,
            BlockState state,
            RandomSource random,
            List<BlockStateModelPart> parts) {
        BlockModelsAdapter.Block previous = BlockModelsAdapter.enter(level, pos, state);
        try {
            collectParts(random, parts, getModelData(level, pos, state, level.getModelData(pos)));
        } finally {
            BlockModelsAdapter.leave(previous);
        }
    }

    /** NeoForge's: Forge's {@code particleMaterial} with the data the level keeps for the block, as Forge's game asks. */
    @Override
    default Material.Baked particleMaterial(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        BlockModelsAdapter.Block previous = BlockModelsAdapter.enter(level, pos, state);
        try {
            return particleMaterial(level.getModelData(pos));
        } finally {
            BlockModelsAdapter.leave(previous);
        }
    }
}
