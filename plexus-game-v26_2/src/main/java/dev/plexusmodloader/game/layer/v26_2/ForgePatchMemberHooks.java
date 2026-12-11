package dev.plexusmodloader.game.layer.v26_2;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.core.MappedRegistry;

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
}
