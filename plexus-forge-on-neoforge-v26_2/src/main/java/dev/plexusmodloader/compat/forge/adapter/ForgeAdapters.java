package dev.plexusmodloader.compat.forge.adapter;

import java.util.List;
import java.util.function.Consumer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Installs the adapters the pre-launch check found to fit ({@code ForgeAdapterCheck} in {@code plexus-bridge-forge}).
 * Called by the NeoForge host when the first Forge mod is constructed.
 */
public final class ForgeAdapters {

    private static boolean installed;

    private ForgeAdapters() {}

    /**
     * Installs {@code names} once; later calls do nothing.
     *
     * @param names the adapters' simple class names
     * @param modBus the mod bus of the Forge mod being constructed
     * @throws IllegalStateException when an adapter cannot be installed, which fails the mod's construction: the Forge
     *     mods that need it were already let in
     */
    public static synchronized void install(
            List<String> names, IEventBus modBus, boolean client, Consumer<String> log) {
        if (installed) {
            return;
        }
        installed = true;
        AdapterHost host = new AdapterHost(NeoForge.EVENT_BUS, modBus, client, log);
        for (String name : names) {
            try {
                Class<?> adapter = Class.forName(ForgeAdapters.class.getPackageName() + "." + name);
                ((ForgeAdapter) adapter.getDeclaredConstructor().newInstance()).install(host);
            } catch (ReflectiveOperationException | LinkageError e) {
                throw new IllegalStateException("The Forge adapter " + name + " could not be installed: " + e, e);
            }
        }
        log.accept("Forge on NeoForge: " + names.size() + " Forge API adapter(s) installed: " + names
                + " (experimental, ADR-0051 81)");
    }
}
