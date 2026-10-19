package dev.voidmodloader.api.content;

import dev.voidmodloader.api.resource.ResourceId;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/** A declared piece of content. The game creates it later, when its registries are built. */
@ApiStability(StabilityLevel.PREVIEW)
public interface ContentHandle {

    /** The content's ID, {@code <mod id>:<path>}. */
    ResourceId id();

    /** Whether the game has created and registered the content yet. */
    boolean isRegistered();
}
