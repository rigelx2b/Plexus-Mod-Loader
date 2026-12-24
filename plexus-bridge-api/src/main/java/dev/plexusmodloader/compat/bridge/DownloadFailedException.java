package dev.plexusmodloader.compat.bridge;

import java.io.IOException;
import java.io.Serial;

/**
 * A file a host loader needs could not be downloaded, or what arrived does not have the pinned hash. The launch stops
 * ({@code PLEXUS-COMPAT-233}, ADR-0066), because the player can try again. Any other {@link IOException} while a host is
 * prepared means it cannot run here, and the launch goes on without its mods.
 */
public final class DownloadFailedException extends IOException {

    @Serial
    private static final long serialVersionUID = 1L;

    /** @param cause what the connection reported; its message says which address failed and how */
    public DownloadFailedException(String message, IOException cause) {
        super(message, cause);
    }

    public DownloadFailedException(String message) {
        super(message);
    }
}
