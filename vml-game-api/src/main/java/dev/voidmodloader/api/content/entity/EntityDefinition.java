package dev.voidmodloader.api.content.entity;

import dev.voidmodloader.api.content.CreativeTab;
import dev.voidmodloader.api.resource.ResourceId;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;
import dev.voidmodloader.api.worldgen.BiomeSelector;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A mod mob: a pathfinding creature with the game's standard AI goals, drawn with the humanoid
 * (player-shaped) model and a 64×64 skin-layout texture.
 *
 * @param width hitbox width in blocks
 * @param height hitbox height in blocks
 * @param category spawn group
 * @param maxHealth health in half-hearts
 * @param movementSpeed base speed (zombie 0.23, villager 0.5)
 * @param attackDamage melee damage; used only with {@link #attackPlayers()}
 * @param wander walk around randomly
 * @param lookAtPlayers look at nearby players
 * @param panicWhenHurt run away when hurt
 * @param attackPlayers chase and hit players
 * @param temptedBy follow players holding this item, if set
 * @param texture skin texture, for example {@code my_mod:textures/entity/golem.png}
 * @param spawnEggTab when present, declares {@code <id>_spawn_egg} in this creative tab
 * @param behavior callbacks
 * @param naturalSpawns where the mob spawns by itself; empty for never
 */
@ApiStability(StabilityLevel.PREVIEW)
public record EntityDefinition(
        float width,
        float height,
        MobCategory category,
        double maxHealth,
        double movementSpeed,
        double attackDamage,
        boolean wander,
        boolean lookAtPlayers,
        boolean panicWhenHurt,
        boolean attackPlayers,
        Optional<ResourceId> temptedBy,
        ResourceId texture,
        Optional<CreativeTab> spawnEggTab,
        EntityBehavior behavior,
        List<NaturalSpawn> naturalSpawns) {

    public EntityDefinition {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("width and height must be > 0");
        }
        if (maxHealth <= 0) {
            throw new IllegalArgumentException("maxHealth must be > 0");
        }
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(temptedBy, "temptedBy");
        Objects.requireNonNull(texture, "texture");
        Objects.requireNonNull(spawnEggTab, "spawnEggTab");
        Objects.requireNonNull(behavior, "behavior");
        naturalSpawns = List.copyOf(naturalSpawns);
    }

    /** A builder for a 0.6×1.95 creature (player-sized) with the given skin texture. */
    public static Builder builder(ResourceId texture) {
        return new Builder(texture);
    }

    /** Builds an {@link EntityDefinition}. */
    public static final class Builder {

        private final ResourceId texture;
        private float width = 0.6f;
        private float height = 1.95f;
        private MobCategory category = MobCategory.CREATURE;
        private double maxHealth = 20;
        private double movementSpeed = 0.25;
        private double attackDamage = 2;
        private boolean wander = true;
        private boolean lookAtPlayers = true;
        private boolean panicWhenHurt;
        private boolean attackPlayers;
        private Optional<ResourceId> temptedBy = Optional.empty();
        private Optional<CreativeTab> spawnEggTab = Optional.empty();
        private EntityBehavior behavior = new EntityBehavior() {};
        private final List<NaturalSpawn> naturalSpawns = new ArrayList<>();

        private Builder(ResourceId texture) {
            this.texture = texture;
        }

        public Builder size(float width, float height) {
            this.width = width;
            this.height = height;
            return this;
        }

        public Builder category(MobCategory category) {
            this.category = category;
            return this;
        }

        public Builder maxHealth(double maxHealth) {
            this.maxHealth = maxHealth;
            return this;
        }

        public Builder movementSpeed(double movementSpeed) {
            this.movementSpeed = movementSpeed;
            return this;
        }

        /** The mob stands still. */
        public Builder noWandering() {
            this.wander = false;
            return this;
        }

        public Builder panicWhenHurt() {
            this.panicWhenHurt = true;
            return this;
        }

        /** The mob chases and hits players for {@code damage}. */
        public Builder attackPlayers(double damage) {
            this.attackPlayers = true;
            this.attackDamage = damage;
            return this;
        }

        public Builder temptedBy(ResourceId item) {
            this.temptedBy = Optional.of(item);
            return this;
        }

        /** Declares a spawn egg item {@code <id>_spawn_egg} listed in {@code tab}. */
        public Builder spawnEgg(CreativeTab tab) {
            this.spawnEggTab = Optional.of(tab);
            return this;
        }

        public Builder behavior(EntityBehavior behavior) {
            this.behavior = behavior;
            return this;
        }

        /** The mob spawns by itself in {@code biomes}, in groups of {@code minGroup..maxGroup}. */
        public Builder spawnsNaturally(BiomeSelector biomes, int weight, int minGroup, int maxGroup) {
            naturalSpawns.add(new NaturalSpawn(biomes, weight, minGroup, maxGroup));
            return this;
        }

        public EntityDefinition build() {
            return new EntityDefinition(
                    width,
                    height,
                    category,
                    maxHealth,
                    movementSpeed,
                    attackDamage,
                    wander,
                    lookAtPlayers,
                    panicWhenHurt,
                    attackPlayers,
                    temptedBy,
                    texture,
                    spawnEggTab,
                    behavior,
                    naturalSpawns);
        }
    }
}
