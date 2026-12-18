package dev.plexusmodloader.compat.forge.adapter;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraftforge.client.model.data.ModelDataManager;

/**
 * MinecraftForge's patch gives each level a {@code ModelDataManager}, which keeps the model data of the block entities
 * that ask for a refresh ({@code BlockEntity.requestModelDataUpdate}, also Forge's patch). NeoForge's game has its own
 * manager of NeoForge's model data and no such method. The Forge mods' calls of {@code ClientLevel.getModelDataManager()}
 * come here ({@code ForgeMemberCalls}, ADR-0051 89) and get Forge's own manager for that level.
 *
 * <p>No block entity asks Forge's manager for a refresh here, so it holds nothing: {@code getAt} answers {@code null}
 * and {@code getAtOrEmpty} {@code ModelData.EMPTY}, as MinecraftForge's does for a block without model data. A Forge
 * mod that reads model data of block entities this way gets none; the scope check allows only those two lookups.
 *
 * <p>Thread: the client thread; the manager of the last level asked for is kept, so a client keeps at most one.
 */
public final class ModelDataManagerAdapter implements ForgeAdapter {

    private record Kept(ClientLevel level, ModelDataManager manager) {}

    private static volatile Kept kept;

    @Override
    public void install(AdapterHost host) {
        // Nothing to listen to: the calls come to getModelDataManager.
    }

    /** In place of Forge's {@code level.getModelDataManager()}: Forge's manager for {@code level}. */
    public static ModelDataManager getModelDataManager(ClientLevel level) {
        Kept current = kept;
        if (current == null || current.level() != level) {
            current = new Kept(level, new ModelDataManager(level));
            kept = current;
        }
        return current.manager();
    }
}
