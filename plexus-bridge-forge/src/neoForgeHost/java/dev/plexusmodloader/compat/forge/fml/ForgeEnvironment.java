package dev.plexusmodloader.compat.forge.fml;

import java.lang.invoke.MethodHandles;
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
 * <p>Each field is set through a static setter handle, which resolves that field only: reflection's {@code
 * getDeclaredField} would load the types of all of {@code FMLLoader}'s fields, among them Forge's access transformer
 * service, which is not among the loader libraries.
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
     * @throws IllegalStateException when Forge's {@code FMLLoader} cannot be linked or does not have the fields checked
     *     before launch
     */
    static synchronized void set(String dist, Path gameDirectory) {
        if (set) {
            return;
        }
        try {
            MethodHandles.Lookup lookup = MethodHandles.privateLookupIn(FMLLoader.class, MethodHandles.lookup());
            lookup.findStaticSetter(FMLLoader.class, "dist", Dist.class).invoke(Dist.valueOf(dist));
            lookup.findStaticSetter(FMLLoader.class, "gamePath", Path.class)
                    .invoke(gameDirectory.toAbsolutePath().normalize());
        } catch (Error e) {
            // LinkageError and ExceptionInInitializerError: a Forge release whose FMLLoader does not link here.
            throw new IllegalStateException(
                    "PLEXUS-COMPAT-229 Forge's FMLLoader does not load beside NeoForge's FML: " + e, e);
        } catch (Throwable e) {
            throw new IllegalStateException(
                    "PLEXUS-COMPAT-229 Forge's FMLLoader is not the one Plexus Mod Loader checked: " + e, e);
        }
        set = true;
    }
}
