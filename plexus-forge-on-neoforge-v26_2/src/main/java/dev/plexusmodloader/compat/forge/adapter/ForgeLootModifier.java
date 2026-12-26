package dev.plexusmodloader.compat.forge.adapter;

import com.mojang.datafixers.Products;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

/**
 * In place of Forge's {@code LootModifier}, which a Forge mod's modifier extends (ADR-0051 169): the same members, on
 * NeoForge's interface. It applies the modifier when every one of its conditions holds.
 *
 * <p>Thread: the server thread.
 */
public abstract class ForgeLootModifier implements ForgeGlobalLootModifier {

    private static final Codec<LootItemCondition[]> CONDITIONS =
            LootItemCondition.DIRECT_CODEC.listOf().xmap(list -> list.toArray(LootItemCondition[]::new), List::of);

    protected final LootItemCondition[] conditions;

    protected ForgeLootModifier(LootItemCondition[] conditions) {
        this.conditions = conditions;
    }

    /** The {@code conditions} field of a modifier's codec. */
    protected static <T extends ForgeLootModifier>
            Products.P1<RecordCodecBuilder.Mu<T>, LootItemCondition[]> codecStart(
                    RecordCodecBuilder.Instance<T> instance) {
        return instance.group(CONDITIONS.fieldOf("conditions").forGetter(modifier -> modifier.conditions));
    }

    @Override
    public final ObjectArrayList<ItemStack> apply(
            LootTable table, ObjectArrayList<ItemStack> loot, LootContext context) {
        for (LootItemCondition condition : conditions) {
            if (!condition.test(context)) {
                return loot;
            }
        }
        return doApply(table, loot, context);
    }

    /** The mod's change of {@code loot}. */
    protected abstract ObjectArrayList<ItemStack> doApply(
            LootTable table, ObjectArrayList<ItemStack> loot, LootContext context);
}
