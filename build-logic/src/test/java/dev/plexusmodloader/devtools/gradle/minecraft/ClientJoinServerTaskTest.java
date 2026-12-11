package dev.plexusmodloader.devtools.gradle.minecraft;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ClientJoinServerTaskTest {

    @TempDir
    Path folder;

    /**
     * forgeOnNeoForgeLateSyncJoin on 26.3: the dedicated server's allowlist is on by default there ({@code white-list} in
     * a new server.properties), and the server turned the development client away with "You are not white-listed on this
     * server!". The fixture server's allowlist holds the development player only, under the offline UUID that the server
     * gives it ({@code OfflinePlayer:PlexusDev}) and that the client is launched with ({@code --uuid}).
     */
    @Test
    void theFixtureServerAllowsTheDevelopmentPlayerOnly() throws IOException {
        ClientJoinServerTask.writeDevPlayerAllowlist(folder);

        JsonArray entries = JsonParser.parseString(
                        Files.readString(folder.resolve("whitelist.json"), StandardCharsets.UTF_8))
                .getAsJsonArray();
        assertEquals(1, entries.size());
        JsonObject entry = entries.get(0).getAsJsonObject();
        assertEquals(2, entry.size(), entry::toString);
        assertEquals("PlexusDev", entry.get("name").getAsString());
        // The game reads the uuid with UUID.fromString and drops an entry it cannot read, so it must have its dashes.
        assertEquals("40ec6f88-a72a-3662-a53c-2be3615b74e4", entry.get("uuid").getAsString());
        assertEquals(
                "40ec6f88a72a3662a53c2be3615b74e4",
                entry.get("uuid").getAsString().replace("-", ""),
                "the client's --uuid in its launch arguments");
    }
}
