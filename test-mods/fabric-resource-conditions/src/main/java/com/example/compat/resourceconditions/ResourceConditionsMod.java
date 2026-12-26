package com.example.compat.resourceconditions;

import com.mojang.serialization.Codec;
import java.util.Map;
import java.util.TreeMap;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.crafting.Recipe;

/**
 * Fabric API's resource conditions on the two ways data loads: a mod's own JSON reload listener (a {@code
 * SimpleJsonResourceReloadListener}, as mods and the loaders' own data use) reads a file behind a met condition, one
 * behind an unmet condition and one without conditions; and the recipes, a registry since 26.3, hold one recipe behind
 * each. Each result is one log line.
 */
public final class ResourceConditionsMod implements ModInitializer {

    private static final String ID = "fabric_resource_conditions";
    private static final String PREFIX = "[fabric_resource_conditions] ";

    @Override
    public void onInitialize() {
        ResourceLoader.get(PackType.SERVER_DATA)
                .registerReloadListener(Identifier.fromNamespaceAndPath(ID, "samples"), new Samples());
        ServerLifecycleEvents.SERVER_STARTED.register(ResourceConditionsMod::onServerStarted);
    }

    private static void onServerStarted(MinecraftServer server) {
        System.out.println(PREFIX + "recipe behind a met Fabric condition loaded: "
                + server.getRecipeManager().byKey(recipe("condition_met")).isPresent());
        System.out.println(PREFIX + "recipe behind an unmet Fabric condition loaded: "
                + server.getRecipeManager().byKey(recipe("condition_unmet")).isPresent());
    }

    private static ResourceKey<Recipe<?>> recipe(String name) {
        return ResourceKey.create(Registries.RECIPE, Identifier.fromNamespaceAndPath(ID, name));
    }

    /** The files of {@code data/<namespace>/plexus_condition_samples}, each a {@code value} string. */
    private static final class Samples extends SimpleJsonResourceReloadListener<String> {

        Samples() {
            super(Codec.STRING.fieldOf("value").codec(), FileToIdConverter.json("plexus_condition_samples"));
        }

        @Override
        protected void apply(Map<Identifier, String> loaded, ResourceManager manager, ProfilerFiller profiler) {
            System.out.println(PREFIX + "reload listener loaded: " + new TreeMap<>(loaded));
        }
    }
}
