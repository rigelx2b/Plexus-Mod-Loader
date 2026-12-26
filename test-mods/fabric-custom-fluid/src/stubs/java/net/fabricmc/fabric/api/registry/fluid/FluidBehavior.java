package net.fabricmc.fabric.api.registry.fluid;

/** Compile-time stand-in for Fabric API's {@code FluidBehavior}; never packaged. */
public interface FluidBehavior {

    static Builder simple() {
        throw new UnsupportedOperationException("stub");
    }

    interface Builder {
        Builder enableDrowning(boolean value);

        Builder makeMobsFloat(boolean value);

        Builder allowSwimming(boolean value);

        Builder allowBoats(boolean value);

        FluidBehavior build();
    }
}
