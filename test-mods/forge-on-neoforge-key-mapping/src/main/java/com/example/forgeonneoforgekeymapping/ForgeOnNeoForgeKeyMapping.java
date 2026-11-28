package com.example.forgeonneoforgekeymapping;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.client.event.AddGuiOverlayLayersEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderNameTagEvent;
import net.minecraftforge.client.gui.overlay.ForgeLayeredDraw;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Forge on NeoForge, F-N3, client only: a Forge mod that registers a key mapping with Forge's {@code
 * RegisterKeyMappingsEvent} and, on the first client tick, finds it in the game's options. ADR-0051 49: it also adds a
 * client reload listener with Forge's {@code RegisterClientReloadListenersEvent}, which logs when the game's first
 * resource reload applies it, and a client command with Forge's {@code RegisterClientCommandsEvent}; once the player is
 * in a world it looks the command up in the game's commands and runs it with Forge's {@code
 * ClientCommandHandler.getSource()}. ADR-0051 52: it adds a GUI layer in Forge's {@code AddGuiOverlayLayersEvent} and
 * moves it below the effects layer, as Simple Voice Chat does, and logs when the HUD first draws it; and it logs each
 * Forge {@code RenderNameTagEvent} it gets for the NeoForge driver's name tags, numbered.
 */
@Mod(ForgeOnNeoForgeKeyMapping.MOD_ID)
public final class ForgeOnNeoForgeKeyMapping {

    static final String MOD_ID = "forge_on_neoforge_key_mapping";
    private static final String COMMAND = MOD_ID + "_test";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private final KeyMapping key =
            new KeyMapping("key." + MOD_ID + ".test", GLFW.GLFW_KEY_UNKNOWN, KeyMapping.Category.MISC);
    private final AtomicBoolean checked = new AtomicBoolean();
    private final AtomicBoolean commandChecked = new AtomicBoolean();
    private final AtomicBoolean layerDrawn = new AtomicBoolean();
    private final AtomicInteger nameTags = new AtomicInteger();
    private final AtomicReference<CommandDispatcher<CommandSourceStack>> clientCommands = new AtomicReference<>();

    public ForgeOnNeoForgeKeyMapping() {
        RegisterKeyMappingsEvent.BUS.addListener(event -> {
            event.register(key);
            LOGGER.info("[{}] RegisterKeyMappingsEvent received", MOD_ID);
        });
        RegisterClientReloadListenersEvent.BUS.addListener(event -> {
            event.registerReloadListener(new SimplePreparableReloadListener<String>() {
                @Override
                protected String prepare(ResourceManager manager, ProfilerFiller profiler) {
                    return "prepared";
                }

                @Override
                protected void apply(String prepared, ResourceManager manager, ProfilerFiller profiler) {
                    LOGGER.info("[{}] client reload listener applied: {}", MOD_ID, prepared);
                }
            });
            LOGGER.info("[{}] RegisterClientReloadListenersEvent received", MOD_ID);
        });
        RegisterClientCommandsEvent.BUS.addListener(event -> {
            event.getDispatcher().register(Commands.literal(COMMAND).executes(context -> {
                LOGGER.info(
                        "[{}] client command ran for {}",
                        MOD_ID,
                        context.getSource().getTextName());
                return 1;
            }));
            clientCommands.set(event.getDispatcher());
            LOGGER.info("[{}] RegisterClientCommandsEvent received", MOD_ID);
        });
        AddGuiOverlayLayersEvent.BUS.addListener(event -> {
            Identifier id = Identifier.fromNamespaceAndPath(MOD_ID, "test_layer");
            event.getLayeredDraw()
                    .add(id, (graphics, delta) -> {
                        if (layerDrawn.compareAndSet(false, true)) {
                            LOGGER.info("[{}] GUI layer {} drawn", MOD_ID, id);
                        }
                    })
                    .putBelow(ForgeLayeredDraw.VANILLA_ROOT, id, ForgeLayeredDraw.POTION_EFFECTS);
            LOGGER.info("[{}] AddGuiOverlayLayersEvent received", MOD_ID);
        });
        RenderNameTagEvent.BUS.addListener(event -> {
            String tag = event.getState().nameTag.getString();
            // Only the driver's name tags, numbered: a second event for one entity would shift the numbers.
            if (tag.startsWith("Driver ")) {
                LOGGER.info("[{}] RenderNameTagEvent {} for {}", MOD_ID, nameTags.incrementAndGet(), tag);
            }
        });
        TickEvent.ClientTickEvent.Post.BUS.addListener(event -> {
            Minecraft minecraft = Minecraft.getInstance();
            if (checked.compareAndSet(false, true)) {
                boolean found = Arrays.asList(minecraft.options.keyMappings).contains(key);
                LOGGER.info("[{}] key mapping in the game's options: {}", MOD_ID, found);
            }
            ClientPacketListener connection = minecraft.getConnection();
            CommandDispatcher<CommandSourceStack> dispatcher = clientCommands.get();
            if (minecraft.player != null
                    && connection != null
                    && dispatcher != null
                    && commandChecked.compareAndSet(false, true)) {
                boolean merged = connection.getCommands().getRoot().getChild(COMMAND) != null;
                LOGGER.info("[{}] client command in the game's commands: {}", MOD_ID, merged);
                try {
                    dispatcher.execute(COMMAND, ClientCommandHandler.getSource());
                } catch (CommandSyntaxException e) {
                    LOGGER.error("[{}] client command failed", MOD_ID, e);
                }
            }
        });
        LOGGER.info("[{}] constructed", MOD_ID);
    }
}
