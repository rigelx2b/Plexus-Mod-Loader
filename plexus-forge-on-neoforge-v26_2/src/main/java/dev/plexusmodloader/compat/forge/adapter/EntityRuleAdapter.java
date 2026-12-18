package dev.plexusmodloader.compat.forge.adapter;

import net.minecraftforge.event.entity.EntityMobGriefingEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * Forge's events that ask whether something an entity does may happen: {@code LivingAttackEvent} from NeoForge's {@code
 * LivingIncomingDamageEvent} (cancelling either stops the damage), {@code EntityMobGriefingEvent}, whose result stands
 * over the game rule as in NeoForge's, and {@code ProjectileImpactEvent}, where the game Forge patches skips the hit for
 * every answer but {@code DEFAULT}, which is cancelling NeoForge's.
 */
public final class EntityRuleAdapter implements ForgeAdapter {

    @Override
    public void install(AdapterHost host) {
        host.game()
                .addListener(EventPriority.NORMAL, false, LivingIncomingDamageEvent.class, EntityRuleAdapter::attacked);
        host.game()
                .addListener(
                        EventPriority.NORMAL,
                        false,
                        net.neoforged.neoforge.event.entity.EntityMobGriefingEvent.class,
                        EntityRuleAdapter::griefing);
        host.game()
                .addListener(
                        EventPriority.NORMAL,
                        false,
                        net.neoforged.neoforge.event.entity.ProjectileImpactEvent.class,
                        EntityRuleAdapter::impact);
    }

    private static void attacked(LivingIncomingDamageEvent event) {
        if (LivingAttackEvent.BUS.hasListeners()
                && LivingAttackEvent.BUS.post(
                        new LivingAttackEvent(event.getEntity(), event.getSource(), event.getAmount()))) {
            event.setCanceled(true);
        }
    }

    private static void griefing(net.neoforged.neoforge.event.entity.EntityMobGriefingEvent event) {
        if (!EntityMobGriefingEvent.BUS.hasListeners()) {
            return;
        }
        switch (EntityMobGriefingEvent.BUS
                .fire(new EntityMobGriefingEvent(event.getEntity()))
                .getResult()) {
            case ALLOW -> event.setCanGrief(true);
            case DENY -> event.setCanGrief(false);
            case DEFAULT -> {}
        }
    }

    private static void impact(net.neoforged.neoforge.event.entity.ProjectileImpactEvent event) {
        if (ProjectileImpactEvent.BUS.hasListeners()
                && ProjectileImpactEvent.BUS
                                .fire(new ProjectileImpactEvent(event.getProjectile(), event.getRayTraceResult()))
                                .getImpactResult()
                        != ProjectileImpactEvent.ImpactResult.DEFAULT) {
            event.setCanceled(true);
        }
    }
}
