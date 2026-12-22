package dev.plexusmodloader.game.layer.v26_2;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.MappedRegistry;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.chunk.ChunkAccess;

/**
 * Forge on NeoForge (ADR-0051 decision 50): the hooks a Forge mod's call of a member MinecraftForge's patches add is
 * rewritten to, as the mod's classes load (the Forge bridge's {@code ForgePatchMemberRules}, from the table {@code
 * ForgePatchMembers}). Each calls NeoForge's member of the same effect, which the vanilla game this layer is compiled
 * against does not have, so it is looked up by name the first time.
 *
 * <p>Thread: any, as the member it calls.
 */
public final class ForgePatchMemberHooks {

    private ForgePatchMemberHooks() {}

    private static final class Unfreeze {
        static final MethodHandle UNFREEZE;

        static {
            try {
                UNFREEZE = MethodHandles.publicLookup()
                        .findVirtual(
                                MappedRegistry.class, "unfreeze", MethodType.methodType(void.class, boolean.class));
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }
    }

    /**
     * MinecraftForge's {@code MappedRegistry.unfreeze()}: NeoForge's {@code unfreeze(true)}, which also sets the
     * registry's tags back to unbound, as Forge's does.
     *
     * @throws ExceptionInInitializerError when this game's {@code MappedRegistry} has no {@code unfreeze(boolean)}; the
     *     link check leaves such a mod out first
     */
    public static void unfreeze(MappedRegistry<?> registry) {
        try {
            Unfreeze.UNFREEZE.invoke(registry, true);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }

    /** NeoForge's getters of the container screen's place and size; client only, so loaded by the first call of one. */
    private static final class ContainerScreen {
        static final MethodHandle LEFT = getter("getLeftPos", "getGuiLeft");
        static final MethodHandle TOP = getter("getTopPos", "getGuiTop");
        static final MethodHandle WIDTH = getter("getImageWidth", "getXSize");
        static final MethodHandle HEIGHT = getter("getImageHeight", "getYSize");

        /** NeoForge's getter by its newer name, or the older one, which is also Forge's. */
        private static MethodHandle getter(String name, String olderName) {
            MethodType type = MethodType.methodType(int.class);
            try {
                return MethodHandles.publicLookup().findVirtual(AbstractContainerScreen.class, name, type);
            } catch (NoSuchMethodException e) {
                try {
                    return MethodHandles.publicLookup().findVirtual(AbstractContainerScreen.class, olderName, type);
                } catch (ReflectiveOperationException older) {
                    throw new ExceptionInInitializerError(older);
                }
            } catch (IllegalAccessException e) {
                throw new ExceptionInInitializerError(e);
            }
        }

        // Object: this class also loads on a server, where the verifier would load the screens to check a subclass.
        static int read(MethodHandle getter, Object screen) {
            try {
                return (int) getter.invoke(screen);
            } catch (RuntimeException | Error e) {
                throw e;
            } catch (Throwable e) {
                throw new IllegalStateException(e);
            }
        }
    }

    /** MinecraftForge's {@code AbstractContainerScreen.getGuiLeft()}: the container's left edge on the screen. */
    public static int getGuiLeft(AbstractContainerScreen<?> screen) {
        return ContainerScreen.read(ContainerScreen.LEFT, screen);
    }

    /** MinecraftForge's {@code AbstractContainerScreen.getGuiTop()}: the container's top edge on the screen. */
    public static int getGuiTop(AbstractContainerScreen<?> screen) {
        return ContainerScreen.read(ContainerScreen.TOP, screen);
    }

    /** MinecraftForge's {@code AbstractContainerScreen.getXSize()}: the container's width on the screen. */
    public static int getXSize(AbstractContainerScreen<?> screen) {
        return ContainerScreen.read(ContainerScreen.WIDTH, screen);
    }

    /** MinecraftForge's {@code AbstractContainerScreen.getYSize()}: the container's height on the screen. */
    public static int getYSize(AbstractContainerScreen<?> screen) {
        return ContainerScreen.read(ContainerScreen.HEIGHT, screen);
    }

    /** {@link #getGuiLeft(AbstractContainerScreen)}, for a call that names {@code InventoryScreen}. */
    public static int getGuiLeft(InventoryScreen screen) {
        return ContainerScreen.read(ContainerScreen.LEFT, screen);
    }

    /** {@link #getGuiTop(AbstractContainerScreen)}, for a call that names {@code InventoryScreen}. */
    public static int getGuiTop(InventoryScreen screen) {
        return ContainerScreen.read(ContainerScreen.TOP, screen);
    }

    /** {@link #getXSize(AbstractContainerScreen)}, for a call that names {@code InventoryScreen}. */
    public static int getXSize(InventoryScreen screen) {
        return ContainerScreen.read(ContainerScreen.WIDTH, screen);
    }

    /** {@link #getYSize(AbstractContainerScreen)}, for a call that names {@code InventoryScreen}. */
    public static int getYSize(InventoryScreen screen) {
        return ContainerScreen.read(ContainerScreen.HEIGHT, screen);
    }

    /** {@link #getGuiLeft(AbstractContainerScreen)}, for a call that names {@code CreativeModeInventoryScreen}. */
    public static int getGuiLeft(CreativeModeInventoryScreen screen) {
        return ContainerScreen.read(ContainerScreen.LEFT, screen);
    }

    /** {@link #getGuiTop(AbstractContainerScreen)}, for a call that names {@code CreativeModeInventoryScreen}. */
    public static int getGuiTop(CreativeModeInventoryScreen screen) {
        return ContainerScreen.read(ContainerScreen.TOP, screen);
    }

    /** {@link #getXSize(AbstractContainerScreen)}, for a call that names {@code CreativeModeInventoryScreen}. */
    public static int getXSize(CreativeModeInventoryScreen screen) {
        return ContainerScreen.read(ContainerScreen.WIDTH, screen);
    }

    /** {@link #getYSize(AbstractContainerScreen)}, for a call that names {@code CreativeModeInventoryScreen}. */
    public static int getYSize(CreativeModeInventoryScreen screen) {
        return ContainerScreen.read(ContainerScreen.HEIGHT, screen);
    }

    /** NeoForge's {@code ChunkAccess.getLevel()}, which the vanilla game this layer is compiled against does not have. */
    private static final class ChunkLevel {
        static final MethodHandle GET_LEVEL;

        static {
            try {
                GET_LEVEL = MethodHandles.publicLookup()
                        .findVirtual(ChunkAccess.class, "getLevel", MethodType.methodType(Level.class));
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }
    }

    /**
     * MinecraftForge's {@code ChunkAccess.getWorldForge()} (ADR-0051 138): NeoForge's {@code getLevel()}, the level of a
     * loaded chunk and {@code null} for any other chunk, as Forge's.
     *
     * @throws ExceptionInInitializerError when this game's {@code ChunkAccess} has no {@code getLevel()}; the link check
     *     leaves such a mod out first
     */
    public static LevelAccessor getWorldForge(ChunkAccess chunk) {
        try {
            return (Level) ChunkLevel.GET_LEVEL.invoke(chunk);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }
}
