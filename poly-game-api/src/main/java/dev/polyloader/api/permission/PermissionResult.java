package dev.polyloader.api.permission;

import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;

/** What a {@link PermissionProvider} decided. */
@ApiStability(StabilityLevel.PREVIEW)
public enum PermissionResult {
    ALLOW,
    DENY,
    /** No opinion; the next provider, or the node's default level, decides. */
    UNDECIDED
}
