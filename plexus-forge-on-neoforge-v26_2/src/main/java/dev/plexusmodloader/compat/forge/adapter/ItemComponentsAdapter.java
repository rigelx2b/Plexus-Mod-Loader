package dev.plexusmodloader.compat.forge.adapter;

import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.world.item.Item;
import net.minecraftforge.event.GatherComponentsEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.ModifyDefaultComponentsEvent;

/**
 * Forge's {@code GatherComponentsEvent.Item} (ADR-0051 157), with which a mod adds default components to any item. Forge
 * posts it the first time {@code Item.components()} is asked and lays the added components over the item's own; NeoForge
 * lets {@code ModifyDefaultComponentsEvent} register initializers that the game runs for each item each time it builds
 * the default components ({@code javap -c}, Forge {@code 26.3-66.1.12}, NeoForge {@code 26.2.0.95} and {@code
 * 26.3.0.119}).
 *
 * <p>One initializer for every item posts Forge's event with the components built so far and sets the added ones. It
 * runs after the initializers NeoForge mods registered before it. A Forge listener is therefore asked again when the
 * components are built again, where Forge keeps the first answer for the session.
 *
 * <p>Thread: the thread that builds the default components.
 */
public final class ItemComponentsAdapter implements ForgeAdapter {

    @Override
    public void install(AdapterHost host) {
        host.mod()
                .addListener(
                        EventPriority.LOWEST,
                        false,
                        ModifyDefaultComponentsEvent.class,
                        event -> event.modifyMatching(
                                (item, components) -> true, (builder, registries, item) -> gather(builder, item)));
    }

    private static void gather(DataComponentMap.Builder builder, Item item) {
        if (!GatherComponentsEvent.Item.BUS.hasListeners()) {
            return;
        }
        GatherComponentsEvent.Item event = new GatherComponentsEvent.Item(item, builder.build());
        GatherComponentsEvent.Item.BUS.post(event);
        for (TypedDataComponent<?> component : event.getDataComponentMap()) {
            set(builder, component);
        }
    }

    private static <T> void set(DataComponentMap.Builder builder, TypedDataComponent<T> component) {
        DataComponentType<T> type = component.type();
        builder.set(type, component.value());
    }
}
