package dev.plexusmodloader.compat.forge.adapter;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.common.util.Result;
import net.minecraftforge.event.level.BlockFeatureGrowEvent;
import net.minecraftforge.registries.RegistryObject;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.level.BlockGrowFeatureEvent;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.fluid.FluidUtil;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/**
 * Forge's static hooks that a mod calls itself, as NeoForge's of the same effect (ADR-0051 169; {@code ForgeMemberCalls}
 * in the bridge API). NeoForge's hooks post its events, which reach the Forge mods as Forge's.
 *
 * <p>Thread: as the hook's caller, the server thread for the world.
 */
public final class GameHooksAdapter implements ForgeAdapter {

    @Override
    public void install(AdapterHost host) {
        // Nothing to listen to: the calls come here.
    }

    /** In place of Forge's {@code ForgeEventFactory.firePlayerCraftingEvent}. */
    public static void firePlayerCraftingEvent(Player player, ItemStack crafted, Container grid) {
        EventHooks.firePlayerCraftingEvent(player, crafted, grid);
    }

    /** In place of Forge's {@code ForgeEventFactory.blockGrowFeature}: {@code DENY} when NeoForge's was cancelled. */
    public static BlockFeatureGrowEvent blockGrowFeature(
            LevelAccessor level, RandomSource random, BlockPos pos, Holder<ConfiguredFeature<?, ?>> feature) {
        BlockGrowFeatureEvent event = EventHooks.fireBlockGrowFeature(level, random, pos, feature);
        BlockFeatureGrowEvent forge = new BlockFeatureGrowEvent(level, random, pos, event.getFeature());
        if (event.isCanceled()) {
            forge.setResult(Result.DENY);
        }
        return forge;
    }

    /** In place of Forge's {@code FluidUtil.interactWithFluidHandler}. */
    public static boolean interactWithFluidHandler(
            Player player, InteractionHand hand, Level level, BlockPos pos, Direction side) {
        ResourceHandler<FluidResource> handler = level.getCapability(Capabilities.Fluid.BLOCK, pos, side);
        if (handler == null) {
            return false;
        }
        try (Transaction transaction = Transaction.open(Transaction.getCurrentOpenedTransaction())) {
            boolean moved = FluidUtil.interactWithFluidHandler(player, hand, pos, handler, transaction);
            if (moved) {
                transaction.commit();
            }
            return moved;
        }
    }

    /** In place of Forge's {@code ForgeMod.enableMilkFluid}. */
    public static void enableMilkFluid() {
        NeoForgeMod.enableMilkFluid();
    }

    /** In place of Forge's {@code ForgeMod.MILK}: NeoForge's milk, absent unless a mod enabled it. */
    public static RegistryObject<Fluid> milk() {
        return FluidTypesAdapter.object(NeoForgeMod.MILK);
    }
}
