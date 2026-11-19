package dev.plexusmodloader.compat.forge.fml;

import java.lang.reflect.Field;
import java.nio.file.Path;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLLoader;

/**
 * Forge on NeoForge (ADR-0051): the side and game directory Forge mods read ({@code FMLEnvironment.dist}, {@code
 * FMLLoader.getDist()}, {@code FMLLoader.getGamePath()}). MinecraftForge's launch sets them in private static fields of
 * Forge's {@code FMLLoader}, in Forge's {@code fmlloader} jar among the loader libraries; that launch does not run here,
 * so the host sets the same two fields from NeoForge's side and game directory before FML starts, and before anything
 * reads Forge's {@code FMLEnvironment}, which copies the side once. The fields were checked before launch ({@code
 * ForgeEnvironmentCheck}); every other part of Forge's launch state stays unset.
 *
 * <p>Thread: the launching thread, before FML starts; set once.
 */
final class ForgeEnvironment {

    private static boolean set;

    private ForgeEnvironment() {}

    /**
     * Sets Forge's side to {@code dist} (NeoForge's side by name, {@code CLIENT} or {@code DEDICATED_SERVER}) and Forge's
     * game directory to {@code gameDirectory}, once.
     *
     * @throws IllegalStateException when Forge's {@code FMLLoader} does not have the fields checked before launch
     */
    static synchronized void set(String dist, Path gameDirectory) {
        if (set) {
            return;
        }
        try {
            write("dist", Dist.valueOf(dist));
            write("gamePath", gameDirectory.toAbsolutePath().normalize());
        } catch (ReflectiveOperationException | IllegalArgumentException e) {
            throw new IllegalStateException(
                    "PLEXUS-COMPAT-229 Forge's FMLLoader is not the one Plexus Mod Loader checked: " + e, e);
        }
        set = true;
    }

    private static void write(String name, Object value) throws ReflectiveOperationException {
        Field field = FMLLoader.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(null, value);
    }
}
