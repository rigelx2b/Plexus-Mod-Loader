package dev.polymodloader.compat.forge;

import dev.polymodloader.compat.bridge.InjectionPointReplacement;
import java.util.List;

/**
 * Where NeoForge's patch moved vanilla calls that other loaders' Mixins inject at (ADR-0026, ADR-0030), for {@link
 * NeoForgeGameHost#injectionPointReplacements()}. Each was checked with {@code javap} against the vanilla and the
 * patched classes of the pinned NeoForge releases, and the bridge that uses them checks the patched classes again
 * before it moves anything.
 */
final class NeoForgeInjectionPoints {

    private NeoForgeInjectionPoints() {}

    static List<InjectionPointReplacement> all() {
        return List.of(
                // Language.loadDefault: vanilla calls Map.copyOf(map) after loading the default translations, where
                // Fabric API's LanguageMixin.create loads Fabric mods' server translations into map. NeoForge replaces
                // Map.copyOf(map) with LanguageHook.captureLanguageMap(map, componentMap) and keeps map mutable.
                new InjectionPointReplacement(
                        "net/minecraft/locale/Language",
                        "loadDefault",
                        "Ljava/util/Map;copyOf(Ljava/util/Map;)Ljava/util/Map;",
                        "Lnet/neoforged/neoforge/server/LanguageHook;captureLanguageMap(Ljava/util/Map;Ljava/util/Map;)V"),
                // Language.parseTranslations(BiConsumer, String): NeoForge turns the two-parameter method into a
                // delegate to its three-parameter overload parseTranslations(BiConsumer, BiConsumer, String), which
                // holds the vanilla body (Class.getResourceAsStream) that Fabric API's LanguageMixin redirects.
                new InjectionPointReplacement(
                        "net/minecraft/locale/Language",
                        "parseTranslations",
                        "Ljava/lang/Class;getResourceAsStream(Ljava/lang/String;)Ljava/io/InputStream;",
                        "parseTranslations(Ljava/util/function/BiConsumer;Ljava/util/function/BiConsumer;Ljava/lang/String;)V",
                        InjectionPointReplacement.Placement.IN_METHOD),
                // ServerConfigurationPacketListenerImpl.startConfiguration: NeoForge sends its channel registration
                // payloads in startConfiguration() and moves the vanilla configuration tasks
                // (SynchronizeRegistriesTask)
                // into runConfiguration(), where Fabric API's ServerConfigurationPacketListenerImplMixin filters known
                // packs.
                new InjectionPointReplacement(
                        "net/minecraft/server/network/ServerConfigurationPacketListenerImpl",
                        "startConfiguration",
                        "Lnet/minecraft/server/network/config/SynchronizeRegistriesTask;<init>(Ljava/util/List;Lnet/minecraft/core/LayeredRegistryAccess;)V",
                        "runConfiguration()V",
                        InjectionPointReplacement.Placement.IN_METHOD));
    }
}
