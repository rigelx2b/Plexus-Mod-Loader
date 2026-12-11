package dev.plexusmodloader.game.layer.v26_1.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.plexusmodloader.compat.bridge.HostLayerDefinitions;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * ADR-0051 63: the hook that takes the place of Forge's {@code Map.put} in {@code
 * ForgeHooksClient.registerLayerDefinition} hands the definition to the host ({@link HostLayerDefinitions}), with the
 * supplier itself (not called), and leaves Forge's map alone; without a host it fails instead of dropping it.
 */
class ForgeLayerDefinitionHooksTest {

    private static final ModelLayerLocation LOCATION =
            new ModelLayerLocation(Identifier.fromNamespaceAndPath("example", "glow_fish"), "main");

    @AfterEach
    void uninstall() {
        HostLayerDefinitions.uninstall();
    }

    @Test
    void theDefinitionGoesToTheHostWithItsSupplierUncalled() {
        List<Object> registered = new ArrayList<>();
        HostLayerDefinitions.install((location, supplier) -> {
            registered.add(location);
            registered.add(supplier);
        });
        Supplier<Object> supplier = () -> {
            throw new AssertionError("the supplier is called only when the game builds its model layers");
        };
        Map<Object, Object> forgeMap = new HashMap<>();

        assertNull(ForgeLayerDefinitionHooks.put(forgeMap, LOCATION, supplier));

        assertEquals(List.of(LOCATION, supplier), registered);
        assertTrue(forgeMap.isEmpty());
    }

    @Test
    void withoutAHostTheDefinitionIsNotDropped() {
        Map<Object, Object> forgeMap = new HashMap<>();
        Supplier<Object> supplier = Object::new;

        IllegalStateException thrown = assertThrows(
                IllegalStateException.class, () -> ForgeLayerDefinitionHooks.put(forgeMap, LOCATION, supplier));

        assertTrue(thrown.getMessage().contains("example:glow_fish"), thrown.getMessage());
    }
}
