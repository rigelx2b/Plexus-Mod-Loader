package com.example.fabricregistry.mixins;

import com.example.fabricregistry.FabricRegistry;
import java.util.function.BooleanSupplier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * An injection into {@code MinecraftServer.tickServer}, which NeoForge and Forge patch: on the first tick, whether the
 * item registered from {@code onInitialize} is still in the registry after the host loader's own registration and
 * freezing.
 */
@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin {

    @Unique
    private static volatile boolean fabricRegistry$reported;

    @Inject(method = "tickServer", at = @At("HEAD"))
    private void fabricRegistry$firstTick(BooleanSupplier haveTime, CallbackInfo callback) {
        if (!fabricRegistry$reported) {
            fabricRegistry$reported = true;
            System.out.println("[fabric_registry] first server tick: item " + FabricRegistry.ITEM_KEY.identifier()
                    + " in the registry: " + BuiltInRegistries.ITEM.containsKey(FabricRegistry.ITEM_KEY));
            int states = Block.BLOCK_STATE_REGISTRY.size();
            int highest = -1;
            for (Block block : BuiltInRegistries.BLOCK) {
                for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                    highest = Math.max(highest, Block.getId(state));
                }
            }
            // Chunk sections size their global palette by the state count; an ID at or above it does not fit there.
            System.out.println("[fabric_registry] first server tick: every block state ID is below the state count: "
                    + (highest < states) + " (" + states + " states, highest ID " + highest + ")");
        }
    }
}
