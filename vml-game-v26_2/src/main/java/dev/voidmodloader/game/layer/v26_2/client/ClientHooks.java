package dev.voidmodloader.game.layer.v26_2.client;

import dev.voidmodloader.api.client.ClientEvents;
import dev.voidmodloader.api.client.ClientView;
import dev.voidmodloader.api.client.HudCanvas;
import dev.voidmodloader.api.client.ModScreen;
import dev.voidmodloader.api.entity.PlayerView;
import dev.voidmodloader.api.resource.ResourceId;
import dev.voidmodloader.api.world.WorldView;
import dev.voidmodloader.game.layer.v26_2.LayerState;
import dev.voidmodloader.game.layer.v26_2.Networking.VmlPayload;
import dev.voidmodloader.game.layer.v26_2.Views;
import dev.voidmodloader.game.layer.v26_2.content.VmlMenu;
import dev.voidmodloader.game.layer.v26_2.content.VmlMenus;
import dev.voidmodloader.game.layer.v26_2.entity.EntityInstaller;
import dev.voidmodloader.game.version.layer.ChannelEndpoint;
import dev.voidmodloader.game.version.layer.NativeDeclarations.HudLayerDeclaration;
import dev.voidmodloader.game.version.layer.NativeDeclarations.KeyBindingDeclaration;
import dev.voidmodloader.game.version.layer.NativeDeclarations.KeyState;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MenuType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Client-only hooks; only rules for the client side point here. */
public final class ClientHooks {

    private static final Logger LOGGER = LoggerFactory.getLogger("VML");
    private static final Map<String, KeyMapping.Category> CATEGORIES = new HashMap<>();
    private static final Set<String> FAILED_LAYERS = ConcurrentHashMap.newKeySet();
    private static volatile boolean keyMappingsAdded;
    private static volatile boolean hudReported;
    private static final Set<MenuType<?>> OPENED_MENUS = ConcurrentHashMap.newKeySet();

    private ClientHooks() {}

    /** Head of {@code Options.load()}: adds mod key bindings before saved bindings are read. */
    public static void onOptionsLoad(Options options) {
        if (keyMappingsAdded) {
            return;
        }
        LayerState.context().ifPresent(context -> {
            List<KeyBindingDeclaration> declarations = context.declarations().keyBindings();
            if (declarations.isEmpty()) {
                return;
            }
            List<KeyMapping> added = new ArrayList<>();
            for (KeyBindingDeclaration declaration : declarations) {
                KeyMapping.Category category = CATEGORIES.computeIfAbsent(
                        declaration.ownerModId(),
                        modId -> KeyMapping.Category.register(Identifier.fromNamespaceAndPath(modId, "keybinds")));
                KeyMapping mapping = new KeyMapping(
                        "key." + declaration.id().namespace() + "."
                                + declaration.id().path(),
                        declaration.defaultKey(),
                        category);
                declaration.bind().accept(new KeyState() {
                    @Override
                    public boolean isDown() {
                        return mapping.isDown();
                    }

                    @Override
                    public boolean consumeClick() {
                        return mapping.consumeClick();
                    }
                });
                added.add(mapping);
            }
            try {
                KeyMapping[] all = Arrays.copyOf(options.keyMappings, options.keyMappings.length + added.size());
                for (int i = 0; i < added.size(); i++) {
                    all[options.keyMappings.length + i] = added.get(i);
                }
                Field field = Options.class.getDeclaredField("keyMappings");
                field.setAccessible(true);
                field.set(options, all);
                keyMappingsAdded = true;
                LOGGER.info("[VML] Added {} mod key binding(s) to the controls", added.size());
            } catch (ReflectiveOperationException e) {
                LOGGER.error("[VML] VML-CLIENT-004 could not add mod key bindings to the controls", e);
            }
        });
    }

    /** Before the return of {@code Minecraft.tick()}. */
    public static void onClientTick(Minecraft minecraft) {
        LayerState.context().ifPresent(context -> {
            if (context.events().hasListeners(ClientEvents.TICK)) {
                ClientView view = new MinecraftView(minecraft);
                context.events().publish(ClientEvents.TICK, listener -> listener.onClientTick(view));
            }
        });
    }

