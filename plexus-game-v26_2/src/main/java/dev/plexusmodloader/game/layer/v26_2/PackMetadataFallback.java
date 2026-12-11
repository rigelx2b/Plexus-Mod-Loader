package dev.plexusmodloader.game.layer.v26_2;

import com.google.gson.JsonParseException;
import java.io.IOException;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.metadata.MetadataSectionType;
import net.minecraft.server.packs.metadata.pack.PackMetadataSection;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Forge on NeoForge (ADR-0051 decision 34): the hook of the transform rule {@code
 * plexus:neoforge_pack_metadata_fallback}, which replaces the first {@code PackResources.getMetadataSection} call of
 * NeoForge's {@code ResourcePackLoader.readMeta} in the NeoForge releases that read a mod's pack metadata without a
 * fallback (26.1.0.19-beta and 26.1.1.15-beta). A mod's {@code pack.mcmeta} that Minecraft's codec rejects is read
 * again as {@link PackMetadataSection#FALLBACK_TYPE}, as NeoForge 26.1.2.122 does in the same place, instead of stopping
 * the game.
 *
 * <p>Thread: whichever thread NeoForge reads mod packs on; stateless.
 */
public final class PackMetadataFallback {

    private static final Logger LOGGER = LoggerFactory.getLogger("Plexus Mod Loader");

    private PackMetadataFallback() {}

    /**
     * The section of {@code type} in {@code resources}; when Minecraft's codec rejects it, the section read as {@link
     * PackMetadataSection#FALLBACK_TYPE}, with a warning.
     *
     * @throws IOException when the pack cannot be read
     */
    public static Object packMetadata(PackResources resources, MetadataSectionType<?> type) throws IOException {
        try {
            return resources.getMetadataSection(type);
        } catch (JsonParseException e) {
            LOGGER.warn(
                    "Pack metadata of {} is not what Minecraft accepts ({}); reading it as the fallback type, as"
                            + " later NeoForge releases do (ADR-0051 34)",
                    resources.packId(),
                    e.getMessage());
            return resources.getMetadataSection(PackMetadataSection.FALLBACK_TYPE);
        }
    }
}
