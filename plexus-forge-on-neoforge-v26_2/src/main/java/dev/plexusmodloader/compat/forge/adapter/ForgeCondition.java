package dev.plexusmodloader.compat.forge.adapter;

import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import net.neoforged.neoforge.common.conditions.ICondition;

/**
 * A Forge mod's resource condition on NeoForge (ADR-0051 103). The host renames Forge's {@code ICondition} to NeoForge's
 * in a Forge mod's classes, and a class that implemented Forge's implements this interface in its place ({@code
 * ForgeClassRenames.INTERFACES} in the bridge API). Its own {@code test(IContext, DynamicOps)}, Forge's test, implements
 * {@link #test(ICondition.IContext, DynamicOps)}; NeoForge's {@link #test(ICondition.IContext)} calls it with {@link
 * JsonOps#INSTANCE}, as NeoForge does not hand a condition the ops it was read with. A Forge mod's own calls of Forge's
 * test keep their ops ({@link ConditionsAdapter#test}).
 *
 * <p>Thread: as the condition's own test.
 */
public interface ForgeCondition extends ICondition {

    /** Forge's test: whether the condition holds in {@code context}, read with {@code ops}. */
    boolean test(ICondition.IContext context, DynamicOps<?> ops);

    /** NeoForge's test: Forge's with {@link JsonOps#INSTANCE}. */
    @Override
    default boolean test(ICondition.IContext context) {
        return test(context, JsonOps.INSTANCE);
    }
}
