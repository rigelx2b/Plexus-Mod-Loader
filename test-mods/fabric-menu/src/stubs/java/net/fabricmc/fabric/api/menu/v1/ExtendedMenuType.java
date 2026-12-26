package net.fabricmc.fabric.api.menu.v1;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;

/**
 * Compile-time stand-in for Fabric API's {@code ExtendedMenuType}; never packaged. The real class extends {@code
 * MenuType}, whose constructor the vanilla game hides (Fabric API widens it), so the stand-in does not.
 */
public class ExtendedMenuType<T extends AbstractContainerMenu, D> {

    public ExtendedMenuType(
            ExtendedFactory<T, D> factory, StreamCodec<? super RegistryFriendlyByteBuf, D> streamCodec) {
        throw new UnsupportedOperationException("stub");
    }

    @FunctionalInterface
    public interface ExtendedFactory<T extends AbstractContainerMenu, D> {
        T create(int containerId, Inventory inventory, D data);
    }
}
