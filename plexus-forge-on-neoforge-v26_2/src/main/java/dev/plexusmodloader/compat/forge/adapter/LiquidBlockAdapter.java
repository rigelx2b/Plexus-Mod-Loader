package dev.plexusmodloader.compat.forge.adapter;

import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.material.FlowingFluid;

/**
 * MinecraftForge's patch gives {@code LiquidBlock} a getter {@code getFluid()} for the block's fluid; NeoForge's has the
 * same fluid as the public field {@code fluid} ({@code javap}, Forge {@code 26.2-65.1.9}, NeoForge {@code 26.2.0.95}).
 * The Forge mods' calls of the getter come here ({@code ForgeMemberCalls}, ADR-0051 89). JourneyMap calls it for the
 * colors of fluids on its map.
 *
 * <p>Thread: any.
 */
public final class LiquidBlockAdapter implements ForgeAdapter {

    @Override
    public void install(AdapterHost host) {
        // Nothing to listen to: the calls come to getFluid.
    }

    /** In place of Forge's {@code block.getFluid()}: the block's fluid. */
    public static FlowingFluid getFluid(LiquidBlock block) {
        return block.fluid;
    }
}
