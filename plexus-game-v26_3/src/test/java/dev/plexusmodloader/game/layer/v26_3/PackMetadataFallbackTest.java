package dev.plexusmodloader.game.layer.v26_3;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.metadata.pack.PackMetadataSection;
import net.minecraft.server.packs.repository.PackSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * ADR-0051 decision 34: the pack metadata that NeoForge 26.1.0 and 26.1.1 stop on (UniLib 1.2.1 and CraftPresence 2.7.1
 * for 26.1: a format range from 65 to 84 without {@code supported_formats}) is read as the fallback type instead.
 */
class PackMetadataFallbackTest {

    @TempDir
    Path directory;

    /** A pack's description is a text component, whose codec needs the game's registries. */
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void metadataTheCodecRejectsIsReadAsTheFallbackType() throws IOException {
        PackResources pack =
                pack("{\"pack\": {\"description\": \"x\", \"min_format\": [65, 0], \"max_format\": [84, 0]}}");
        // What stops those NeoForge releases: Minecraft's codec rejects the section.
        assertThrows(
                JsonParseException.class,
                () -> pack.getMetadataSection(PackMetadataSection.forPackType(PackType.SERVER_DATA)));

        assertInstanceOf(
                PackMetadataSection.class,
                PackMetadataFallback.packMetadata(pack, PackMetadataSection.forPackType(PackType.SERVER_DATA)));
    }

    @Test
    void metadataTheCodecTakesIsReadAsBefore() throws IOException {
        PackResources pack =
                pack("{\"pack\": {\"description\": \"x\", \"min_format\": [84, 0], \"max_format\": [84, 0]}}");
        assertInstanceOf(
                PackMetadataSection.class,
                PackMetadataFallback.packMetadata(pack, PackMetadataSection.forPackType(PackType.SERVER_DATA)));
    }

    @Test
    void aPackWithoutMetadataHasNone() throws IOException {
        PackResources pack = pack(null);
        assertNull(PackMetadataFallback.packMetadata(pack, PackMetadataSection.forPackType(PackType.SERVER_DATA)));
    }

    private PackResources pack(String metadata) throws IOException {
        Path root = Files.createTempDirectory(directory, "pack");
        if (metadata != null) {
            Files.writeString(root.resolve("pack.mcmeta"), metadata, StandardCharsets.UTF_8);
        }
        return new PathPackResources(
                new PackLocationInfo("mod/test", Component.literal("test"), PackSource.BUILT_IN, Optional.empty()),
                root);
    }
}
