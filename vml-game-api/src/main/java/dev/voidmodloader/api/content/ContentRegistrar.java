package dev.voidmodloader.api.content;

import dev.voidmodloader.api.content.block.BlockDefinition;
import dev.voidmodloader.api.content.block.BlockHandle;
import dev.voidmodloader.api.content.effect.EffectDefinition;
import dev.voidmodloader.api.content.effect.EffectHandle;
import dev.voidmodloader.api.content.entity.EntityDefinition;
import dev.voidmodloader.api.content.entity.EntityHandle;
import dev.voidmodloader.api.content.entity.ProjectileDefinition;
import dev.voidmodloader.api.content.item.ComponentType;
import dev.voidmodloader.api.content.item.ItemComponentKey;
import dev.voidmodloader.api.content.item.ItemDefinition;
import dev.voidmodloader.api.content.item.ItemHandle;
import dev.voidmodloader.api.content.rule.GameRuleCategory;
import dev.voidmodloader.api.content.rule.GameRuleKey;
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

    /**
     * Declares a mob type; with {@code spawnEgg} also an item {@code <path>_spawn_egg}. Mobs are
     * spawned by eggs, commands ({@code /summon}), {@code WorldView.spawnEntity}, and naturally where
     * the definition says.
     */
    EntityHandle entity(String path, EntityDefinition definition);

    /** Declares a status effect usable with {@code /effect} and {@code LivingEntityView.addEffect}. */
    EffectHandle effect(String path, EffectDefinition definition);

    /** Declares a boolean game rule. */
    GameRuleKey<Boolean> booleanRule(String path, boolean defaultValue, GameRuleCategory category);

    /** Declares an integer game rule limited to {@code [min, max]}. */
    GameRuleKey<Integer> integerRule(String path, int defaultValue, int min, int max, GameRuleCategory category);

    /** Declares a sound event. */
    SoundHandle sound(String path);

    /** Declares a thrown projectile type. */
    EntityHandle projectile(String path, ProjectileDefinition definition);

    /**
     * Declares a data component that item stacks can carry.
     *
     * @throws IllegalArgumentException for an invalid or used path ({@code VML-CONTENT-001})
     */
    <T> ItemComponentKey<T> itemComponent(String path, ComponentType<T> type);

    /** Declares a particle type, spawnable with {@code WorldView.spawnParticles} and {@code /particle}. */
    ContentHandle particle(String path, dev.voidmodloader.api.content.particle.ParticleDefinition definition);

    /** Declares data that entities carry; see {@link EntityDataKey}. */
    default EntityDataKey entityData(String path, boolean syncToOwner) {
        return entityData(path, syncToOwner ? EntityDataOptions.DEFAULT.syncedToOwner() : EntityDataOptions.DEFAULT);
    }

    /** Declares data that entities carry, with synchronisation and version options. */
    EntityDataKey entityData(String path, EntityDataOptions options);

    /** Declares an advancement criterion trigger {@code <mod id>:<path>}. */
    AdvancementTrigger advancementTrigger(String path);
}
