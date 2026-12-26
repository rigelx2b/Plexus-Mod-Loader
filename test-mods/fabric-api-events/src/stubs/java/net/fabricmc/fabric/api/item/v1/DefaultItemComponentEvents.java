package net.fabricmc.fabric.api.item.v1;

import java.util.function.Predicate;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.world.item.Item;

/** Compile-time stand-in for Fabric API's {@code DefaultItemComponentEvents}; never packaged. */
public final class DefaultItemComponentEvents {
    public static final Event<ModifyCallback> MODIFY = null;

    private DefaultItemComponentEvents() {}

    public interface ModifyContext {
        void modify(Predicate<Item> itemPredicate, ModifyConsumer builderConsumer);
    }

    public interface ModifyCallback {
        void modify(ModifyContext context);
    }

    public interface ModifyConsumer {
        void modify(DataComponentMap.Builder builder, HolderLookup.Provider lookupProvider, Item item);
    }
}
