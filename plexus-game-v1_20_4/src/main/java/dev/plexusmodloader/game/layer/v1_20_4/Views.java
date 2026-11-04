package dev.plexusmodloader.game.layer.v1_20_4;

import dev.plexusmodloader.api.data.DataTree;
import dev.plexusmodloader.api.resource.ResourceId;
import dev.plexusmodloader.api.world.StoredData;
import dev.plexusmodloader.api.world.WorldView;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.level.Level;

/** Converts between game objects and the Native API's views and value types in 1.20.4. */
public final class Views {

    private static final Map<Level, Map<ResourceId, StoredData>> LEVEL_STORAGES = new ConcurrentHashMap<>();

    private Views() {}

    public static WorldView world(Level level) {
        return (WorldView) Proxy.newProxyInstance(
                WorldView.class.getClassLoader(), new Class<?>[] {WorldView.class}, (proxy, method, args) -> {
                    String name = method.getName();
                    if ("dimension".equals(name)) {
                        return ResourceId.of(
                                level.dimension().location().getNamespace(),
                                level.dimension().location().getPath());
                    }
                    if ("isClientSide".equals(name)) {
                        return level.isClientSide();
                    }
                    if ("gameTime".equals(name)) {
                        return level.getGameTime();
                    }
                    if ("storage".equals(name)
                            && args != null
                            && args.length >= 1
                            && args[0] instanceof ResourceId id) {
                        return LEVEL_STORAGES
                                .computeIfAbsent(level, k -> new ConcurrentHashMap<>())
                                .computeIfAbsent(id, k -> new StoredData() {
                                    private final DataTree tree = DataTree.create();

                                    @Override
                                    public DataTree data() {
                                        return tree;
                                    }

                                    @Override
                                    public void markChanged() {}
                                });
                    }
                    if (method.getReturnType().equals(boolean.class)) {
                        return false;
                    }
                    if (method.getReturnType().equals(int.class)) {
                        return 0;
                    }
                    if (method.getReturnType().equals(long.class)) {
                        return 0L;
                    }
                    if (method.getReturnType().equals(Optional.class)) {
                        return Optional.empty();
                    }
                    if (method.getReturnType().equals(List.class)) {
                        return List.of();
                    }
                    return null;
                });
    }
}
