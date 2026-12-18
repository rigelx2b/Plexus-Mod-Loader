package dev.plexusmodloader.compat.forge.adapter;

import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;

/**
 * MinecraftForge's patch makes every {@code ServerPlayer} an {@code IForgeServerPlayer}, whose {@code openMenu(provider,
 * extraData)} and {@code openMenu(provider, pos)} open a menu and send its extra data to the client for the menu type's
 * {@code IContainerFactory}. NeoForge's {@code ServerPlayer} has the same two methods from its own extension, returning
 * the menu's id ({@code javap}, Forge {@code 26.2-65.1.9}, NeoForge {@code 26.2.0.95}). The host renames Forge's
 * interface to {@code ServerPlayer} in a Forge mod's classes, and their calls come here ({@code ForgeMemberCalls},
 * ADR-0051 101). supermartijn642corelib opens its container screens this way.
 *
 * <p>Thread: the server thread, as the calls it answers.
 */
public final class ServerPlayerMenusAdapter implements ForgeAdapter {

    @Override
    public void install(AdapterHost host) {
        // Nothing to listen to: the calls come to openMenu.
    }

    /**
     * In place of Forge's {@code player.openMenu(provider, extraData)}: NeoForge's, whose buffer is a {@code
     * RegistryFriendlyByteBuf}, a {@code FriendlyByteBuf} as Forge's.
     */
    public static void openMenu(
            ServerPlayer player, MenuProvider provider, Consumer<? super FriendlyByteBuf> extraData) {
        player.openMenu(provider, extraData::accept);
    }

    /** In place of Forge's {@code player.openMenu(provider, pos)}: NeoForge's, which writes the position the same way. */
    public static void openMenu(ServerPlayer player, MenuProvider provider, BlockPos pos) {
        player.openMenu(provider, pos);
    }
}
