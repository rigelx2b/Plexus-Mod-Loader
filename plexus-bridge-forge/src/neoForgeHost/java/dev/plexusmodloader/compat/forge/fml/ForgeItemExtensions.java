package dev.plexusmodloader.compat.forge.fml;

import dev.plexusmodloader.compat.bridge.HostItemExtensions;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Forge on NeoForge, ADR-0051 decision 66: installs the host of {@link HostItemExtensions} in a client game, which
 * answers Forge's {@code IClientItemExtensions.of(Item)} from NeoForge's {@code IClientItemExtensions.of(Item)} (the
 * extensions NeoForge mods register with {@code RegisterClientExtensionsEvent}). When NeoForge answers its default, the
 * host answers {@code null}, and Forge's {@code of} its own default. Otherwise it answers a view of NeoForge's extensions
 * as Forge's interface, one per NeoForge extensions object (kept, as NeoForge keeps those): {@code getFont} calls NeoForge's with the font context of the
 * same name (both have {@code ITEM_COUNT}, {@code TOOLTIP} and {@code SELECTED_ITEM_NAME}, javap on the five 26.x
 * releases); every other member is Forge's default. The scope lets a Forge mod use only {@code of}, {@code getFont} and
 * {@code DEFAULT} ({@code ForgeOnNeoForgeScope.ITEM_EXTENSIONS}).
 *
 * <p>Classes are found by name in the game class loader and used through {@link MethodHandles#publicLookup()}.
 *
 * <p>Thread: {@link #install} on FML's construct stage, before the Forge mods are constructed; the host on the thread
 * that looks the extensions up.
 */
final class ForgeItemExtensions {

    static final String NEOFORGE_EXTENSIONS = "net.neoforged.neoforge.client.extensions.common.IClientItemExtensions";
    static final String FORGE_EXTENSIONS = "net.minecraftforge.client.extensions.common.IClientItemExtensions";
    static final String ITEM = "net.minecraft.world.item.Item";

    private static boolean installed;

    private final Class<?> forge;
    private final Class<?> neoForgeContext;
    private final MethodHandle neoForgeOf;
    private final MethodHandle neoForgeFont;
    private final Object neoForgeDefault;
    private final Map<Object, Object> views = Collections.synchronizedMap(new IdentityHashMap<>());

    private ForgeItemExtensions(ClassLoader game) throws ReflectiveOperationException {
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        Class<?> neoForge = Class.forName(NEOFORGE_EXTENSIONS, true, game);
        forge = Class.forName(FORGE_EXTENSIONS, false, game);
        Class<?> item = Class.forName(ITEM, false, game);
        neoForgeContext = Class.forName(NEOFORGE_EXTENSIONS + "$FontContext", true, game);
        Class<?> stack = Class.forName("net.minecraft.world.item.ItemStack", false, game);
        Class<?> font = Class.forName("net.minecraft.client.gui.Font", false, game);
        neoForgeOf = lookup.findStatic(neoForge, "of", MethodType.methodType(neoForge, item))
                .asType(MethodType.methodType(Object.class, Object.class));
        neoForgeFont = lookup.findVirtual(neoForge, "getFont", MethodType.methodType(font, stack, neoForgeContext))
                .asType(MethodType.methodType(Object.class, Object.class, Object.class, Object.class));
        neoForgeDefault = neoForge.getField("DEFAULT").get(null);
    }

    /**
     * Installs the host once. When NeoForge's members are not found the reason is logged and no host is installed, so
     * the game layer's hook fails at the first lookup instead of answering Forge's default.
     */
    static synchronized void install(ClassLoader game, Consumer<String> log) {
        if (installed) {
            return;
        }
        installed = true;
        ForgeItemExtensions extensions;
        try {
            extensions = new ForgeItemExtensions(game);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            log.accept("Forge on NeoForge: NeoForge's client item extensions cannot be reached in this release (" + e
                    + "); a Forge mod that looks them up fails (ADR-0051 66)");
            return;
        }
        HostItemExtensions.install(extensions::of);
        log.accept("Forge on NeoForge: Forge's client item extensions answered from NeoForge's (experimental,"
                + " ADR-0051 66)");
    }

    private Object of(Object item) {
        Object neoForge;
        try {
            neoForge = (Object) neoForgeOf.invokeExact(item);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
        if (neoForge == null || neoForge == neoForgeDefault) {
            return null;
        }
        return views.computeIfAbsent(neoForge, this::view);
    }

    private Object view(Object neoForge) {
        InvocationHandler handler = (proxy, method, arguments) -> switch (method.getName()) {
            case "getFont" -> {
                if (method.getParameterCount() != 2 || !(arguments[1] instanceof Enum<?> context)) {
                    yield InvocationHandler.invokeDefault(proxy, method, arguments);
                }
                yield (Object) neoForgeFont.invokeExact(neoForge, arguments[0], neoForgeContext(context.name()));
            }
            case "equals" -> proxy == arguments[0];
            case "hashCode" -> System.identityHashCode(proxy);
            case "toString" -> "Forge's view of NeoForge's client item extensions " + neoForge;
            default -> InvocationHandler.invokeDefault(proxy, method, arguments);
        };
        return Proxy.newProxyInstance(forge.getClassLoader(), new Class<?>[] {forge}, handler);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private Object neoForgeContext(String name) {
        return Enum.valueOf((Class) neoForgeContext, name);
    }
}
