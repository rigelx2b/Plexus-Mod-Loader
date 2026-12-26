package dev.plexusmodloader.compat.forge.adapter;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraftforge.registries.DeferredRegister;

/**
 * Makes the holders that stand in for the registries in Forge's {@code ForgeRegistries} which NeoForge has under its own
 * key (ADR-0051 103, 169). A holder's registry is the host's view of NeoForge's registry ({@code
 * ForgeRegistryHooks.gameRegistry} in the Forge bridge's host), the same view Forge's {@code
 * RegisterEvent.getForgeRegistry()} answers for it.
 *
 * <p>Thread: any.
 */
final class ForgeRegistryHolders {

    private static final String REGISTRY_HOOKS = "dev.plexusmodloader.compat.forge.fml.ForgeRegistryHooks";

    private ForgeRegistryHolders() {}

    /**
     * A new holder for NeoForge's registry {@code key}.
     *
     * @throws IllegalStateException when the holder or the view cannot be made
     */
    static <T> DeferredRegister.RegistryHolder<T> of(ResourceKey<Registry<T>> key) {
        try {
            Constructor<?> constructor =
                    DeferredRegister.RegistryHolder.class.getDeclaredConstructor(ResourceKey.class);
            constructor.setAccessible(true);
            @SuppressWarnings("unchecked")
            DeferredRegister.RegistryHolder<T> holder =
                    (DeferredRegister.RegistryHolder<T>) constructor.newInstance(key);
            // The view implements the IForgeRegistry of this class's loader, as the hook looks it up from its caller.
            Object view = Class.forName(REGISTRY_HOOKS, true, ForgeRegistryHolders.class.getClassLoader())
                    .getMethod("gameRegistry", Object.class)
                    .invoke(null, key);
            Field registry = DeferredRegister.RegistryHolder.class.getDeclaredField("registry");
            registry.setAccessible(true);
            registry.set(holder, view);
            return holder;
        } catch (InvocationTargetException e) {
            throw new IllegalStateException("Forge's holder of NeoForge's " + key + ": " + e.getCause(), e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Forge's holder of NeoForge's " + key + ": " + e, e);
        }
    }
}
