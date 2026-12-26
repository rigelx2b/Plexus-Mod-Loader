package com.example.compat.blockitem;

import java.util.List;
import java.util.stream.Stream;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.block.v1.FabricBlockState;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.item.v1.DefaultItemComponentEvents;
import net.fabricmc.fabric.api.item.v1.EnchantmentEvents;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Uses only Fabric API's block and item modules, as fabric-api-events does (the same lines), so that they can be checked
 * where Fabric API's other modules that fabric-api-events needs are left out. Each result is one log line.
 */
public final class BlockItemMod implements ModInitializer {

    private static final String PREFIX = "[fabric_block_item] ";

    @Override
    public void onInitialize() {
        // A listener refuses sharpness on diamond swords at the enchanting table, and sticks stack to 16 by default.
        EnchantmentEvents.ALLOW_ENCHANTING.register((enchantment, target, context) ->
                target.is(Items.DIAMOND_SWORD) && enchantment.is(Enchantments.SHARPNESS)
                        ? TriState.FALSE
                        : TriState.DEFAULT);
        DefaultItemComponentEvents.MODIFY.register(context -> context.modify(
                item -> item == Items.STICK,
                (builder, lookup, item) -> builder.set(DataComponents.MAX_STACK_SIZE, 16)));
        ServerLifecycleEvents.SERVER_STARTED.register(BlockItemMod::onServerStarted);
    }

    private static void onServerStarted(MinecraftServer server) {
        ServerLevel level = server.overworld();
        BlockPos pos = new BlockPos(1, level.getMinY() + 200, 1);
        BlockState stone = Blocks.STONE.defaultBlockState();
        BlockState appearance = ((FabricBlockState) (Object) stone).getAppearance(level, pos, Direction.UP, null, null);
        System.out.println(PREFIX + "FabricBlockState.getAppearance(minecraft:stone) = "
                + BuiltInRegistries.BLOCK.getKey(appearance.getBlock()));
        System.out.println(PREFIX + "FabricBlockState.getProvidedEnchantmentPower(minecraft:bookshelf) = "
                + ((FabricBlockState) (Object) Blocks.BOOKSHELF.defaultBlockState())
                        .getProvidedEnchantmentPower(level, pos));
        Holder<Enchantment> sharpness =
                server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS);
        for (Item sword : List.of(Items.DIAMOND_SWORD, Items.IRON_SWORD)) {
            boolean offered =
                    EnchantmentHelper.getAvailableEnchantmentResults(30, new ItemStack(sword), Stream.of(sharpness))
                            .stream()
                            .anyMatch(offer -> offer.enchantment().is(Enchantments.SHARPNESS));
            System.out.println(PREFIX + "enchanting table offers minecraft:sharpness for "
                    + BuiltInRegistries.ITEM.getKey(sword) + ": " + offered);
        }
        System.out.println(
                PREFIX + "default max stack size of minecraft:stick: " + new ItemStack(Items.STICK).getMaxStackSize());
    }
}
