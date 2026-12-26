package net.fabricmc.fabric.api.menu.v1;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;

/** Compile-time stand-in for Fabric API's {@code ExtendedMenuProvider}; never packaged. */
public interface ExtendedMenuProvider<D> extends MenuProvider {

    D getScreenOpeningData(ServerPlayer player);
}
