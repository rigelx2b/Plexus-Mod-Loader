package com.example.forgeonneoforgeregistries;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.IForgeRegistry;
import net.minecraftforge.registries.RegistryObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Forge on NeoForge, F-N4: a Forge mod that registers an item with a {@code DeferredRegister} made from {@code
 * ForgeRegistries.ITEMS} (read while the mod is constructed) and, once the server has started, looks things up in the
 * game's registries through {@code ForgeRegistries}: by name and by value, a defaulted registry's default, membership,
 * the values, holders and iteration.
 */
@Mod(ForgeOnNeoForgeRegistries.MOD_ID)
public final class ForgeOnNeoForgeRegistries {

    static final String MOD_ID = "forge_on_neoforge_registries";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MOD_ID);

    static final RegistryObject<Item> ITEM =
            ITEMS.register("probe_item", () -> new Item(new Item.Properties().setId(ITEMS.key("probe_item"))));

    public ForgeOnNeoForgeRegistries(FMLJavaModLoadingContext context) {
        ITEMS.register(context.getModBusGroup());
        ServerStartedEvent.BUS.addListener(ForgeOnNeoForgeRegistries::serverStarted);
        LOGGER.info("[{}] constructed", MOD_ID);
    }

    private static void serverStarted(ServerStartedEvent event) {
        Identifier id = Identifier.fromNamespaceAndPath(MOD_ID, "probe_item");
        Item item = ITEM.get();
        boolean registered = BuiltInRegistries.ITEM.getValue(id) == item
                && ForgeRegistries.ITEMS.getValue(id) == item
                && id.equals(ForgeRegistries.ITEMS.getKey(item))
                && ForgeRegistries.ITEMS.containsKey(id)
                && ForgeRegistries.ITEMS.containsValue(item)
                && ForgeRegistries.ITEMS
                        .getResourceKey(item)
                        .map(ResourceKey::identifier)
                        .orElseThrow()
                        .equals(id);
        LOGGER.info("[{}] item registered through ForgeRegistries.ITEMS: {}", MOD_ID, registered);

        Identifier stone = Identifier.withDefaultNamespace("stone");
        Identifier missing = Identifier.fromNamespaceAndPath(MOD_ID, "missing");
        boolean blocks = ForgeRegistries.BLOCKS.getValue(stone) == Blocks.STONE
                && stone.equals(ForgeRegistries.BLOCKS.getKey(Blocks.STONE))
                && ForgeRegistries.BLOCKS.getValue(missing) == Blocks.AIR
                && Identifier.withDefaultNamespace("air").equals(ForgeRegistries.BLOCKS.getDefaultKey())
                && !ForgeRegistries.BLOCKS.containsKey(missing)
                && ForgeRegistries.BLOCKS.getRegistryKey().equals(Registries.BLOCK)
                && ForgeRegistries.BLOCKS.getRegistryName().equals(Registries.BLOCK.identifier());
        LOGGER.info("[{}] game blocks through ForgeRegistries.BLOCKS: {}", MOD_ID, blocks);

        int effects = 0;
        for (MobEffect ignored : ForgeRegistries.MOB_EFFECTS) {
            effects++;
        }
        boolean values = effects == BuiltInRegistries.MOB_EFFECT.size()
                && ForgeRegistries.ENTITY_TYPES.getValues().size() == BuiltInRegistries.ENTITY_TYPE.size()
                && ForgeRegistries.ENTITY_TYPES.getKeys().size() == BuiltInRegistries.ENTITY_TYPE.size()
                && ForgeRegistries.ENTITY_TYPES.getEntries().size() == BuiltInRegistries.ENTITY_TYPE.size()
                && !ForgeRegistries.ENTITY_TYPES.isEmpty()
                && ForgeRegistries.ITEMS.getDefaultKey() != null
                && ForgeRegistries.SOUND_EVENTS.getDefaultKey() == null;
        LOGGER.info("[{}] values, keys and iteration through ForgeRegistries: {}", MOD_ID, values);

        boolean holders = ForgeRegistries.SOUND_EVENTS
                        .getHolder(SoundEvents.ANVIL_LAND.location())
                        .map(holder -> holder.value() == SoundEvents.ANVIL_LAND)
                        .orElse(false)
                && ForgeRegistries.BLOCKS
                        .getHolder(ResourceKey.create(Registries.BLOCK, stone))
                        .map(holder -> holder.value() == Blocks.STONE)
                        .orElse(false)
                && ForgeRegistries.ITEMS
                        .getHolder(item)
                        .map(holder -> holder.value() == item)
                        .orElse(false)
                && ForgeRegistries.BLOCKS.getHolder(missing).isEmpty();
        LOGGER.info("[{}] holders through ForgeRegistries: {}", MOD_ID, holders);
        everyField();
    }

    /**
     * Every {@code IForgeRegistry} field of {@code ForgeRegistries}, read reflectively so that a release with fewer
     * fields (26.3) is covered too: the fields whose registry the game does not have among its built-in ones, and the
     * fields whose registry has a default key (Forge gives one to the registries it makes with a default name).
     */
    private static void everyField() {
        Set<String> unresolved = new TreeSet<>();
        Set<String> defaulted = new TreeSet<>();
        for (Field field : ForgeRegistries.class.getFields()) {
            if (!Modifier.isStatic(field.getModifiers()) || !IForgeRegistry.class.isAssignableFrom(field.getType())) {
                continue;
            }
            try {
                IForgeRegistry<?> registry = (IForgeRegistry<?>) field.get(null);
                registry.isEmpty();
                if (registry.getDefaultKey() != null) {
                    defaulted.add(field.getName());
                }
            } catch (IllegalAccessException | RuntimeException e) {
                unresolved.add(field.getName());
            }
        }
        LOGGER.info("[{}] ForgeRegistries fields without a game registry: {}", MOD_ID, unresolved);
        LOGGER.info("[{}] ForgeRegistries fields with a default key: {}", MOD_ID, defaulted);
    }
}
