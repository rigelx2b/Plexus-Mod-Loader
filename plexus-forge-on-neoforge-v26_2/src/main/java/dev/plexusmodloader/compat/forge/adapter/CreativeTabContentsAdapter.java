package dev.plexusmodloader.compat.forge.adapter;

import java.util.Map;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackLinkedSet;
import net.minecraftforge.common.util.MutableHashedLinkedMap;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.bus.api.EventPriority;

/**
 * Forge's {@code BuildCreativeModeTabContentsEvent} from NeoForge's event of that name (ADR-0051 102). Both are posted
 * for each creative tab as the game builds its contents: Forge's {@code ForgeHooks.onCreativeModeTabBuildContents}
 * posts a record event on its static bus with a {@code MutableHashedLinkedMap} of stacks ({@code
 * ItemStackLinkedSet.TYPE_AND_TAG}, a stack added twice becomes {@code PARENT_AND_SEARCH_TABS}) and then hands the map's
 * entries to the tab's output; NeoForge posts a mod bus event that keeps the tab's parent and search entries in two
 * sets, whose {@code accept} throws on a stack already there ({@code javap}, Forge {@code 26.2-65.1.9}, NeoForge {@code
 * 26.2.0.95}).
 *
 * <p>For each NeoForge event this posts one Forge event with an empty map, when a Forge mod listens, and adds each
 * stack the Forge mods accepted to NeoForge's parent or search entries it is not in yet, in the order they accepted
 * them, after the entries already there. Forge mods may only add stacks: the event's map ({@code getEntries}) is not
 * allowed by the scope check, so no Forge mod reorders or removes the tab's entries.
 *
 * <p>Thread: the thread that builds the creative tabs (the client's main thread).
 */
public final class CreativeTabContentsAdapter implements ForgeAdapter {

    @Override
    public void install(AdapterHost host) {
        host.mod()
                .addListener(
                        EventPriority.NORMAL,
                        false,
                        net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent.class,
                        CreativeTabContentsAdapter::pass);
    }

    private static void pass(net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent event) {
        if (!BuildCreativeModeTabContentsEvent.BUS.hasListeners()) {
            return;
        }
        MutableHashedLinkedMap<ItemStack, CreativeModeTab.TabVisibility> entries = new MutableHashedLinkedMap<>(
                ItemStackLinkedSet.TYPE_AND_TAG,
                (stack, left, right) -> CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS);
        BuildCreativeModeTabContentsEvent.BUS.post(new BuildCreativeModeTabContentsEvent(
                event.getTab(), event.getTabKey(), event.getParameters(), entries));
        for (Map.Entry<ItemStack, CreativeModeTab.TabVisibility> entry : entries) {
            ItemStack stack = entry.getKey();
            CreativeModeTab.TabVisibility visibility = entry.getValue();
            if (visibility != CreativeModeTab.TabVisibility.SEARCH_TAB_ONLY
                    && !event.getParentEntries().contains(stack)) {
                event.accept(stack, CreativeModeTab.TabVisibility.PARENT_TAB_ONLY);
            }
            if (visibility != CreativeModeTab.TabVisibility.PARENT_TAB_ONLY
                    && !event.getSearchEntries().contains(stack)) {
                event.accept(stack, CreativeModeTab.TabVisibility.SEARCH_TAB_ONLY);
            }
        }
    }
}
