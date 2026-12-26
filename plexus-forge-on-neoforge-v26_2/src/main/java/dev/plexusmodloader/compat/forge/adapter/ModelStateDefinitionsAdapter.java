package dev.plexusmodloader.compat.forge.adapter;

import java.util.Map;
import java.util.function.Function;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraftforge.client.event.ModelEvent;

/**
 * Forge's {@code ModelEvent.RegisterModelStateDefinitions} (ADR-0051 169): block state definitions for models that belong
 * to no block, as vanilla has for item frames. NeoForge has no such event; {@code ForgeBlockEntityCapabilityRules} hands the game's
 * lookup to this class, which adds what Forge's listeners register.
 *
 * <p>Thread: the resource loading thread that asks for the lookup.
 */
public final class ModelStateDefinitionsAdapter implements ForgeAdapter {

    private static Map<Identifier, StateDefinition<Block, BlockState>> registered;

    @Override
    public void install(AdapterHost host) {
        // Nothing to listen to: the game's lookup comes here.
    }

    /** Before {@code BlockStateDefinitions.definitionLocationToBlockStateMapper()} returns {@code game}. */
    public static Function<Identifier, StateDefinition<Block, BlockState>> withRegistered(
            Function<Identifier, StateDefinition<Block, BlockState>> game) {
        Map<Identifier, StateDefinition<Block, BlockState>> added = registered();
        if (added.isEmpty()) {
            return game;
        }
        return id -> {
            StateDefinition<Block, BlockState> definition = game.apply(id);
            return definition == null ? added.get(id) : definition;
        };
    }

    /** What the Forge mods registered; the event is posted once, as Forge does. */
    private static synchronized Map<Identifier, StateDefinition<Block, BlockState>> registered() {
        if (registered == null) {
            ModelEvent.RegisterModelStateDefinitions event = new ModelEvent.RegisterModelStateDefinitions();
            ModelEvent.RegisterModelStateDefinitions.BUS.post(event);
            registered = event.getStates();
        }
        return registered;
    }
}
