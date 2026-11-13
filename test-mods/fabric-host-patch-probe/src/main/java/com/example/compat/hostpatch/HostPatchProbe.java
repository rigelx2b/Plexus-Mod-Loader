package com.example.compat.hostpatch;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Exercises Fabric API features whose mixins meet members MinecraftForge's patch added or changed, the way Fabric API
 * itself uses them, and prints what happens (checked by {@code corpusFabricForge}). The game and Fabric API are
 * reached by reflection, so the probe needs neither to compile. Each check that cannot run prints why instead: since
 * ADR-0030 a Fabric API module whose mixins cannot work as written on Forge's patch is not loaded, so its check prints
 * that its classes are missing (in the corpus, {@code fabric-tag-api-v1}, {@code fabric-object-builder-api-v1} and {@code
 * fabric-data-generation-api-v1}).
 *
 * <ul>
 *   <li>{@code fabric-networking-api-v1}: casts a server packet listener to {@code ServerCommonPacketListenerImplAccessor}
 *       and calls {@code getConnection()} (Forge added that method) and {@code getServer()} (Mixin generates it).
 *   <li>{@code fabric-tag-api-v1}: the item tag {@code plexus_host_patch_probe:removals} lists stone, dirt and sand,
 *       removes sand with Forge's {@code "remove"} and dirt with Fabric's {@code "fabric:remove"}; only stone stays when
 *       both work.
 *   <li>{@code fabric-object-builder-api-v1}: casts {@code AttributeSupplier.builder()} to {@code
 *       AttributeSupplierBuilderAccessor} and calls {@code getBuilder()}, whose field Forge changed to another type.
 *   <li>{@code fabric-data-generation-api-v1}: whether {@code Advancement$Builder} implements {@code
 *       FabricAdvancementBuilder}; and (Fabric API 26.3) removes apples from a new {@code TagBuilder} through {@code
 *       FabricTagBuilder.removeElement}, then reads Fabric's {@code getRemovals()} and the host's own removal list
 *       ({@code getRemoveEntries()}, which Forge 26.3 adds with its {@code remove(TagEntry)}).
 *   <li>{@code fabric-resource-loader-v0}: whether the probe's own data file ({@code
 *       data/plexus_host_patch_probe/tags/item/removals.json}) is in the server's resources, that is whether the
 *       Fabric API build in use (a host's, such as Forgified Fabric API next to NeoForge 21.1) made a pack of this
 *       Fabric mod.
 * </ul>
 */
public final class HostPatchProbe {

    private static final String PREFIX = "[plexus_host_patch_probe] ";

    private HostPatchProbe() {}

    /** Runs every check; {@code server} is the running {@code MinecraftServer}. */
    public static void run(Object server) {
        ClassLoader loader = server.getClass().getClassLoader();
        check("fabric-networking-api-v1", () -> networking(server, loader));
        check("fabric-tag-api-v1", () -> tags(loader));
        check("fabric-object-builder-api-v1", () -> attributes(loader));
        check("fabric-data-generation-api-v1", () -> advancements(loader));
        check("fabric-data-generation-api-v1", () -> tagRemovals(loader));
        check("fabric-lifecycle-events-v1", () -> blockEntityReplaced(server, loader));
        check("fabric-resource-loader-v0", () -> ownData(server, loader));
    }

    private interface Check {
        String run() throws ReflectiveOperationException;
    }

    private static void check(String module, Check check) {
        String result;
        try {
            result = check.run();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            result = "failed: " + e;
        }
        System.out.println(PREFIX + module + ": " + result);
    }

    private static String networking(Object server, ClassLoader loader) throws ReflectiveOperationException {
        Class<?> common = Class.forName("net.minecraft.server.network.ServerCommonPacketListenerImpl", false, loader);
        Class<?> accessor = Class.forName(
                "net.fabricmc.fabric.mixin.networking.accessor.ServerCommonPacketListenerImplAccessor", false, loader);
        boolean implemented = accessor.isAssignableFrom(common);
        // A game packet listener with a connection and the server, without a client: allocated, fields set.
        Object listener =
                allocate(Class.forName("net.minecraft.server.network.ServerGamePacketListenerImpl", false, loader));
        Object connection = allocate(Class.forName("net.minecraft.network.Connection", false, loader));
        set(common, listener, "connection", connection);
        set(common, listener, "server", server);
        Object viaAccessor = accessor.cast(listener);
        Object gotConnection = accessor.getMethod("getConnection").invoke(viaAccessor);
        Object gotServer = accessor.getMethod("getServer").invoke(viaAccessor);
        return "ServerCommonPacketListenerImpl implements ServerCommonPacketListenerImplAccessor: " + implemented
                + "; getConnection() is the listener's connection: " + (gotConnection == connection)
                + "; getServer() is the listener's server: " + (gotServer == server);
    }

    private static String tags(ClassLoader loader) throws ReflectiveOperationException {
        Class<?> identifier = Class.forName("net.minecraft.resources.Identifier", false, loader);
        Class<?> resourceKey = Class.forName("net.minecraft.resources.ResourceKey", false, loader);
        Class<?> tagKey = Class.forName("net.minecraft.tags.TagKey", false, loader);
        Class<?> registry = Class.forName("net.minecraft.core.Registry", false, loader);
        Class<?> holder = Class.forName("net.minecraft.core.Holder", false, loader);
        Object items = Class.forName("net.minecraft.core.registries.BuiltInRegistries", true, loader)
                .getField("ITEM")
                .get(null);
        Object itemsKey = Class.forName("net.minecraft.core.registries.Registries", true, loader)
                .getField("ITEM")
                .get(null);
        Object id = identifier.getMethod("parse", String.class).invoke(null, "plexus_host_patch_probe:removals");
        Object key = tagKey.getMethod("create", resourceKey, identifier).invoke(null, itemsKey, id);
        List<String> entries = new ArrayList<>();
        for (Object entry :
                (Iterable<?>) registry.getMethod("getTagOrEmpty", tagKey).invoke(items, key)) {
            Object item = holder.getMethod("value").invoke(entry);
            entries.add(
                    String.valueOf(registry.getMethod("getKey", Object.class).invoke(items, item)));
        }
        entries.sort(null);
        return "tag plexus_host_patch_probe:removals = " + entries;
    }

    private static String attributes(ClassLoader loader) throws ReflectiveOperationException {
        Class<?> builder =
                Class.forName("net.minecraft.world.entity.ai.attributes.AttributeSupplier$Builder", false, loader);
        Class<?> accessor = Class.forName(
                "net.fabricmc.fabric.mixin.object.builder.AttributeSupplierBuilderAccessor", false, loader);
        Object created = Class.forName("net.minecraft.world.entity.ai.attributes.AttributeSupplier", true, loader)
                .getMethod("builder")
                .invoke(null);
        String prefix = "AttributeSupplier$Builder implements AttributeSupplierBuilderAccessor: "
                + accessor.isAssignableFrom(builder) + "; getBuilder() ";
        try {
            Object result = accessor.getMethod("getBuilder").invoke(accessor.cast(created));
            return prefix + "returns "
                    + (result == null ? "null" : result.getClass().getName());
        } catch (InvocationTargetException e) {
            return prefix + "throws " + e.getCause().getClass().getSimpleName() + ": "
                    + e.getCause().getMessage();
        }
    }

    private static String advancements(ClassLoader loader) throws ReflectiveOperationException {
        Class<?> builder = Class.forName("net.minecraft.advancements.Advancement$Builder", false, loader);
        Class<?> fabric =
                Class.forName("net.fabricmc.fabric.api.datagen.v1.advancement.FabricAdvancementBuilder", false, loader);
        Method save = fabric.getMethod(
                "save", Consumer.class, Class.forName("net.minecraft.resources.Identifier", false, loader));
        Method resolved = builder.getMethod(save.getName(), save.getParameterTypes());
        return "Advancement$Builder implements FabricAdvancementBuilder: " + fabric.isAssignableFrom(builder)
                + "; save(Consumer, Identifier) is declared by "
                + resolved.getDeclaringClass().getSimpleName();
    }

    private static String tagRemovals(ClassLoader loader) throws ReflectiveOperationException {
        Class<?> tagBuilder = Class.forName("net.minecraft.tags.TagBuilder", true, loader);
        Class<?> fabric = Class.forName("net.fabricmc.fabric.api.datagen.v1.provider.FabricTagBuilder", false, loader);
        Class<?> identifier = Class.forName("net.minecraft.resources.Identifier", false, loader);
        Object builder = tagBuilder.getMethod("create").invoke(null);
        Object apple = identifier.getMethod("parse", String.class).invoke(null, "minecraft:apple");
        fabric.getMethod("removeElement", identifier).invoke(builder, apple);
        Object removals = fabric.getMethod("getRemovals").invoke(builder);
        String host;
        try {
            Method entries = tagBuilder.getMethod("getRemoveEntries");
            List<String> listed = new ArrayList<>();
            ((java.util.stream.Stream<?>) entries.invoke(builder)).forEach(entry -> listed.add(String.valueOf(entry)));
            host = listed.toString();
        } catch (NoSuchMethodException e) {
            host = "none";
        }
        return "TagBuilder implements FabricTagBuilder: " + fabric.isAssignableFrom(tagBuilder)
                + "; after removeElement(minecraft:apple), getRemovals() = " + removals
                + " and the host's removal list = " + host;
    }

    /**
     * Puts a chest at 0, 100, 0 in the overworld, sets a second chest block entity in its chunk at the same position
     * ({@code LevelChunk.setBlockEntity}), and reports whether Fabric API's {@code BLOCK_ENTITY_UNLOAD} came for the
     * replaced one ({@code server.WorldChunkMixin}'s capture of that local, which MinecraftForge 1.20.1's patch scopes
     * differently).
     */
    private static String blockEntityReplaced(Object server, ClassLoader loader) throws ReflectiveOperationException {
        Class<?> events =
                Class.forName("net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents", true, loader);
        Class<?> unloadType = Class.forName(
                "net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents$Unload", false, loader);
        List<Object> unloaded = new ArrayList<>();
        Object listener = Proxy.newProxyInstance(loader, new Class<?>[] {unloadType}, (proxy, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                return switch (method.getName()) {
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    default -> "plexus_host_patch_probe unload listener";
                };
            }
            unloaded.add(args[0]);
            return null;
        });
        Class.forName("net.fabricmc.fabric.api.event.Event", false, loader)
                .getMethod("register", Object.class)
                .invoke(events.getField("BLOCK_ENTITY_UNLOAD").get(null), listener);

        Class<?> blockPos = Class.forName("net.minecraft.core.BlockPos", false, loader);
        Class<?> blockState = Class.forName("net.minecraft.world.level.block.state.BlockState", false, loader);
        Class<?> blockEntity = Class.forName("net.minecraft.world.level.block.entity.BlockEntity", false, loader);
        Class<?> level = Class.forName("net.minecraft.world.level.Level", false, loader);
        Class<?> block = Class.forName("net.minecraft.world.level.block.Block", false, loader);
        Class<?> blocks = Class.forName("net.minecraft.world.level.block.Blocks", true, loader);
        Object overworld = server.getClass().getMethod("overworld").invoke(server);
        Object pos = blockPos.getConstructor(int.class, int.class, int.class).newInstance(0, 100, 0);
        Object chest = block.getMethod("defaultBlockState")
                .invoke(blocks.getField("CHEST").get(null));
        Object air = block.getMethod("defaultBlockState")
                .invoke(blocks.getField("AIR").get(null));
        Method setBlock = level.getMethod("setBlock", blockPos, blockState, int.class);
        setBlock.invoke(overworld, pos, chest, 3);
        try {
            Object first = level.getMethod("getBlockEntity", blockPos).invoke(overworld, pos);
            Object second = Class.forName("net.minecraft.world.level.block.entity.ChestBlockEntity", false, loader)
                    .getConstructor(blockPos, blockState)
                    .newInstance(pos, chest);
            Object chunk = level.getMethod("getChunkAt", blockPos).invoke(overworld, pos);
            try {
                chunk.getClass().getMethod("setBlockEntity", blockEntity).invoke(chunk, second);
            } catch (InvocationTargetException e) {
                return "replacing a block entity in its chunk throws " + e.getCause();
            }
            return "replacing a block entity in its chunk unloads the replaced one: "
                    + (first != null && unloaded.stream().anyMatch(entity -> entity == first));
        } finally {
            setBlock.invoke(overworld, pos, air, 3);
        }
    }

    /** Whether the server's resource manager has the probe's own data file. */
    private static String ownData(Object server, ClassLoader loader) throws ReflectiveOperationException {
        Class<?> identifier;
        try {
            identifier = Class.forName("net.minecraft.resources.Identifier", false, loader);
        } catch (ClassNotFoundException e) {
            // Minecraft before 1.21.11 names it ResourceLocation.
            identifier = Class.forName("net.minecraft.resources.ResourceLocation", false, loader);
        }
        Object location;
        try {
            location = identifier
                    .getMethod("fromNamespaceAndPath", String.class, String.class)
                    .invoke(null, "plexus_host_patch_probe", "tags/item/removals.json");
        } catch (NoSuchMethodException e) {
            // Minecraft 1.20.x makes one with its constructor.
            location = identifier
                    .getConstructor(String.class, String.class)
                    .newInstance("plexus_host_patch_probe", "tags/item/removals.json");
        }
        Object manager = server.getClass().getMethod("getResourceManager").invoke(server);
        Object resource = Class.forName("net.minecraft.server.packs.resources.ResourceProvider", false, loader)
                .getMethod("getResource", identifier)
                .invoke(manager, location);
        return "the probe's own data file is in the server's resources: " + ((Optional<?>) resource).isPresent();
    }

    private static Object allocate(Class<?> type) throws ReflectiveOperationException {
        Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
        Field field = unsafeType.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return unsafeType.getMethod("allocateInstance", Class.class).invoke(field.get(null), type);
    }

    private static void set(Class<?> owner, Object target, String name, Object value)
            throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
