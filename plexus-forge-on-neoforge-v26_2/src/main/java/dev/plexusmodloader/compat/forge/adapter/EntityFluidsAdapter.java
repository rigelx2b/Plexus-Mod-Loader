package dev.plexusmodloader.compat.forge.adapter;

import java.util.function.BiPredicate;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.fluids.FluidType;

/**
 * Forge's test of the fluids an entity is in (ADR-0051 91). MinecraftForge's patch gives {@code Entity} an {@code
 * isInFluidType(BiPredicate<FluidType, Double>)} that is true when the predicate holds for one fluid type the entity is
 * in, with the height it is in; NeoForge's {@code isInFluidType(InFluidPredicate)} asks the same with the entity first.
 * The host turns a Forge mod's call of Forge's into a call of {@link #isInFluidType} ({@code ForgeMemberCalls} in the
 * bridge API). The mod's predicate gets NeoForge's fluid types, as Forge's {@code FluidType} is renamed to NeoForge's in
 * its classes (ADR-0051 72).
 *
 * <p>Thread: the caller's.
 */
public final class EntityFluidsAdapter implements ForgeAdapter {

    @Override
    public void install(AdapterHost host) {
        // Nothing to listen to: the calls come to the static method below.
    }

    /** {@code Entity.isInFluidType(BiPredicate<FluidType, Double>)} of MinecraftForge's patch. */
    public static boolean isInFluidType(Entity entity, BiPredicate<FluidType, Double> predicate) {
        return entity.isInFluidType((self, type, height) -> predicate.test(type, height));
    }
}
