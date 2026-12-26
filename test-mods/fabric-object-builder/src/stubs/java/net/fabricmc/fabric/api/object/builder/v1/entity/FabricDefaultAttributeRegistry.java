package net.fabricmc.fabric.api.object.builder.v1.entity;

import net.fabricmc.fabric.api.event.Event;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;

/** Compile-time stand-in for Fabric API's {@code FabricDefaultAttributeRegistry}; never packaged. */
public final class FabricDefaultAttributeRegistry {

    public static final Event<ModifyDefaultAttribute> MODIFY = null;

    private FabricDefaultAttributeRegistry() {}

    @FunctionalInterface
    public interface ModifyDefaultAttribute {
        void modify(ModifyContext context);
    }

    public interface ModifyContext {
        void modify(EntityType<? extends LivingEntity> type, ModifyConsumer consumer);
    }

    @FunctionalInterface
    public interface ModifyConsumer {
        void accept(EntityType<? extends LivingEntity> type, AttributeSupplier.Builder builder);
    }
}
