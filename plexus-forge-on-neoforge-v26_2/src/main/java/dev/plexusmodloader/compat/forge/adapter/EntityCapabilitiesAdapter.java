package dev.plexusmodloader.compat.forge.adapter;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityDispatcher;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.event.ForgeEventFactory;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.attachment.AttachmentType;

/**
 * Forge's capabilities on entities (ADR-0051 84). MinecraftForge's patch makes {@code Entity} a {@code
 * CapabilityProvider}; here the same state is a NeoForge attachment of the entity, made when a mod first asks for it, and
 * the Forge mods' calls of {@code Entity.getCapability}, {@code invalidateCaps} and {@code reviveCaps} come to this class
 * ({@code ForgeMemberCalls}). {@code ForgeEntityCapabilityRules} calls it where Forge's patch saves and loads an entity's
 * capabilities, under Forge's key {@value #KEY}, so that a world keeps them between MinecraftForge and NeoForge.
 *
 * <p>The attachment type is not registered and has no serializer: NeoForge neither saves, copies nor syncs it. The mod
 * copies its data to a respawned player itself, as it does on Forge ({@code PlayerEvent.Clone}).
 *
 * <p>Forge's own item handlers of living entities and players ({@code ForgeCapabilities.ITEM_HANDLER}) are not attached;
 * the scope check leaves out a mod that names them.
 */
public final class EntityCapabilitiesAdapter implements ForgeAdapter {

    private static final String KEY = "ForgeCaps";

    private static final AttachmentType<Attached> ATTACHMENT =
            AttachmentType.builder(holder -> new Attached()).build();

    /** An entity's capabilities, and whether they are valid, as in Forge's {@code CapabilityProvider}. */
    private static final class Attached {
        /** Whether the attach event was sent. */
        private boolean gathered;

        private CapabilityDispatcher capabilities;
        private boolean valid = true;
    }

    @Override
    public void install(AdapterHost host) {
        // Forge registers the @AutoRegisterCapability types in its loading, before the first registry event; only a mod
        // that asks whether a capability is registered sees the difference.
        host.mod()
                .addListener(
                        EventPriority.HIGHEST,
                        false,
                        FMLCommonSetupEvent.class,
                        event -> CapabilityManager.injectCapabilities());
    }

    /**
     * What is attached to {@code entity}. The event that asks mods for their capabilities is sent at the first use, after
     * the empty data is stored: a listener that asks {@code entity} for a capability is told there is none yet, as on
     * MinecraftForge. Sent while the data is made, the event would start again at every such question.
     */
    private static Attached data(Entity entity) {
        Attached attached = entity.getData(ATTACHMENT);
        if (!attached.gathered) {
            attached.gathered = true;
            if (AttachCapabilitiesEvent.Entities.BUS.hasListeners()) {
                attached.capabilities = ForgeEventFactory.gatherCapabilities(
                        AttachCapabilitiesEvent.Entities.BUS.fire(new AttachCapabilitiesEvent.Entities(entity)), null);
            }
        }
        return attached;
    }

    public static <T> LazyOptional<T> getCapability(Entity entity, Capability<T> capability) {
        return getCapability(entity, capability, null);
    }

    public static <T> LazyOptional<T> getCapability(Entity entity, Capability<T> capability, Direction side) {
        Attached attached = data(entity);
        return attached.valid && attached.capabilities != null
                ? attached.capabilities.getCapability(capability, side)
                : LazyOptional.empty();
    }

    public static void invalidateCaps(Entity entity) {
        Attached attached = data(entity);
        attached.valid = false;
        if (attached.capabilities != null) {
            attached.capabilities.invalidate();
        }
    }

    public static void reviveCaps(Entity entity) {
        data(entity).valid = true;
    }

    /** After {@code setRemoved} in {@code Entity.remove(RemovalReason)}. */
    public static void removed(Entity entity, Entity.RemovalReason reason) {
        if (AttachCapabilitiesEvent.Entities.BUS.hasListeners()) {
            invalidateCaps(entity);
        }
    }

    /** After {@code unsetRemoved} in NeoForge's {@code Entity.revive()}. */
    public static void revived(Entity entity) {
        if (AttachCapabilitiesEvent.Entities.BUS.hasListeners()) {
            reviveCaps(entity);
        }
    }

    /** Before {@code addAdditionalSaveData} in {@code Entity.saveWithoutId}. */
    public static void save(Entity entity, ValueOutput output) {
        if (!AttachCapabilitiesEvent.Entities.BUS.hasListeners()) {
            return;
        }
        CapabilityDispatcher capabilities = data(entity).capabilities;
        if (capabilities != null) {
            output.store(KEY, CompoundTag.CODEC, capabilities.serializeNBT(entity.registryAccess()));
        }
    }

    /** Before {@code readAdditionalSaveData} in {@code Entity.load}. */
    public static void load(Entity entity, ValueInput input) {
        if (!AttachCapabilitiesEvent.Entities.BUS.hasListeners()) {
            return;
        }
        CapabilityDispatcher capabilities = data(entity).capabilities;
        if (capabilities != null) {
            input.read(KEY, CompoundTag.CODEC)
                    .ifPresent(saved -> capabilities.deserializeNBT(entity.registryAccess(), saved));
        }
    }

    /**
     * In place of {@code CapabilityToken.getType()}, which Forge's loader writes into each subclass from its generic
     * signature: the internal name of the capability's type.
     *
     * @throws IllegalArgumentException when {@code token} is not a direct subclass naming the type
     */
    public static String tokenType(CapabilityToken<?> token) {
        if (token.getClass().getGenericSuperclass() instanceof ParameterizedType parent) {
            Type type = parent.getActualTypeArguments()[0];
            if (type instanceof ParameterizedType generic) {
                type = generic.getRawType();
            }
            if (type instanceof Class<?> named) {
                return named.getName().replace('.', '/');
            }
        }
        throw new IllegalArgumentException(
                token.getClass().getName() + " does not name its capability's type (new CapabilityToken<Type>() {})");
    }
}
