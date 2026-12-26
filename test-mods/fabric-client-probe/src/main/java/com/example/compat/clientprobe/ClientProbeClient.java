package com.example.compat.clientprobe;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MenuAccess;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.material.Fluids;

/**
 * Checks Fabric API's client hooks in a client world, one log line each, so a run alone and a run next to NeoForge
 * (where Plexus Mod Loader runs its host modules, ADR-0031) can be compared: an item tooltip line ({@code
 * ItemTooltipCallback}), screen init and extract events ({@code ScreenEvents}), an extended menu the server opens for the
 * player with its opening data and its screen ({@code ExtendedMenuType}, {@code MenuScreens.register} as Fabric mods
 * call it), the water fluid render handler ({@code FluidRenderingRegistry}), a streamed sound's audio stream ({@code
 * FabricSoundInstance.getAudioStream}) and whether block breaking goes on when the held stack of a tool that allows it
 * changes ({@code FabricItem.allowContinuingBlockBreaking}, asked through the game mode's {@code sameDestroyTarget}).
 */
public final class ClientProbeClient implements ClientModInitializer {

    private static final String TOOLTIP = "fabric_client_probe tooltip";

    private final AtomicInteger screensInitialised = new AtomicInteger();
    private final AtomicInteger screensExtracted = new AtomicInteger();
    private final AtomicInteger audioStreams = new AtomicInteger();
    private int ticks;

