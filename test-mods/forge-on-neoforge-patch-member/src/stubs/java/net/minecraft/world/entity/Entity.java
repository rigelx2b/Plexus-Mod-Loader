package net.minecraft.world.entity;

import net.minecraft.world.level.Level;

/** Stand-in of the class in Forge's patched game, for compiling only: Forge's patches add {@code canUpdate()}. */
public abstract class Entity {
    protected Entity(EntityType<?> type, Level level) {}

    public boolean canUpdate() {
        throw new UnsupportedOperationException();
    }
}
