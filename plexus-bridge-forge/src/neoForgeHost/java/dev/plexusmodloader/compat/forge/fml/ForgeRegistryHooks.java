package dev.plexusmodloader.compat.forge.fml;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Forge on NeoForge, F-N4 (ADR-0051): what Forge's own classes call in place of members MinecraftForge's patch adds to
 * Minecraft and NeoForge's game does not have. The host's patch of Forge's {@code universal} jar ({@code
 * ForgeRegistryObjectPatch} in the Forge bridge) points Forge's call here; its patch of Forge's {@code ForgeRegistries}
 * ({@code ForgeRegistriesPatch}) points that class's registry set-up here, in place of Forge's own registries.
 *
 * <p>Thread: any; the field is resolved once.
 */
public final class ForgeRegistryHooks {

    private static final String MAPPED_REGISTRY = "net.minecraft.core.MappedRegistry";
    private static final String INTRUSIVE_HOLDERS = "unregisteredIntrusiveHolders";
    private static final String FORGE_REGISTRY = "net.minecraftforge.registries.IForgeRegistry";

    private static final String FORGE_REGISTRIES = "net.minecraftforge.registries.ForgeRegistries";

    /** The view in each {@code IForgeRegistry} field of Forge's {@code ForgeRegistries}, by registry key. */
    private static final Map<Object, Object> VIEWS = new ConcurrentHashMap<>();

    private static volatile Field intrusiveHolders;

    private ForgeRegistryHooks() {}

    /**
     * MinecraftForge's {@code MappedRegistry.isIntrusive()}: whether {@code registry} (a {@code MappedRegistry}) still
     * takes intrusive holders, that is, its {@code unregisteredIntrusiveHolders} is not {@code null}. NeoForge's game has
     * the same field.
     *
     * @throws IllegalStateException when the field is not there (another Minecraft release)
     */
    public static boolean isIntrusive(Object registry) {
        try {
            return field(registry.getClass()).get(registry) != null;
        } catch (ReflectiveOperationException | RuntimeException e) {
            throw new IllegalStateException(MAPPED_REGISTRY + "." + INTRUSIVE_HOLDERS + ": " + e, e);
        }
    }

    /**
     * In place of Forge's {@code ForgeRegistries.init()}, called from {@code ForgeRegistries}' static initializer: does
     * nothing. Forge's would make Forge's own registries ({@code GameData.init()}), apart from the game's; the game has
     * already bootstrapped, and {@code ForgeRegistries.Keys} initializes itself when it is read.
     */
    public static void initForgeRegistries() {}

    /**
     * In place of Forge's {@code ForgeRegistries.active(ResourceKey)}, called from {@code ForgeRegistries}' static
     * initializer for each of its {@code IForgeRegistry} fields: a view of the game's registry under {@code key} ({@code
     * ForgeRegistryView}), which finds that registry the first time a member needs it. The view implements the {@code
     * IForgeRegistry} of the calling {@code ForgeRegistries}' class loader; the patch casts the result to it. With the
     * adapters' stand-in for Forge's {@code ForgeRegistry}, the view is behind one of those ({@link
     * ForgeStandIns#registry}, ADR-0051 140), so that a Forge mixin moved to it finds itself in the field.
     *
     * @throws IllegalStateException when that class loader has no {@code IForgeRegistry}
     */
    public static Object gameRegistry(Object key) {
        Class<?> caller = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE)
                .getCallerClass();
        try {
            Class<?> forgeRegistry = Class.forName(FORGE_REGISTRY, false, caller.getClassLoader());
            return VIEWS.computeIfAbsent(
                    key,
                    registry -> ForgeStandIns.registry(
                            caller.getClassLoader(),
                            forgeRegistry,
                            ForgeRegistryView.of(forgeRegistry, registry),
                            registry));
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(FORGE_REGISTRY + " from " + caller.getName() + ": " + e, e);
        }
    }

    /**
     * The body of Forge's {@code RegisterEvent.getForgeRegistry()} ({@code ForgeRegisterEventPatch}, ADR-0051 77): the
     * view in the field of Forge's {@code ForgeRegistries} for the registry {@code key}, the same object, as mods compare
     * the two; {@code null} when no field has that registry. MinecraftForge answers {@code null} for a registry it does
     * not manage too; the registries it manages without such a field (data component types) differ here.
     *
     * @throws IllegalStateException when the calling event's class loader has no {@code ForgeRegistries}
     */
    public static Object forgeRegistry(Object key) {
        Class<?> caller = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE)
                .getCallerClass();
        try {
            // Its initializer makes the views.
            Class.forName(FORGE_REGISTRIES, true, caller.getClassLoader());
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(FORGE_REGISTRIES + " from " + caller.getName() + ": " + e, e);
        }
        return VIEWS.get(key);
    }

    /**
     * The body of Forge's {@code DataPackRegistryEvent.NewRegistry.dataPackRegistry} methods ({@code
     * ForgeDataPackRegistryPatch}, ADR-0051 57): adds the registry {@code key} with {@code codec} and {@code networkCodec}
     * (or {@code null}) to the NeoForge event the Forge event {@code event} is posted for ({@link ForgeNewRegistries}).
     */
    public static void dataPackRegistry(Object event, Object key, Object codec, Object networkCodec) {
        ForgeNewRegistries.add(event, key, codec, networkCodec);
    }

    private static Field field(Class<?> type) throws NoSuchFieldException {
        Field field = intrusiveHolders;
        if (field != null) {
            return field;
        }
        for (Class<?> owner = type; owner != null; owner = owner.getSuperclass()) {
            if (owner.getName().equals(MAPPED_REGISTRY)) {
                field = owner.getDeclaredField(INTRUSIVE_HOLDERS);
                field.setAccessible(true);
                intrusiveHolders = field;
                return field;
            }
        }
        throw new NoSuchFieldException(type.getName() + " is not a " + MAPPED_REGISTRY);
    }
}
