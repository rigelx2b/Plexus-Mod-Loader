package dev.plexusmodloader.compat.forge.adapter;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.neoforged.neoforge.network.IContainerFactory;

/**
 * A Forge mod's menu factory on NeoForge (ADR-0051 105). The host renames Forge's {@code IContainerFactory} to
 * NeoForge's in a Forge mod's classes, and a class or a lambda that implemented Forge's implements this interface in
 * its place ({@code ForgeClassRenames.INTERFACES} and {@code lambdaDescriptor} in the bridge API). Its own {@code
 * create} with Forge's buffer, Forge's method, implements {@link #create(int, Inventory, FriendlyByteBuf)}; NeoForge's
 * {@link #create(int, Inventory, RegistryFriendlyByteBuf)}, which NeoForge calls with the extra data of a menu opened
 * from the server, passes the buffer on to it.
 *
 * <p>Thread: as the factory's own {@code create}, on the client's main thread when NeoForge opens a menu.
 *
 * @param <T> the menu
 */
public interface ForgeContainerFactory<T extends AbstractContainerMenu> extends IContainerFactory<T> {

    /** Forge's {@code create}: the menu {@code id} for {@code inventory}, read from {@code data}. */
    T create(int id, Inventory inventory, FriendlyByteBuf data);

    /** NeoForge's {@code create}: Forge's with the same buffer. */
    @Override
    default T create(int id, Inventory inventory, RegistryFriendlyByteBuf data) {
        return create(id, inventory, (FriendlyByteBuf) data);
    }
}
