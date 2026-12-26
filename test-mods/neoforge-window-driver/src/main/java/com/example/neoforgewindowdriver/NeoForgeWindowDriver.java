package com.example.neoforgewindowdriver;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.Window;
import com.mojang.brigadier.ParseResults;
import java.lang.reflect.Field;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Plays a fixed script in a client window, for Forge on NeoForge runs that need the game itself to open screens, craft
 * and chat (ADR-0051 74): it opens the inventory, crafts oak planks in its grid, hovers an item, sends a chat message and
 * opens the advancements screen, with a screenshot after each ({@code screenshots/driver-*.png}).
 *
 * <p>The half on the server of the world (single player, or the host of a LAN world) gives each player that joins the
 * items of the script, and answers the script's chat message with a system message and an advancement.
 *
 * <p>With {@code -Dneoforge_window_driver.lanPort=<port>} the world's own client plays no script: it opens the world to
 * LAN, without Mojang accounts, for a second client that does.
 *
 * <p>Thread: the client thread; the server half runs its commands on the server thread.
 */
@Mod(value = NeoForgeWindowDriver.MOD_ID, dist = Dist.CLIENT)
public final class NeoForgeWindowDriver {

    static final String MOD_ID = "neoforge_window_driver";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    private static final String MESSAGE = "hello from the window driver";
    private static final Integer LAN_PORT = Integer.getInteger(MOD_ID + ".lanPort");

    private int ticks;

