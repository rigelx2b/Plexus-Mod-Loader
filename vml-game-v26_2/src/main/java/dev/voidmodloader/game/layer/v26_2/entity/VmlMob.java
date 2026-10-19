package dev.voidmodloader.game.layer.v26_2.entity;

import dev.voidmodloader.api.content.entity.EntityDefinition;
import dev.voidmodloader.api.content.entity.EntityInteraction;
import dev.voidmodloader.api.entity.LivingEntityView;
import dev.voidmodloader.api.entity.PlayerView;
import dev.voidmodloader.game.layer.v26_2.Views;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/** A mod mob: the game's pathfinding mob with goals chosen by the {@link EntityDefinition}. */
public final class VmlMob extends PathfinderMob {

    /** {@code Mob}'s constructor calls {@link #registerGoals()} before fields are set. */
    private static final ThreadLocal<EntityDefinition> CONSTRUCTING = new ThreadLocal<>();

    private final EntityDefinition definition;

    private VmlMob(EntityType<? extends PathfinderMob> type, Level level, EntityDefinition definition) {
        super(type, level);
        this.definition = definition;
    }

    static VmlMob create(EntityType<VmlMob> type, Level level, EntityDefinition definition) {
        CONSTRUCTING.set(definition);
        try {
            return new VmlMob(type, level, definition);
        } finally {
            CONSTRUCTING.remove();
        }
    }

    @Override
    protected void registerGoals() {
        EntityDefinition constructing = CONSTRUCTING.get();
        if (constructing == null) {
            return;
        }
        goalSelector.addGoal(0, new FloatGoal(this));
        if (constructing.panicWhenHurt()) {
            goalSelector.addGoal(1, new PanicGoal(this, 1.25));
        }
        if (constructing.attackPlayers()) {
            goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.0, false));
            targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, Player.class, true));
        }
        constructing.temptedBy().ifPresent(item -> {
            Item temptation = Views.item(item);
            goalSelector.addGoal(3, new TemptGoal(this, 1.1, stack -> stack.is(temptation), false));
        });
        if (constructing.wander()) {
            goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 1.0));
        }
        if (constructing.lookAtPlayers()) {
            goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 6.0f));
            goalSelector.addGoal(7, new RandomLookAroundGoal(this));
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide() && isAlive()) {
            definition.behavior().onServerTick((LivingEntityView) Views.entity(this));
        }
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        PlayerView playerView = Views.player(player);
        dev.voidmodloader.api.world.InteractionResult result = definition
                .behavior()
                .onInteract(
                        new EntityInteraction(Views.world(level()), (LivingEntityView) Views.entity(this), playerView));
        return switch (result) {
            case SUCCESS -> InteractionResult.SUCCESS;
            case CONSUME -> InteractionResult.CONSUME;
            case FAIL -> InteractionResult.FAIL;
            case PASS -> super.mobInteract(player, hand);
        };
    }

    @Override
    public String toString() {
        return "VmlMob[" + BuiltInRegistries.ENTITY_TYPE.getKey(getType()) + "]";
    }
}
