package dev.plexusmodloader.compat.forge.adapter;

import net.minecraftforge.client.event.EntityRenderersEvent;
import net.neoforged.bus.api.EventPriority;

/**
 * Forge's {@code EntityRenderersEvent.RegisterRenderers} and {@code RegisterLayerDefinitions} from NeoForge's events of
 * those names. Both loaders post them once from {@code initClientHooks}, layers first. Forge's methods register with the
 * game's own {@code EntityRenderers} and {@code BlockEntityRenderers}, and with Forge's map of layer definitions, which
 * the host hands on to NeoForge's (ADR-0051 63).
 */
public final class EntityRenderersAdapter implements ForgeAdapter {

    @Override
    public void install(AdapterHost host) {
        host.mod()
                .addListener(
                        EventPriority.NORMAL,
                        false,
                        net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterLayerDefinitions.class,
                        event -> EntityRenderersEvent.RegisterLayerDefinitions.BUS.post(
                                new EntityRenderersEvent.RegisterLayerDefinitions()));
        host.mod()
                .addListener(
                        EventPriority.NORMAL,
                        false,
                        net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers.class,
                        event -> EntityRenderersEvent.RegisterRenderers.BUS.post(
                                new EntityRenderersEvent.RegisterRenderers()));
    }
}
