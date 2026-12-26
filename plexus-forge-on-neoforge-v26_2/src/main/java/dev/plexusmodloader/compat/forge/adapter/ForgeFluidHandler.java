package dev.plexusmodloader.compat.forge.adapter;

import net.neoforged.neoforge.fluids.FluidStack;

/**
 * In place of Forge's {@code IFluidHandler} (ADR-0051 170): the same members with NeoForge's {@code FluidStack}, to which
 * the host renames Forge's in a Forge mod's classes. Forge's own interface names Forge's stack, so a mod's handler would
 * not implement it.
 *
 * <p>Thread: as the handler's owner, the server thread for a block's.
 */
public interface ForgeFluidHandler {

    /** Forge's {@code FluidAction}. */
    enum FluidAction {
        EXECUTE,
        SIMULATE;

        public boolean execute() {
            return this == EXECUTE;
        }

        public boolean simulate() {
            return this == SIMULATE;
        }
    }

    int getTanks();

    FluidStack getFluidInTank(int tank);

    int getTankCapacity(int tank);

    boolean isFluidValid(int tank, FluidStack stack);

    /** The amount filled, or that would be. */
    int fill(FluidStack resource, FluidAction action);

    /** What was drained of {@code resource}, or would be. */
    FluidStack drain(FluidStack resource, FluidAction action);

    /** What was drained of any fluid, or would be. */
    FluidStack drain(int maxDrain, FluidAction action);
}
