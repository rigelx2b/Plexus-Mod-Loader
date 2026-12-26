package com.example.forgeonneoforgecapabilities;

import com.mojang.serialization.MapCodec;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraftforge.common.loot.IGlobalLootModifier;

/** A Forge global loot modifier that adds one {@code item} to every loot. */
record ExtraItem(Item item) implements IGlobalLootModifier {

    static final MapCodec<ExtraItem> CODEC =
            BuiltInRegistries.ITEM.byNameCodec().fieldOf("item").xmap(ExtraItem::new, ExtraItem::item);

    @Override
    public ObjectArrayList<ItemStack> apply(LootTable table, ObjectArrayList<ItemStack> loot, LootContext context) {
        if (table != LootTable.EMPTY) {
            loot.add(new ItemStack(item));
        }
        return loot;
    }

    @Override
    public MapCodec<? extends IGlobalLootModifier> codec() {
        return CODEC;
    }
}
