package dev.plexusmodloader.compat.forge.adapter;

import java.lang.reflect.Field;
import net.minecraft.client.particle.ParticleResources;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.bus.api.EventPriority;

/**
 * Forge's {@code RegisterParticleProvidersEvent} from NeoForge's event of that name: both are posted at the end of the
 * game's {@code ParticleResources.registerProviders}, while the game still constructs the object, so it is taken from
 * NeoForge's event, which has no getter for it.
 */
public final class ParticleProvidersAdapter implements ForgeAdapter {

    @Override
    public void install(AdapterHost host) {
        Field resources = resources();
        host.mod()
                .addListener(
                        EventPriority.NORMAL,
                        false,
                        net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent.class,
                        event -> {
                            try {
                                RegisterParticleProvidersEvent.BUS.post(
                                        new RegisterParticleProvidersEvent((ParticleResources) resources.get(event)));
                            } catch (IllegalAccessException e) {
                                throw new IllegalStateException(e);
                            }
                        });
    }

    private static Field resources() {
        for (Field field :
                net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent.class.getDeclaredFields()) {
            if (field.getType() == ParticleResources.class) {
                field.setAccessible(true);
                return field;
            }
        }
        throw new IllegalStateException("NeoForge's RegisterParticleProvidersEvent holds no ParticleResources");
    }
}
