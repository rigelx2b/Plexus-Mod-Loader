package dev.plexusmodloader.compat.forge;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Opens NeoForge's registries for other loaders' mods while their initialization runs (ADR-0026 31), as {@link
 * ForgeRegistryOpening} does for Forge. Fabric mods register blocks, items and the like straight into the game's
 * registries from {@code onInitialize}; NeoForge lets mods add to them only during its {@code RegisterEvent}, for which
 * its {@code CommonModLoader} calls {@code GameData.unfreezeData()}, posts the events and calls {@code
 * GameData.freezeData()} (which binds unbound tags to empty, freezes and takes NeoForge's frozen snapshot). The same two
 * calls run here around the other loaders' initialization, and the root registry (where Fabric's registry builder adds
 * new registries) is unfrozen and frozen with them. When the registries are not frozen (NeoForge's own registration is
 * running), nothing changes.
 *
 * <p>NeoForge's and Minecraft's classes are reached through reflection, from the game class loader (checked with {@code
 * javap} on NeoForge 26.2.0.93 and 26.1.0.19-beta: {@code GameData.unfreezeData}/{@code freezeData}, {@code
 * MappedRegistry.frozen}/{@code unfreeze(boolean)}/{@code freeze}, {@code BuiltInRegistries.REGISTRY}/{@code ITEM}; on
 * 21.1.265 and 20.4.253 the same, with {@code unfreeze()} for {@code unfreeze(boolean)}).
 * Thread: the game's main thread, at Minecraft's mod initialization point.
 */
@ApiStability(StabilityLevel.INTERNAL)
public final class NeoForgeRegistryOpening {

    private NeoForgeRegistryOpening() {}

    /** Runs {@code initialization} with NeoForge's registries open for registration. */
    public static void run(ClassLoader game, Runnable initialization) throws ReflectiveOperationException {
        Class<?> gameData = Class.forName("net.neoforged.neoforge.registries.GameData", true, game);
        Class<?> builtIn = Class.forName("net.minecraft.core.registries.BuiltInRegistries", true, game);
        Class<?> mapped = Class.forName("net.minecraft.core.MappedRegistry", true, game);
        Field frozen = mapped.getDeclaredField("frozen");
        frozen.setAccessible(true);
        Method unfreeze = unfreeze(mapped);
        Method freeze = mapped.getMethod("freeze");
        Object root = builtIn.getField("REGISTRY").get(null);
        Object items = builtIn.getField("ITEM").get(null);
        if (!mapped.isInstance(items) || !frozen.getBoolean(items)) {
            initialization.run();
            return;
        }
        boolean rootFrozen = mapped.isInstance(root) && frozen.getBoolean(root);
        if (rootFrozen) {
            if (unfreeze.getParameterCount() == 1) {
                // false: the root keeps its tags, which freezeData does not bind again for it.
                unfreeze.invoke(root, false);
            } else {
                unfreeze.invoke(root);
            }
        }
        gameData.getMethod("unfreezeData").invoke(null);
        try {
            initialization.run();
        } finally {
            gameData.getMethod("freezeData").invoke(null);
            if (rootFrozen && !frozen.getBoolean(root)) {
                freeze.invoke(root);
            }
            renumberBlockStates(game);
        }
    }

    /**
     * Gives the block states their IDs again from 0. Freezing bakes the block registry a second time, and NeoForge's bake
     * adds every block state to the block state ID map without clearing it (only the registry's clear does), so after
     * the first opening each state's ID is the state count higher than before: the IDs no longer fit the chunk sections'
     * global palette, which sizes itself by the state count, and differ from a dedicated server's or a client's that
     * applied a server's registries. {@code RegistryManager.revertToFrozen()} applies NeoForge's frozen snapshot, just
     * taken by {@code freezeData} with the new entries in it, to the synced registries: each is cleared (which clears the
     * map), refilled with the same IDs and frozen. NeoForge's {@code Minecraft.disconnect} calls it whenever a client
     * leaves a world. Checked with {@code javap} on NeoForge 26.1.0.19-beta, 26.1.1.15-beta, 26.1.2.122, 26.2.0.93,
     * 26.3.0.98 and 21.1.267; a NeoForge without the method (20.4 was not checked) keeps the IDs as they are.
     */
    private static void renumberBlockStates(ClassLoader game) throws ReflectiveOperationException {
        Method revert;
        try {
            revert = Class.forName("net.neoforged.neoforge.registries.RegistryManager", true, game)
                    .getMethod("revertToFrozen");
        } catch (NoSuchMethodException absent) {
            return;
        }
        revert.invoke(null);
    }

    /**
     * {@code MappedRegistry.unfreeze(boolean)} (NeoForge 26.x), or {@code unfreeze()} (NeoForge 21.1 and 20.4, which only
     * clears {@code frozen}; checked with {@code javap} on their patched games).
     */
    private static Method unfreeze(Class<?> mapped) throws NoSuchMethodException {
        try {
            return mapped.getMethod("unfreeze", boolean.class);
        } catch (NoSuchMethodException older) {
            return mapped.getMethod("unfreeze");
        }
    }
}