    public NeoForgeWindowDriver() {
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> tick());
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class, NeoForgeWindowDriver::playerJoined);
        NeoForge.EVENT_BUS.addListener(ServerChatEvent.class, NeoForgeWindowDriver::chatted);
    }

    private static void playerJoined(PlayerEvent.PlayerLoggedInEvent event) {
        MinecraftServer server = event.getEntity().level().getServer();
        String name = event.getEntity().getGameProfile().name();
        LOGGER.info("[{}] {} joined the world's server", MOD_ID, name);
        run(server, "gamemode survival " + name);
        run(server, "clear " + name);
        run(server, "give " + name + " minecraft:oak_log 4");
        run(server, "give " + name + " minecraft:diamond_sword[enchantments={\"minecraft:sharpness\":5}]");
    }

    private static void chatted(ServerChatEvent event) {
        MinecraftServer server = event.getPlayer().level().getServer();
        String name = event.getPlayer().getGameProfile().name();
        LOGGER.info("[{}] the server got the chat message '{}' from {}", MOD_ID, event.getRawText(), name);
        run(server, "tellraw " + name + " \"system message from the window driver\"");
        run(server, "advancement grant " + name + " only minecraft:story/mine_diamond");
    }

    private static void run(MinecraftServer server, String command) {
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
    }

    /**
     * Opens the world to LAN. 26.3's publish command has no game mode argument ({@code javap}); the form with one is
     * tried first and kept where it parses.
     */
    private static void publish(MinecraftServer server) {
        server.execute(() -> {
            CommandSourceStack source = server.createCommandSourceStack();
            String withGameMode = "publish false survival " + LAN_PORT;
            ParseResults<CommandSourceStack> parsed =
                    server.getCommands().getDispatcher().parse(withGameMode, source);
            boolean fits =
                    !parsed.getReader().canRead() && parsed.getExceptions().isEmpty();
            server.getCommands().performPrefixedCommand(source, fits ? withGameMode : "publish false " + LAN_PORT);
        });
    }

    private void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null) {
            return;
        }
        ticks++;
        if (LAN_PORT != null) {
            MinecraftServer server = minecraft.getSingleplayerServer();
            if (ticks == 20 && server != null) {
                // Development players have no Mojang account, so the LAN server must not ask for one.
                server.setUsesAuthentication(false);
                publish(server);
            } else if (ticks == 40) {
                LOGGER.info("[{}] the world is open to LAN: {}", MOD_ID, server != null && server.isPublished());
            }
            return;
        }
        switch (ticks) {
            case 40 -> minecraft.setScreenAndShow(new InventoryScreen(player));
            case 60 -> screenshot(minecraft, "driver-1-inventory.png");
            case 70 -> putLogInGrid(minecraft, player);
            case 90 -> {
                click(minecraft, player, 0, ContainerInput.QUICK_MOVE);
                LOGGER.info("[{}] took the crafted item", MOD_ID);
            }
            case 100 -> hover(minecraft, player, Items.DIAMOND_SWORD);
            case 120 -> screenshot(minecraft, "driver-2-crafted-tooltip.png");
            case 130 -> player.closeContainer();
            case 140 -> player.connection.sendChat(MESSAGE);
            case 180 -> screenshot(minecraft, "driver-3-chat-advancement.png");
            case 260 -> screenshot(minecraft, "driver-4-after-advancement.png");
            case 270 -> minecraft.setScreenAndShow(new AdvancementsScreen(player.connection.getAdvancements()));
            case 300 -> screenshot(minecraft, "driver-5-advancements.png");
            case 310 -> {
                minecraft.setScreenAndShow(null);
                LOGGER.info("[{}] script played", MOD_ID);
            }
            default -> {}
        }
    }

    private static void putLogInGrid(Minecraft minecraft, LocalPlayer player) {
        Slot log = slotWith(player, Items.OAK_LOG);
        if (log == null) {
            LOGGER.error("[{}] no oak log in the inventory", MOD_ID);
            return;
        }
        click(minecraft, player, log.index, ContainerInput.PICKUP);
        click(minecraft, player, 1, ContainerInput.PICKUP);
    }

    private static Slot slotWith(LocalPlayer player, Item item) {
        return player.inventoryMenu.slots.stream()
                .filter(slot -> slot.getItem().is(item))
                .findFirst()
                .orElse(null);
    }

    private static void click(Minecraft minecraft, LocalPlayer player, int slot, ContainerInput input) {
        minecraft.gameMode.handleContainerInput(player.inventoryMenu.containerId, slot, 0, input, player);
    }

    /** Puts the game's mouse position over {@code item}'s slot, without moving the system's cursor. */
    private static void hover(Minecraft minecraft, LocalPlayer player, Item item) {
        Slot slot = slotWith(player, item);
        Screen screen = screenOf(minecraft);
        if (slot == null || !(screen instanceof AbstractContainerScreen<?>)) {
            LOGGER.error("[{}] nothing to hover: slot {}, screen {}", MOD_ID, slot, screen);
            return;
        }
        try {
            Window window = minecraft.getWindow();
            double x = field(AbstractContainerScreen.class, "leftPos").getInt(screen) + slot.x + 8;
            double y = field(AbstractContainerScreen.class, "topPos").getInt(screen) + slot.y + 8;
            field(MouseHandler.class, "xpos")
                    .setDouble(minecraft.mouseHandler, x * window.getScreenWidth() / window.getGuiScaledWidth());
            field(MouseHandler.class, "ypos")
                    .setDouble(minecraft.mouseHandler, y * window.getScreenHeight() / window.getGuiScaledHeight());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("the mouse position cannot be set", e);
        }
    }

    /** The open screen: a field of Minecraft on 26.1, a method of its Gui from 26.2 on. */
    private static Screen screenOf(Minecraft minecraft) {
        try {
            return (Screen) Minecraft.class.getField("screen").get(minecraft);
        } catch (NoSuchFieldException e) {
            try {
                return (Screen) minecraft.gui.getClass().getMethod("screen").invoke(minecraft.gui);
            } catch (ReflectiveOperationException inner) {
                throw new IllegalStateException("no open screen on this Minecraft version", inner);
            }
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void screenshot(Minecraft minecraft, String name) {
        Screenshot.grab(minecraft.gameDirectory, name, renderTarget(minecraft), 1, message -> {});
        LOGGER.info("[{}] screenshot {}", MOD_ID, name);
    }

    /** The game's main render target: a method of Minecraft up to 26.2, of its game renderer on 26.3. */
    private static RenderTarget renderTarget(Minecraft minecraft) {
        try {
            return (RenderTarget)
                    Minecraft.class.getMethod("getMainRenderTarget").invoke(minecraft);
        } catch (NoSuchMethodException e) {
            try {
                return (RenderTarget) minecraft
                        .gameRenderer
                        .getClass()
                        .getMethod("mainRenderTarget")
                        .invoke(minecraft.gameRenderer);
            } catch (ReflectiveOperationException inner) {
                throw new IllegalStateException("no main render target on this Minecraft version", inner);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("cannot read the main render target", e);
        }
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
