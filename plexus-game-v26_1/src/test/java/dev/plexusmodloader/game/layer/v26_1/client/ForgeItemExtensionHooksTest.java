package dev.plexusmodloader.game.layer.v26_1.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.plexusmodloader.compat.bridge.HostItemExtensions;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Forge on NeoForge (ADR-0051 decision 66): the redirected {@code getRenderPropertiesInternal()} of Forge's {@code
 * IClientItemExtensions.of(Item)} asks the host ({@link HostItemExtensions}) for the item's extensions.
 */
class ForgeItemExtensionHooksTest {

    @AfterEach
    void uninstall() {
        HostItemExtensions.uninstall();
    }

    @Test
    void theExtensionsComeFromTheHost() {
        Object extensions = new Object();
        List<Object> asked = new ArrayList<>();
        HostItemExtensions.install(item -> {
            asked.add(item);
            return item == null ? extensions : null;
        });

        assertSame(extensions, ForgeItemExtensionHooks.renderProperties(null));
        assertEquals(1, asked.size());
        assertNull(asked.getFirst());
    }

    @Test
    void withoutAHostTheLookupFails() {
        assertThrows(IllegalStateException.class, () -> ForgeItemExtensionHooks.renderProperties(null));
    }
}
