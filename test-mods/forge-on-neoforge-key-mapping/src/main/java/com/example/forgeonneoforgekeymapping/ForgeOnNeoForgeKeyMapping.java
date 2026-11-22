package com.example.forgeonneoforgekeymapping;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Forge on NeoForge, F-N3, client only: a Forge mod that registers a key mapping with Forge's {@code
 * RegisterKeyMappingsEvent} and, on the first client tick, finds it in the game's options.
 */
@Mod(ForgeOnNeoForgeKeyMapping.MOD_ID)
public final class ForgeOnNeoForgeKeyMapping {

    static final String MOD_ID = "forge_on_neoforge_key_mapping";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private final KeyMapping key =
            new KeyMapping("key." + MOD_ID + ".test", GLFW.GLFW_KEY_UNKNOWN, KeyMapping.Category.MISC);
    private final AtomicBoolean checked = new AtomicBoolean();

    public ForgeOnNeoForgeKeyMapping() {
        RegisterKeyMappingsEvent.BUS.addListener(event -> {
            event.register(key);
            LOGGER.info("[{}] RegisterKeyMappingsEvent received", MOD_ID);
        });
        TickEvent.ClientTickEvent.Post.BUS.addListener(event -> {
            if (checked.compareAndSet(false, true)) {
                boolean found = Arrays.asList(Minecraft.getInstance().options.keyMappings)
                        .contains(key);
                LOGGER.info("[{}] key mapping in the game's options: {}", MOD_ID, found);
            }
        });
        LOGGER.info("[{}] constructed", MOD_ID);
    }
}
