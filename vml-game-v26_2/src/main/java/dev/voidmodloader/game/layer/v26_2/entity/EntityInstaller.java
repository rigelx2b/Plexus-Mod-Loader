package dev.voidmodloader.game.layer.v26_2.entity;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.serialization.Codec;
import dev.voidmodloader.api.content.effect.EffectDefinition;
import dev.voidmodloader.api.content.entity.EntityDefinition;
import dev.voidmodloader.api.content.rule.GameRuleKey;
import dev.voidmodloader.api.resource.ResourceId;
import dev.voidmodloader.game.layer.v26_2.Views;
import dev.voidmodloader.game.layer.v26_2.content.ContentInstaller;
import dev.voidmodloader.game.version.layer.NativeDeclarations;
import dev.voidmodloader.game.version.layer.NativeDeclarations.EffectDeclaration;
import dev.voidmodloader.game.version.layer.NativeDeclarations.EntityDeclaration;
import dev.voidmodloader.game.version.layer.NativeDeclarations.SoundDeclaration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRuleCategory;
import net.minecraft.world.level.gamerules.GameRuleType;
import net.minecraft.world.level.gamerules.GameRuleTypeVisitor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Registers mod mobs, spawn eggs, status effects, game rules, and sound events. */
public final class EntityInstaller {

    private static final Logger LOGGER = LoggerFactory.getLogger("VML");
    private static final Map<EntityType<?>, EntityDefinition> DEFINITIONS = new ConcurrentHashMap<>();
    /** Built on first use: attribute holders are only bound once the registries froze. */
    private static final Map<EntityType<?>, AttributeSupplier> ATTRIBUTES = new ConcurrentHashMap<>();

    private static final Map<EntityType<?>, ResourceId> TEXTURES = new ConcurrentHashMap<>();
    private static final Map<ResourceId, GameRule<?>> RULES = new ConcurrentHashMap<>();

    private EntityInstaller() {}

    public static void install(NativeDeclarations declarations) {
        for (EntityDeclaration declaration : declarations.entities()) {
            registerEntity(declaration);
        }
        for (EffectDeclaration declaration : declarations.effects()) {
            EffectDefinition definition = declaration.definition();
            MobEffect effect = new VmlMobEffect(category(definition), definition.color(), definition);
            Registry.register(BuiltInRegistries.MOB_EFFECT, Views.id(declaration.id()), effect);
            declaration.registered().run();
        }
        for (GameRuleKey<?> key : declarations.gameRules()) {
            GameRule<?> rule = gameRule(key);
            Registry.register(BuiltInRegistries.GAME_RULE, Views.id(key.id()), rule);
            RULES.put(key.id(), rule);
        }
        for (SoundDeclaration declaration : declarations.sounds()) {
            Registry.register(
                    BuiltInRegistries.SOUND_EVENT,
                    Views.id(declaration.id()),
                    SoundEvent.createVariableRangeEvent(Views.id(declaration.id())));
            declaration.registered().run();
        }
        int total = declarations.entities().size()
                + declarations.effects().size()
                + declarations.gameRules().size()
                + declarations.sounds().size();
        if (total > 0) {
            LOGGER.info(
                    "[VML] Registered {} entity type(s), {} effect(s), {} game rule(s), {} sound(s) from mods",
                    declarations.entities().size(),
                    declarations.effects().size(),
                    declarations.gameRules().size(),
                    declarations.sounds().size());
        }
    }

