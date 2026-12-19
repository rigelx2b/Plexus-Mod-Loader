package dev.plexusmodloader.compat.forge.fml;

import net.minecraftforge.fml.LogicalSide;
import net.neoforged.fml.util.thread.EffectiveSide;

/**
 * Forge on NeoForge (ADR-0051 134): the side Forge's {@code EffectiveSide.get()} answers for a thread outside Forge's own
 * thread groups, which the host's patch of Forge's {@code fmlcore} jar ({@code ForgeEffectiveSidePatch} in the Forge
 * bridge) points here instead of Forge's {@code LogicalSide.CLIENT}.
 *
 * <p>Thread: any.
 */
public final class ForgeSideHooks {

    private ForgeSideHooks() {}

    /** NeoForge's {@code EffectiveSide.get()} for the current thread, as Forge's {@code LogicalSide}. */
    public static LogicalSide effectiveSide() {
        return EffectiveSide.get().isClient() ? LogicalSide.CLIENT : LogicalSide.SERVER;
    }
}
