package dev.plexusmodloader.runtime.system;

import dev.plexusmodloader.api.system.SystemExtension;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * One created extension at one point, as a point's {@link SystemPointDefinition.Composer} sees it. The composer calls
 * {@link #extension()} while {@link #enabled()} holds, and calls {@link #disable} when the extension throws or breaks
 * the point's contract; the slot then reports {@code PLEXUS-SYSTEM-011} once and stays off (ADR-0056 point 5, the
 * same rule as {@code PLEXUS-EVENT-001} for event listeners).
 *
 * @param <E> the point's extension contract
 */
public final class ExtensionSlot<E extends SystemExtension> {

    private static final Logger LOGGER = LoggerFactory.getLogger("Plexus Mod Loader");

    private final SystemPointId point;
    private final String modId;
    private final String extensionClass;
    private final E extension;
    private final AtomicBoolean disabled = new AtomicBoolean();

    ExtensionSlot(SystemPointId point, String modId, String extensionClass, E extension) {
        this.point = Objects.requireNonNull(point, "point");
        this.modId = Objects.requireNonNull(modId, "modId");
        this.extensionClass = Objects.requireNonNull(extensionClass, "extensionClass");
        this.extension = Objects.requireNonNull(extension, "extension");
    }

    /** The extension object. */
    public E extension() {
        return extension;
    }

    /** Whether the extension still runs. */
    public boolean enabled() {
        return !disabled.get();
    }

    /** The mod that declared the extension. */
    public String modId() {
        return modId;
    }

    /** The extension's class name, as declared. */
    public String extensionClass() {
        return extensionClass;
    }

    /**
     * Turns the extension off and logs why, once. Later calls do nothing.
     *
     * @param reason what the extension did wrong
     * @param cause the exception it threw, or {@code null} when it broke the contract without throwing
     */
    public void disable(String reason, Throwable cause) {
        if (disabled.compareAndSet(false, true)) {
            String message = SystemProblemCode.EXTENSION_DISABLED.code() + " mod=" + modId + " system=" + point.system()
                    + " point=" + point.point() + " extension " + extensionClass + " " + reason
                    + "; the extension is disabled";
            if (cause == null) {
                LOGGER.error("[Plexus Mod Loader] {}", message);
            } else {
                LOGGER.error("[Plexus Mod Loader] {}", message, cause);
            }
        }
    }
}
