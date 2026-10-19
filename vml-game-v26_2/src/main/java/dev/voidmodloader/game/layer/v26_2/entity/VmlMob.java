package dev.voidmodloader.game.layer.v26_2.entity;

import dev.voidmodloader.api.content.entity.EntityDefinition;
import dev.voidmodloader.api.content.entity.EntityInteraction;
import dev.voidmodloader.api.entity.LivingEntityView;
import dev.voidmodloader.api.entity.PlayerView;
import dev.voidmodloader.game.layer.v26_2.Views;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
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
import net.minecraft.world.phys.Vec3;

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
            VmlMob mob = new VmlMob(type, level, definition);
            mob.setNoGravity(definition.noGravity());
            return mob;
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
        for (EntityDefinition.GoalEntry entry : constructing.goals()) {
            VmlGoal goal = new VmlGoal(this, entry.factory().get());
            (entry.target() ? targetSelector : goalSelector).addGoal(entry.priority(), goal);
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
            case PASS -> mount(player, hand);
        };
    }

    /** Using a rideable mob with an empty hand climbs on. */
    private InteractionResult mount(Player player, InteractionHand hand) {
        if (definition.riding() == EntityDefinition.Riding.NONE
                || player.isSecondaryUseActive()
                || isVehicle()
                || !player.getItemInHand(hand).isEmpty()) {
            return super.mobInteract(player, hand);
        }
        if (!level().isClientSide()) {
            player.startRiding(this);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return definition != null
                && definition.riding() != EntityDefinition.Riding.NONE
                && getPassengers().isEmpty();
    }

    @Override
    public LivingEntity getControllingPassenger() {
        if (definition != null
                && definition.riding() == EntityDefinition.Riding.STEERABLE
                && getFirstPassenger() instanceof Player rider) {
            return rider;
        }
        return super.getControllingPassenger();
    }

    @Override
    protected void tickRidden(Player controller, Vec3 riddenInput) {
        super.tickRidden(controller, riddenInput);
        setRot(controller.getYRot(), controller.getXRot() * 0.5f);
        yRotO = yBodyRot = yHeadRot = getYRot();
    }

    @Override
    protected Vec3 getRiddenInput(Player controller, Vec3 selfInput) {
        float forward = controller.zza <= 0.0f ? controller.zza * 0.25f : controller.zza;
        return new Vec3(controller.xxa * 0.5f, 0.0, forward);
    }

    @Override
    protected float getRiddenSpeed(Player controller) {
        return (float) getAttributeValue(Attributes.MOVEMENT_SPEED);
    }

    @Override
    public boolean isPushable() {
        return (definition == null || definition.pushable()) && super.isPushable();
    }

    @Override
    public String toString() {
        return "VmlMob[" + BuiltInRegistries.ENTITY_TYPE.getKey(getType()) + "]";
    }
}
