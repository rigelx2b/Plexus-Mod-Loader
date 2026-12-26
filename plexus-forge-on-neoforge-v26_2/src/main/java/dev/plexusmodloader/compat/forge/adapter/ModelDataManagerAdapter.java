package dev.plexusmodloader.compat.forge.adapter;

import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.model.data.ModelData;
import net.neoforged.neoforge.model.data.ModelDataManager;

/**
 * MinecraftForge's patch gives each level a {@code ModelDataManager}, which keeps the model data of the block entities
 * that ask for a refresh ({@code BlockEntity.requestModelDataUpdate}, also Forge's patch). The host renames Forge's
 * manager and model data to NeoForge's in a Forge mod's classes (ADR-0051 111), so {@code
 * ClientLevel.getModelDataManager()} returns NeoForge's manager. The Forge mods' lookups of one block's data come here
 * ({@code ForgeMemberCalls}, ADR-0051 89) and find none: {@code getAt} answers {@code null} and {@code getAtOrEmpty}
 * {@code ModelData.EMPTY}, as MinecraftForge's does for a block without model data.
 *
 * <p>NeoForge's own {@code getAt} would read the data, but it also refreshes the block's section as it reads, and it
 * accepts a client level only; no Forge mod that runs here yet reads model data this way, so which thread such a mod
 * reads on is unknown. Handing out the data stays a decision of its own.
 *
 * <p>Thread: any; stateless.
 */
public final class ModelDataManagerAdapter implements ForgeAdapter {

    @Override
    public void install(AdapterHost host) {
        // Nothing to listen to: the calls come to getAt and getAtOrEmpty.
    }

    /** In place of Forge's {@code manager.getAt(pos)}: no data. */
    public static ModelData getAt(ModelDataManager manager, BlockPos pos) {
        return null;
    }

    /** In place of Forge's {@code manager.getAtOrEmpty(pos)}: {@code ModelData.EMPTY}. */
    public static ModelData getAtOrEmpty(ModelDataManager manager, BlockPos pos) {
        return ModelData.EMPTY;
    }
}
