package dev.voidmodloader.api.content;

import dev.voidmodloader.api.content.block.BlockDefinition;
import dev.voidmodloader.api.content.block.BlockHandle;
import dev.voidmodloader.api.content.item.ItemDefinition;
import dev.voidmodloader.api.content.item.ItemHandle;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/**
 * Declares a mod's blocks and items. IDs are {@code <mod id>:<path>}.
 *
 * <p><b>When:</b> only inside common entrypoints. VML creates the declared content just before the
 * game freezes its registries; content cannot be added afterwards ({@code VML-CONTENT-002}).
 * Models, textures, translations, recipes, loot tables, and tags come from the mod jar's
 * {@code assets/} and {@code data/} folders, which VML adds as a required resource and data pack.
 *
 * <p><b>Both sides:</b> client and server must declare the same content in the same order, because
 * the game synchronises blocks by number.
 */
@ApiStability(StabilityLevel.PREVIEW)
public interface ContentRegistrar {

    /**
     * Declares a block; unless the definition says otherwise, a block item with the same ID is
     * declared too.
     *
     * @throws IllegalArgumentException for an invalid path or a path this mod already used
     *     ({@code VML-CONTENT-001})
     * @throws IllegalStateException after registration closed ({@code VML-CONTENT-002})
     */
    BlockHandle block(String path, BlockDefinition definition);

    /**
     * Declares an item.
     *
     * @throws IllegalArgumentException for an invalid path or a path this mod already used
     *     ({@code VML-CONTENT-001})
     * @throws IllegalStateException after registration closed ({@code VML-CONTENT-002})
     */
    ItemHandle item(String path, ItemDefinition definition);
}
