package com.example.forgeonneoforgeconfig;

import java.lang.reflect.Method;
import java.util.Optional;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

/**
 * Forge on NeoForge, F-N6, client only: the mod's config screen, registered as Forge mods do, on its context. In work
 * queued in client setup it asks NeoForge for the screen the way NeoForge's mod list does ({@code
 * IConfigScreenFactory.getForMod} with the mod's NeoForge mod info, then {@code createScreen}), by reflection, as a
 * Forge mod does not compile against NeoForge.
 */
final class ForgeOnNeoForgeConfigScreen {

    static final String TITLE = "Forge on NeoForge Config settings";

    private ForgeOnNeoForgeConfigScreen() {}

    static void register(FMLJavaModLoadingContext context) {
        context.registerExtensionPoint(
                ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory((minecraft, parent) -> new Settings(parent)));
        // On the main thread after client setup, as NeoForge's mod list would ask (and through Forge's enqueueWork).
        FMLClientSetupEvent.getBus(context.getModBusGroup())
                .addListener(event -> event.enqueueWork(ForgeOnNeoForgeConfigScreen::fromNeoForge));
    }

    /** The screen. */
    static final class Settings extends Screen {

        final Screen parent;

        Settings(Screen parent) {
            super(Component.literal(TITLE));
            this.parent = parent;
        }
    }

    private static void fromNeoForge() {
        try {
            Class<?> modList = Class.forName("net.neoforged.fml.ModList");
            Object list = modList.getMethod("get").invoke(null);
            Optional<?> container = (Optional<?>)
                    modList.getMethod("getModContainerById", String.class).invoke(list, ForgeOnNeoForgeConfig.MOD_ID);
            Object info =
                    method(container.orElseThrow().getClass(), "getModInfo").invoke(container.get());
            Class<?> factoryType = Class.forName("net.neoforged.neoforge.client.gui.IConfigScreenFactory");
            Optional<?> factory = (Optional<?>) method(factoryType, "getForMod").invoke(null, info);
            if (factory.isEmpty()) {
                ForgeOnNeoForgeConfig.log("NeoForge's mod list gets no config screen");
                return;
            }
            Object screen = method(factoryType, "createScreen").invoke(factory.get(), container.get(), null);
            ForgeOnNeoForgeConfig.log("NeoForge's mod list gets the config screen: "
                    + ((Screen) screen).getTitle().getString());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Method method(Class<?> type, String name) throws NoSuchMethodException {
        for (Method method : type.getMethods()) {
            if (method.getName().equals(name)) {
                return method;
            }
        }
        throw new NoSuchMethodException(type.getName() + "." + name);
    }
}
