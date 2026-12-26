package net.fabricmc.fabric.api.registry;

import java.util.function.Predicate;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Compile-time stand-in for Fabric API's {@code TillableBlockRegistry}; never packaged. */
public final class TillableBlockRegistry {

    private TillableBlockRegistry() {}

    public static void register(Block input, Predicate<UseOnContext> usagePredicate, BlockState tilled) {
        throw new UnsupportedOperationException("stub");
    }
}
