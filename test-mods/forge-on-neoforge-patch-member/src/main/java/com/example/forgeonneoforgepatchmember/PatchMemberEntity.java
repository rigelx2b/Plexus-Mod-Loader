package com.example.forgeonneoforgepatchmember;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/** Forge's patch member, called through the mod's own subclass: the reference names this class, not the game's. */
public abstract class PatchMemberEntity extends Entity {

    protected PatchMemberEntity(EntityType<?> type, Level level) {
        super(type, level);
    }

    boolean updates() {
        return canUpdate();
    }
}
