package dev.plexusmodloader.compat.forge.adapter;

import java.util.List;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.client.resources.model.cuboid.CuboidModel;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.UnbakedModelLoader;

/**
 * Model {@code loader} values that Forge mods read inside the game's {@code CuboidModel$Deserializer}, registered with
 * NeoForge so that their files reach that deserializer as on Forge (ADR-0051 117).
 *
 * <p>Forge reads a model's {@code loader} key inside {@code CuboidModel$Deserializer.deserialize}
 * ({@code ForgeHooksClient.deserializeBlockModelGeometry}, from {@code getElements}), so a Forge mod's Mixin at the head
 * of that method sees the file first. NeoForge reads the key one step earlier, in
 * {@code UnbakedModelParser$Deserializer.deserialize}: a value no loader is registered for throws
 * {@code JsonParseException} unless the key is an object with {@code optional}, and only a file without the key goes on
 * to {@code CuboidModel$Deserializer}. Each value here gets a loader that does what NeoForge does for a file without the
 * key, {@code context.deserialize(json, CuboidModel.class)}.
 *
 * <p>The values are those of Forge mods, not of Forge's API, as no Forge class names them:
 *
 * <ul>
 *   <li>{@code fusion:model}: fusion's {@code CuboidModelDeserializerMixin} claims, at the head of
 *       {@code CuboidModel$Deserializer.deserialize}, a file whose {@code loader} is the string {@code fusion:model}.
 * </ul>
 *
 * <p>In a launch without that mod, a file with that value is read as a plain model instead of failing.
 */
public final class CuboidModelLoadersAdapter implements ForgeAdapter {

    /** The {@code loader} values, read as {@code CuboidModel$Deserializer} reads them on Forge. */
    static final List<Identifier> LOADERS = List.of(Identifier.fromNamespaceAndPath("fusion", "model"));

    @Override
    public void install(AdapterHost host) {
        UnbakedModelLoader<UnbakedModel> cuboid =
                (json, context) -> context.<CuboidModel>deserialize(json, CuboidModel.class);
        host.mod().addListener(EventPriority.NORMAL, false, ModelEvent.RegisterLoaders.class, event -> {
            for (Identifier loader : LOADERS) {
                event.register(loader, cuboid);
            }
        });
    }
}
