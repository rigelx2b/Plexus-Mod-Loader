package dev.plexusmodloader.compat.forge.adapter;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootTable;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;

/**
 * A Forge mod's global loot modifier on NeoForge (ADR-0051 169). The host renames Forge's {@code IGlobalLootModifier} to
 * NeoForge's in a Forge mod's classes, and a class that implemented Forge's implements this interface in its place.
 * Forge's {@code apply} takes the loot table too; NeoForge's context names the table, which is looked up.
 *
 * <p>NeoForge reads modifiers from the same folder as Forge, {@code data/<namespace>/loot_modifiers}, but every file in
 * it, where Forge reads the files that {@code data/forge/loot_modifiers/global_loot_modifiers.json} lists.
 *
 * <p>Thread: the server thread.
 */
public interface ForgeGlobalLootModifier extends IGlobalLootModifier {

    /** Forge's method, which the mod's class implements. */
    ObjectArrayList<ItemStack> apply(LootTable table, ObjectArrayList<ItemStack> loot, LootContext context);

    @Override
    default ObjectArrayList<ItemStack> apply(ObjectArrayList<ItemStack> loot, LootContext context) {
        LootTable table = context.getLevel()
                .getServer()
                .reloadableRegistries()
                .getLootTable(ResourceKey.create(Registries.LOOT_TABLE, context.getQueriedLootTableId()));
        return apply(table, loot, context);
    }

    /** Forge has no priorities. */
    @Override
    default int priority() {
        return DEFAULT_PRIORITY;
    }
}