    /** Before the return of {@code Hud.extractRenderState(GuiGraphicsExtractor, DeltaTracker)}. */
    public static void onHudRendered(Hud hud, GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || hud.isHidden()) {
            return;
        }
        LayerState.context().ifPresent(context -> {
            List<HudLayerDeclaration> layers = context.declarations().hudLayers();
            if (layers.isEmpty()) {
                return;
            }
            HudCanvas canvas = new Canvas(graphics, minecraft.font);
            for (HudLayerDeclaration layer : layers) {
                String id = layer.id().toString();
                if (FAILED_LAYERS.contains(id)) {
                    continue;
                }
                try {
                    layer.layer().render(canvas);
                } catch (RuntimeException | LinkageError e) {
                    FAILED_LAYERS.add(id);
                    LOGGER.error(
                            "[VML] VML-CLIENT-003 HUD layer {} of {} failed and is disabled",
                            id,
                            layer.ownerModId(),
                            e);
                }
            }
            if (!hudReported) {
                hudReported = true;
                LOGGER.info("[VML] Drawing {} mod HUD layer(s)", layers.size());
            }
        });
    }

    /** Head of {@code ClientPacketListener.handleCustomPayload(CustomPacketPayload)}. */
    public static boolean onClientPayload(ClientPacketListener listener, CustomPacketPayload payload) {
        if (!(payload instanceof VmlPayload vmlPayload)) {
            return false;
        }
        ChannelEndpoint endpoint =
                LayerState.channels().get(Views.id(vmlPayload.type().id()));
        if (endpoint != null) {
            Minecraft.getInstance().execute(() -> endpoint.receiveOnClient(vmlPayload.data()));
        }
        return true;
    }

    /**
     * Head of {@code MenuScreens.create}: opens the screen of a mod menu with its own layout; the
     * game's menus continue to the game's code.
     */
    public static boolean onCreateMenuScreen(MenuType<?> type, Minecraft minecraft, int containerId, Component title) {
        if (VmlMenus.layout(type) == null || minecraft.player == null) {
            return false;
        }
        Inventory inventory = minecraft.player.getInventory();
        VmlMenu menu = VmlMenus.createForClient(type, containerId, inventory);
        minecraft.player.containerMenu = menu;
        minecraft.gui.setScreen(new VmlContainerScreen(menu, inventory, title));
        if (OPENED_MENUS.add(type)) {
            LOGGER.info(
                    "[VML] Opened mod menu {} with {} slot(s)",
                    BuiltInRegistries.MENU.getKey(type),
                    menu.layout().slots().size());
        }
        return true;
    }

    /** Sends a packet over the client's connection. */
    public static void sendToServer(ServerboundCustomPayloadPacket packet) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null) {
            throw new IllegalStateException("Not connected to a server");
        }
        connection.send(packet);
    }

    private record MinecraftView(Minecraft minecraft) implements ClientView {

        @Override
        public Optional<PlayerView> player() {
            return Optional.ofNullable(minecraft.player).map(Views::player);
        }

        @Override
        public Optional<WorldView> world() {
            return Optional.ofNullable(minecraft.level).map(Views::world);
        }

        @Override
        public void showActionBar(String text) {
            if (minecraft.player != null) {
                minecraft.player.sendOverlayMessage(Component.literal(text));
            }
        }

        @Override
        public void openScreen(ModScreen screen) {
            minecraft.gui.setScreen(new VmlScreen(screen));
        }

        @Override
        public void closeScreen() {
            minecraft.gui.setScreen(null);
        }

        @Override
        public boolean isScreenOpen() {
            return minecraft.gui.screen() != null;
        }
    }

    record Canvas(GuiGraphicsExtractor graphics, Font font) implements HudCanvas {

        @Override
        public int width() {
            return graphics.guiWidth();
        }

        @Override
        public int height() {
            return graphics.guiHeight();
        }

        @Override
        public int textWidth(String text) {
            return font.width(text);
        }

        @Override
        public void drawText(String text, int x, int y, int argb) {
            graphics.text(font, text, x, y, argb, true);
        }

        @Override
        public void fill(int x1, int y1, int x2, int y2, int argb) {
            graphics.fill(x1, y1, x2, y2, argb);
        }
    }

    /** Before the return of {@code EntityRenderers.createEntityRenderers}: adds renderers for mod mobs. */
    public static Map<EntityType<?>, EntityRenderer<?, ?>> onCreateEntityRenderers(
            EntityRendererProvider.Context context, Map<EntityType<?>, EntityRenderer<?, ?>> renderers) {
        Map<EntityType<?>, ResourceId> textures = EntityInstaller.textures();
        Set<EntityType<?>> projectiles = EntityInstaller.projectileTypes();
        if (textures.isEmpty() && projectiles.isEmpty()) {
            return renderers;
        }
        Map<EntityType<?>, EntityRenderer<?, ?>> all = new HashMap<>(renderers);
        textures.forEach((type, texture) -> all.put(type, new VmlHumanoidRenderer(context, Views.id(texture))));
        projectiles.forEach(type -> all.put(type, new ThrownItemRenderer<>(context)));
        LOGGER.info("[VML] Added {} mod entity renderer(s)", textures.size() + projectiles.size());
        return Map.copyOf(all);
    }
}
