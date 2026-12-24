package dev.plexusmodloader.compat.forge;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.plexusmodloader.compat.bridge.DownloadFailedException;
import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Only a failed download is a {@link DownloadFailedException}, which stops the launch. */
class HostFileDownloadTest {

    private static final URI ADDRESS = URI.create("https://example.invalid/forge.jar");

    @TempDir
    Path folder;

    @Test
    void aFailedConnectionIsADownloadFailure() {
        Path target = folder.resolve("forge.jar");
        ForgeInstallation.Fetch offline = ForgeInstallation.downloaded(
                (uri, file) -> {
                    throw new ConnectException("offline");
                },
                ADDRESS);
        DownloadFailedException failure = assertThrows(
                DownloadFailedException.class, () -> ForgeInstallation.ensure(target, "00", offline, line -> {}));
        assertTrue(failure.getMessage().contains(ADDRESS.toString()), failure.getMessage());
        assertInstanceOf(ConnectException.class, failure.getCause());
        assertFalse(Files.exists(target));
    }

    @Test
    void aFileWithAnotherHashIsADownloadFailure() {
        Path target = folder.resolve("forge.jar");
        ForgeInstallation.Fetch damaged =
                ForgeInstallation.downloaded((uri, file) -> Files.writeString(file, "damaged"), ADDRESS);
        assertThrows(
                DownloadFailedException.class, () -> ForgeInstallation.ensure(target, "00", damaged, line -> {}));
        assertFalse(Files.exists(target));
    }

    @Test
    void aFileThatIsAlreadyThereNeedsNoConnection() throws IOException {
        Path target = Files.writeString(folder.resolve("forge.jar"), "kept");
        ForgeInstallation.Fetch offline = ForgeInstallation.downloaded(
                (uri, file) -> {
                    throw new ConnectException("offline");
                },
                ADDRESS);
        ForgeInstallation.ensure(target, ForgeInstallation.sha1(target), offline, line -> {});
        assertTrue(Files.exists(target));
    }

    @Test
    void anotherFailureIsNotADownloadFailure() {
        IOException failure = assertThrows(
                IOException.class,
                () -> ForgeInstallation.ensure(
                        folder.resolve("forge.jar"),
                        "00",
                        file -> {
                            throw new IOException("the installer has no copy");
                        },
                        line -> {}));
        assertFalse(failure instanceof DownloadFailedException);
    }
}