    @Override
    public void onInitializeClient() {
        ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
            if (stack.is(Items.STICK)) {
                lines.add(Component.literal(TOOLTIP));
            }
        });
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            screensInitialised.incrementAndGet();
            ScreenEvents.afterExtract(screen)
                    .register(
                            (extracted, graphics, mouseX, mouseY, tickProgress) -> screensExtracted.incrementAndGet());
        });
        registerScreen();
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(Minecraft minecraft) {
        if (minecraft.level == null || minecraft.player == null) {
            return;
        }
        switch (++ticks) {
            case 20 -> {
                List<Component> lines = new ItemStack(Items.STICK)
                        .getTooltipLines(Item.TooltipContext.of(minecraft.level), minecraft.player, TooltipFlag.NORMAL);
                boolean found = lines.stream().anyMatch(line -> line.getString().equals(TOOLTIP));
                System.out.println(ClientProbeMod.PREFIX + "tooltip of minecraft:stick has the probe's line: " + found);
                System.out.println(ClientProbeMod.PREFIX + "FluidRenderingRegistry has a handler for minecraft:water: "
                        + (FluidRenderingRegistry.get(Fluids.WATER) != null));
            }
            case 30 -> openMenu(minecraft);
            case 40 -> minecraft.getSoundManager().play(new ProbeSound());
            case 80 -> {
                boolean open = minecraft.gui.screen() instanceof SampleScreen screen
                        && screen.getMenu().getType() == ClientProbeMod.SAMPLE;
                System.out.println(ClientProbeMod.PREFIX + "client made the extended menu with opening data "
                        + ClientProbeMod.CLIENT_DATA.get() + " and opened its screen: " + open);
                if (minecraft.gui.screen() instanceof SampleScreen) {
                    minecraft.player.closeContainer();
                }
                System.out.println(ClientProbeMod.PREFIX + "ScreenEvents.AFTER_INIT ran: "
                        + (screensInitialised.get() > 0) + ", afterExtract ran: " + (screensExtracted.get() > 0));
                System.out.println(ClientProbeMod.PREFIX + "streamed sound asked FabricSoundInstance.getAudioStream: "
                        + (audioStreams.get() > 0));
            }
            case 90 -> {
                System.out.println(ClientProbeMod.PREFIX + "breaking goes on when the held probe tool changes: "
                        + breakingGoesOn(minecraft, new ItemStack(ClientProbeMod.tool)));
                System.out.println(ClientProbeMod.PREFIX + "breaking goes on when a held wooden pickaxe changes: "
                        + breakingGoesOn(minecraft, new ItemStack(Items.WOODEN_PICKAXE)));
            }
            default -> {}
        }
    }

    /**
     * Whether the client's game mode keeps breaking a block that it started with {@code started} in hand when the hand
     * then holds the same item with another name: {@code MultiPlayerGameMode.sameDestroyTarget}, read through reflection
     * with the breaking state set as {@code startDestroyBlock} leaves it. The hand and the state are restored.
     */
    private static boolean breakingGoesOn(Minecraft minecraft, ItemStack started) {
        MultiPlayerGameMode gameMode = minecraft.gameMode;
        Inventory inventory = minecraft.player.getInventory();
        int slot = inventory.getSelectedSlot();
        ItemStack held = inventory.getItem(slot);
        BlockPos pos = minecraft.player.blockPosition().below();
        try {
            Field destroyBlockPos = MultiPlayerGameMode.class.getDeclaredField("destroyBlockPos");
            Field destroyingItem = MultiPlayerGameMode.class.getDeclaredField("destroyingItem");
            Method sameDestroyTarget = MultiPlayerGameMode.class.getDeclaredMethod("sameDestroyTarget", BlockPos.class);
            destroyBlockPos.setAccessible(true);
            destroyingItem.setAccessible(true);
            sameDestroyTarget.setAccessible(true);
            Object oldPos = destroyBlockPos.get(gameMode);
            Object oldItem = destroyingItem.get(gameMode);
            ItemStack changed = started.copy();
            changed.set(DataComponents.CUSTOM_NAME, Component.literal("changed"));
            inventory.setItem(slot, changed);
            destroyBlockPos.set(gameMode, pos);
            destroyingItem.set(gameMode, started);
            try {
                return (boolean) sameDestroyTarget.invoke(gameMode, pos);
            } finally {
                destroyBlockPos.set(gameMode, oldPos);
                destroyingItem.set(gameMode, oldItem);
                inventory.setItem(slot, held);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("MultiPlayerGameMode's breaking state cannot be read", e);
        }
    }

    private static void openMenu(Minecraft minecraft) {
        IntegratedServer server = minecraft.getSingleplayerServer();
        if (server == null) {
            System.out.println(ClientProbeMod.PREFIX + "no integrated server; the menu is not opened");
            return;
        }
        java.util.UUID id = minecraft.player.getUUID();
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) {
                player.openMenu(new ClientProbeMod.SampleProvider());
            }
        });
    }

    /**
     * {@code MenuScreens.register(type, constructor)}, which Fabric API's class tweaker makes accessible to Fabric mods;
     * the stand-in-free build calls it through reflection, with a proxy for the screen constructor interface.
     */
    private static void registerScreen() {
        try {
            Class<?> constructorType = Class.forName("net.minecraft.client.gui.screens.MenuScreens$ScreenConstructor");
            Object constructor = Proxy.newProxyInstance(
                    constructorType.getClassLoader(), new Class<?>[] {constructorType}, (proxy, method, args) -> {
                        if (method.getName().equals("create") && args != null && args.length == 3) {
                            return new SampleScreen(
                                    (ClientProbeMod.SampleMenu) args[0], (Inventory) args[1], (Component) args[2]);
                        }
                        if (method.isDefault()) {
                            return java.lang.reflect.InvocationHandler.invokeDefault(proxy, method, args);
                        }
                        return switch (method.getName()) {
                            case "hashCode" -> System.identityHashCode(proxy);
                            case "equals" -> proxy == args[0];
                            case "toString" -> "fabric_client_probe screen constructor";
                            default -> throw new UnsupportedOperationException(method.toString());
                        };
                    });
            Method register = MenuScreens.class.getDeclaredMethod(
                    "register", net.minecraft.world.inventory.MenuType.class, constructorType);
            register.setAccessible(true);
            register.invoke(null, ClientProbeMod.SAMPLE, constructor);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("MenuScreens.register cannot be called", e);
        }
    }

    /** A screen for the sample menu, without widgets. */
    static final class SampleScreen extends Screen implements MenuAccess<ClientProbeMod.SampleMenu> {

        private final ClientProbeMod.SampleMenu menu;

        SampleScreen(ClientProbeMod.SampleMenu menu, Inventory inventory, Component title) {
            super(title);
            this.menu = menu;
        }

        @Override
        public ClientProbeMod.SampleMenu getMenu() {
            return menu;
        }
    }

    /**
     * A quiet music disc, which the sound engine streams: Fabric API's {@code FabricSoundInstance.getAudioStream}, which
     * this overrides, loads its stream.
     */
    private final class ProbeSound extends AbstractSoundInstance {

        ProbeSound() {
            super(SoundEvents.MUSIC_DISC_CAT.value(), SoundSource.RECORDS, RandomSource.create());
            this.volume = 0.05F;
        }

        // Overrides FabricSoundInstance.getAudioStream, which Fabric API injects into SoundInstance.
        public CompletableFuture<AudioStream> getAudioStream(
                SoundBufferLibrary library, Identifier id, boolean repeatInstantly) {
            audioStreams.incrementAndGet();
            return library.getStream(id, repeatInstantly);
        }
    }
}