    private static void registerEntity(EntityDeclaration declaration) {
        EntityDefinition definition = declaration.definition();
        ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, Views.id(declaration.id()));
        EntityType<VmlMob> type = EntityType.Builder.<VmlMob>of(
                        (entityType, level) -> VmlMob.create(entityType, level, definition), category(definition))
                .sized(definition.width(), definition.height())
                .clientTrackingRange(8)
                .build(key);
        Registry.register(BuiltInRegistries.ENTITY_TYPE, key, type);
        DEFINITIONS.put(type, definition);
        TEXTURES.put(type, definition.texture());
        declaration.registered().run();
        definition.spawnEggTab().ifPresent(tab -> {
            ResourceId eggId =
                    ResourceId.of(declaration.id().namespace(), declaration.id().path() + "_spawn_egg");
            ResourceKey<Item> eggKey = ResourceKey.create(Registries.ITEM, Views.id(eggId));
            Item egg = new SpawnEggItem(new Item.Properties().setId(eggKey).spawnEgg(type));
            Registry.register(BuiltInRegistries.ITEM, eggKey, egg);
            ContentInstaller.listInCreativeTab(tab, egg);
        });
    }

    /** Head hook of {@code DefaultAttributes.getSupplier}: mod mobs' attributes, else null. */
    public static AttributeSupplier attributes(EntityType<?> type) {
        EntityDefinition definition = DEFINITIONS.get(type);
        if (definition == null) {
            return null;
        }
        return ATTRIBUTES.computeIfAbsent(
                type,
                ignored -> Mob.createMobAttributes()
                        .add(Attributes.MAX_HEALTH, definition.maxHealth())
                        .add(Attributes.MOVEMENT_SPEED, definition.movementSpeed())
                        .add(Attributes.ATTACK_DAMAGE, definition.attackDamage())
                        .add(Attributes.FOLLOW_RANGE, 16.0)
                        .add(Attributes.TEMPT_RANGE)
                        .build());
    }

    /** Head hook of {@code DefaultAttributes.hasSupplier}: TRUE for mod mobs, else null. */
    public static Boolean hasAttributes(EntityType<?> type) {
        return DEFINITIONS.containsKey(type) ? Boolean.TRUE : null;
    }

    /** Skin textures of mod mobs, for the client renderers. */
    public static Map<EntityType<?>, ResourceId> textures() {
        return Map.copyOf(TEXTURES);
    }

    @SuppressWarnings("unchecked")
    public static <T> GameRule<T> rule(GameRuleKey<T> key) {
        GameRule<?> rule = RULES.get(key.id());
        if (rule == null) {
            throw new IllegalArgumentException("Game rule " + key.id() + " is not registered");
        }
        return (GameRule<T>) rule;
    }

    /** The current value of a game rule in {@code level}. */
    public static <T> T value(ServerLevel level, GameRuleKey<T> key) {
        return level.getGameRules().get(rule(key));
    }

    /** Sets a game rule in {@code level}. */
    public static <T> void set(ServerLevel level, GameRuleKey<T> key, T value) {
        level.getGameRules().set(rule(key), value, level.getServer());
    }

    /** True when {@code entity} is one of the mod mobs. */
    public static boolean isModMob(LivingEntity entity) {
        return entity instanceof VmlMob;
    }

    @SuppressWarnings("unchecked")
    private static GameRule<?> gameRule(GameRuleKey<?> key) {
        GameRuleCategory category = switch (key.category()) {
            case PLAYER -> GameRuleCategory.PLAYER;
            case MOBS -> GameRuleCategory.MOBS;
            case SPAWNING -> GameRuleCategory.SPAWNING;
            case DROPS -> GameRuleCategory.DROPS;
            case UPDATES -> GameRuleCategory.UPDATES;
            case CHAT -> GameRuleCategory.CHAT;
            case MISC -> GameRuleCategory.MISC;
        };
        if (key.type() == Boolean.class) {
            return new GameRule<>(
                    category,
                    GameRuleType.BOOL,
                    BoolArgumentType.bool(),
                    GameRuleTypeVisitor::visitBoolean,
                    Codec.BOOL,
                    value -> value ? 1 : 0,
                    (Boolean) key.defaultValue(),
                    FeatureFlagSet.of());
        }
        return new GameRule<>(
                category,
                GameRuleType.INT,
                IntegerArgumentType.integer(key.min(), key.max()),
                GameRuleTypeVisitor::visitInteger,
                Codec.intRange(key.min(), key.max()),
                value -> value,
                (Integer) key.defaultValue(),
                FeatureFlagSet.of());
    }

    private static MobCategory category(EntityDefinition definition) {
        return switch (definition.category()) {
            case CREATURE -> MobCategory.CREATURE;
            case MONSTER -> MobCategory.MONSTER;
            case AMBIENT -> MobCategory.AMBIENT;
            case WATER_CREATURE -> MobCategory.WATER_CREATURE;
        };
    }

    private static MobEffectCategory category(EffectDefinition definition) {
        return switch (definition.category()) {
            case BENEFICIAL -> MobEffectCategory.BENEFICIAL;
            case HARMFUL -> MobEffectCategory.HARMFUL;
            case NEUTRAL -> MobEffectCategory.NEUTRAL;
        };
    }
}
