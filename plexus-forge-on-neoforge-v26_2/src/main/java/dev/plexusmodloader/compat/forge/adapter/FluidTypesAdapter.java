package dev.plexusmodloader.compat.forge.adapter;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * Forge's fluid types read as NeoForge's (ADR-0051 88). The host turns a Forge mod's reads of Forge's {@code
 * ForgeMod.EMPTY_TYPE}, {@code WATER_TYPE} and {@code LAVA_TYPE} and of {@code ForgeRegistries.FLUID_TYPES} into calls of
 * this class's methods ({@code ForgeMemberCalls} in the bridge API); Forge's {@code ForgeMod} does not initialize next to
 * NeoForge. Mods rename Forge's {@code FluidType} to NeoForge's as their classes load (ADR-0051 72), so the values are
 * NeoForge's own fluid types, the same objects as NeoForge's game compares.
 *
 * <p>A {@code RegistryObject} is filled with NeoForge's value once NeoForge has registered its fluid types: when it is
 * read after that, or at the end of the fluid type registry's {@code RegisterEvent} for one read before. Forge's object
 * holders, which fill a {@code RegistryObject} under MinecraftForge, do not run next to NeoForge.
 *
 * <p>Thread: the reads may come from any thread; the objects are made once.
 */
public final class FluidTypesAdapter implements ForgeAdapter {

    private static final String REGISTRY_HOOKS = "dev.plexusmodloader.compat.forge.fml.ForgeRegistryHooks";

    private static final Map<String, RegistryObject<FluidType>> TYPES = new ConcurrentHashMap<>();

    private static volatile DeferredRegister.RegistryHolder<FluidType> fluidTypes;

    @Override
    public void install(AdapterHost host) {
        host.mod().addListener(EventPriority.LOWEST, false, RegisterEvent.class, event -> {
            if (event.getRegistryKey().equals(NeoForgeRegistries.Keys.FLUID_TYPES)) {
                TYPES.forEach((name, object) -> fill(object, holder(name)));
            }
        });
    }

    /** In place of Forge's {@code ForgeMod.EMPTY_TYPE}: NeoForge's empty fluid type. */
    public static RegistryObject<FluidType> emptyType() {
        return type("empty");
    }

    /** In place of Forge's {@code ForgeMod.WATER_TYPE}: NeoForge's water type. */
    public static RegistryObject<FluidType> waterType() {
        return type("water");
    }

    /** In place of Forge's {@code ForgeMod.LAVA_TYPE}: NeoForge's lava type. */
    public static RegistryObject<FluidType> lavaType() {
        return type("lava");
    }

    /**
     * In place of Forge's {@code ForgeRegistries.FLUID_TYPES}: a holder whose registry is the host's view of NeoForge's
     * fluid type registry ({@code ForgeRegistryHooks.gameRegistry} in the Forge bridge's host).
     *
     * @throws IllegalStateException when the holder or the view cannot be made
     */
    public static DeferredRegister.RegistryHolder<FluidType> fluidTypes() {
        DeferredRegister.RegistryHolder<FluidType> holder = fluidTypes;
        if (holder != null) {
            return holder;
        }
        synchronized (TYPES) {
            if (fluidTypes == null) {
                fluidTypes = registryHolder();
            }
            return fluidTypes;
        }
    }

    private static RegistryObject<FluidType> type(String name) {
        RegistryObject<FluidType> object = TYPES.computeIfAbsent(name, FluidTypesAdapter::registryObject);
        if (!object.isPresent()) {
            fill(object, holder(name));
        }
        return object;
    }

    private static Holder<FluidType> holder(String name) {
        return switch (name) {
            case "empty" -> NeoForgeMod.EMPTY_TYPE;
            case "water" -> NeoForgeMod.WATER_TYPE;
            case "lava" -> NeoForgeMod.LAVA_TYPE;
            default -> throw new IllegalArgumentException(name);
        };
    }

    /** Forge's {@code RegistryObject} of what {@code holder}, a named one, holds; without a value until it is bound. */
    static <T> RegistryObject<T> object(Holder<T> holder) {
        ResourceKey<T> key = holder.unwrapKey().orElseThrow();
        RegistryObject<T> object = registryObject(key);
        fill(object, holder);
        return object;
    }

    /** An empty {@code RegistryObject} named as NeoForge's type, made through Forge's private constructor. */
    private static RegistryObject<FluidType> registryObject(String name) {
        Identifier id = holder(name)
                .unwrapKey()
                .map(ResourceKey::identifier)
                .orElseGet(() -> Identifier.withDefaultNamespace(name));
        return registryObject(ResourceKey.create(NeoForgeRegistries.Keys.FLUID_TYPES, id));
    }

    private static <T> RegistryObject<T> registryObject(ResourceKey<T> key) {
        try {
            Constructor<?> constructor = RegistryObject.class.getDeclaredConstructor();
            constructor.setAccessible(true);
            @SuppressWarnings("unchecked")
            RegistryObject<T> object = (RegistryObject<T>) constructor.newInstance();
            set(object, "name", key.identifier());
            set(object, "key", key);
            return object;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Forge's RegistryObject for NeoForge's " + key + ": " + e, e);
        }
    }

    /** Fills {@code object} with {@code holder}'s value when NeoForge has registered it. */
    private static <T> void fill(RegistryObject<T> object, Holder<T> holder) {
        if (!holder.isBound() || object.isPresent()) {
            return;
        }
        Supplier<Holder<T>> supplier = () -> holder;
        try {
            Method update = RegistryObject.class.getDeclaredMethod("updateReference", Object.class, Supplier.class);
            update.setAccessible(true);
            update.invoke(object, holder.value(), supplier);
        } catch (InvocationTargetException e) {
            throw new IllegalStateException("Forge's RegistryObject.updateReference: " + e.getCause(), e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Forge's RegistryObject.updateReference: " + e, e);
        }
    }

    private static DeferredRegister.RegistryHolder<FluidType> registryHolder() {
        ResourceKey<Registry<FluidType>> key = NeoForgeRegistries.Keys.FLUID_TYPES;
        try {
            Constructor<?> constructor =
                    DeferredRegister.RegistryHolder.class.getDeclaredConstructor(ResourceKey.class);
            constructor.setAccessible(true);
            @SuppressWarnings("unchecked")
            DeferredRegister.RegistryHolder<FluidType> holder =
                    (DeferredRegister.RegistryHolder<FluidType>) constructor.newInstance(key);
            // The view implements the IForgeRegistry of this class's loader, as the hook looks it up from its caller.
            Object view = Class.forName(REGISTRY_HOOKS, true, FluidTypesAdapter.class.getClassLoader())
                    .getMethod("gameRegistry", Object.class)
                    .invoke(null, key);
            set(holder, "registry", view);
            return holder;
        } catch (InvocationTargetException e) {
            throw new IllegalStateException(
                    "Forge's ForgeRegistries.FLUID_TYPES as NeoForge's " + key + ": " + e.getCause(), e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Forge's ForgeRegistries.FLUID_TYPES as NeoForge's " + key + ": " + e, e);
        }
    }

    private static void set(Object target, String name, Object value) throws ReflectiveOperationException {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
