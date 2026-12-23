package dev.plexusmodloader.compat.forge.adapter;

import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.common.util.Result;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * Forge's living entity events whose NeoForge counterpart takes the answer another way (ADR-0051 169):
 *
 * <ul>
 *   <li>{@code LivingDamageEvent}: NeoForge's {@code LivingDamageEvent.Pre}, which holds the damage after armor and
 *       absorption too. It cannot be cancelled; a cancelled Forge event sets the damage to 0, as Forge's hook does.
 *   <li>{@code LivingEvent.LivingTickEvent}: NeoForge's {@code EntityTickEvent.Pre} of a living entity. Forge posts it
 *       inside {@code LivingEntity.tick}, NeoForge just before the call; cancelled, neither ticks the entity.
 *   <li>{@code MobEffectEvent.Applicable}: Forge's {@code Result} as NeoForge's.
 *   <li>{@code MobEffectEvent.Remove}: NeoForge's names the effect by its holder, and has no instance when the entity does
 *       not have the effect.
 * </ul>
 *
 * <p>Thread: the entity's own.
 */
public final class LivingEventsAdapter implements ForgeAdapter {

    @Override
    public void install(AdapterHost host) {
        host.game()
                .addListener(
                        EventPriority.NORMAL,
                        false,
                        net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Pre.class,
                        LivingEventsAdapter::damage);
        host.game().addListener(EventPriority.NORMAL, false, EntityTickEvent.Pre.class, LivingEventsAdapter::tick);
        host.game()
                .addListener(
                        EventPriority.NORMAL,
                        false,
                        net.neoforged.neoforge.event.entity.living.MobEffectEvent.Applicable.class,
                        LivingEventsAdapter::applicable);
        host.game()
                .addListener(
                        EventPriority.NORMAL,
                        false,
                        net.neoforged.neoforge.event.entity.living.MobEffectEvent.Remove.class,
                        LivingEventsAdapter::remove);
    }

    private static void damage(net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Pre event) {
        if (!LivingDamageEvent.BUS.hasListeners()) {
            return;
        }
        LivingDamageEvent forge = new LivingDamageEvent(event.getEntity(), event.getSource(), event.getNewDamage());
        if (LivingDamageEvent.BUS.post(forge)) {
            event.setNewDamage(0);
        } else if (forge.getAmount() != event.getNewDamage()) {
            event.setNewDamage(forge.getAmount());
        }
    }

    private static void tick(EntityTickEvent.Pre event) {
        if (LivingEvent.LivingTickEvent.BUS.hasListeners()
                && event.getEntity() instanceof LivingEntity living
                && LivingEvent.LivingTickEvent.BUS.post(new LivingEvent.LivingTickEvent(living))) {
            event.setCanceled(true);
        }
    }

    private static void remove(net.neoforged.neoforge.event.entity.living.MobEffectEvent.Remove event) {
        if (MobEffectEvent.Remove.BUS.hasListeners()
                && MobEffectEvent.Remove.BUS.post(new MobEffectEvent.Remove(
                        event.getEntity(), event.getEffect().value(), event.getEffectInstance()))) {
            event.setCanceled(true);
        }
    }

    private static void applicable(net.neoforged.neoforge.event.entity.living.MobEffectEvent.Applicable event) {
        if (!MobEffectEvent.Applicable.BUS.hasListeners()) {
            return;
        }
        MobEffectEvent.Applicable forge = new MobEffectEvent.Applicable(event.getEntity(), event.getEffectInstance());
        MobEffectEvent.Applicable.BUS.post(forge);
        if (forge.getResult() != Result.DEFAULT) {
            event.setResult(
                    forge.getResult() == Result.ALLOW
                            ? net.neoforged.neoforge.event.entity.living.MobEffectEvent.Applicable.Result.APPLY
                            : net.neoforged.neoforge.event.entity.living.MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
        }
    }
}
