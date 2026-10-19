package dev.voidmodloader.api.content;

import dev.voidmodloader.api.resource.ResourceId;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;
import java.util.Objects;

/**
 * Mod data attached to entities (players included): a {@link dev.voidmodloader.api.data.DataTree}
 * per entity, saved with it, kept by players when they respawn, and, with {@code syncToOwner}, sent
 * to a player's own client whenever it changes. Read it with
 * {@link dev.voidmodloader.api.entity.EntityView#data(EntityDataKey)}.
 *
 * @param id key ID
 * @param syncToOwner whether a player's own client receives the player's data
 */
@ApiStability(StabilityLevel.PREVIEW)
public record EntityDataKey(ResourceId id, boolean syncToOwner) {

    public EntityDataKey {
        Objects.requireNonNull(id, "id");
    }
}
