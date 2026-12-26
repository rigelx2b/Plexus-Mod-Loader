package com.example.compat.attributionprobe;

import dev.plexusmodloader.api.diagnostics.ClassOwner;
import dev.plexusmodloader.api.event.server.ServerEvents;
import dev.plexusmodloader.api.lifecycle.CommonModInitializer;
import dev.plexusmodloader.api.lifecycle.ModContext;
import java.security.CodeSource;
import java.security.ProtectionDomain;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Logs how Plexus Mod Loader attributes classes that a host loader (Forge, NeoForge) defined, once the server has
 * started: the answer of {@link ModContext#attribution()} and the code source location the class carries, so a miss
 * shows why. The class names come from the system property {@code plexus.test.attributionProbe}, comma separated.
 */
public final class AttributionProbe implements CommonModInitializer {

    private static final Logger LOGGER = LoggerFactory.getLogger("attribution_probe");

    @Override
    public void onInitializeCommon(ModContext context) {
        String names = System.getProperty("plexus.test.attributionProbe", "");
        context.events().register(ServerEvents.STARTED, server -> {
            for (String name : names.split(",")) {
                if (!name.isBlank()) {
                    probe(context, name.strip());
                }
            }
        });
    }

    private static void probe(ModContext context, String name) {
        Class<?> type;
        try {
            type = Class.forName(name, false, AttributionProbe.class.getClassLoader());
        } catch (ClassNotFoundException | LinkageError e) {
            LOGGER.info("[attribution_probe] {}: not found from this mod ({})", name, e);
            return;
        }
        ClassOwner owner = context.attribution().ownerOf(type);
        ProtectionDomain domain = type.getProtectionDomain();
        CodeSource source = domain == null ? null : domain.getCodeSource();
        LOGGER.info(
                "[attribution_probe] {}: {} {} loader={} file={} (code source {}, class loader {})",
                name,
                owner.precision(),
                owner.modIds(),
                owner.loader(),
                owner.file(),
                source == null ? null : source.getLocation(),
                type.getClassLoader() == null
                        ? "bootstrap"
                        : type.getClassLoader().getName());
    }
}
