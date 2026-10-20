package com.example.mymod;

import dev.polyloader.api.content.CreativeTab;
import dev.polyloader.api.content.item.ItemDefinition;
import dev.polyloader.api.content.item.ItemRarity;
import dev.polyloader.api.entity.PlayerView;
import dev.polyloader.api.event.server.ServerEvents;
import dev.polyloader.api.lifecycle.CommonModInitializer;
import dev.polyloader.api.lifecycle.ModContext;
import dev.polyloader.api.resource.ResourceId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Entry point of the mod; listed under entrypoints.common in poly.mod.json. */
public final class MyMod implements CommonModInitializer {

    private static final Logger LOGGER = LoggerFactory.getLogger("my_mod");

    @Override
    public void onInitializeCommon(ModContext context) {
        LOGGER.info("[{}] Hello from {} {}", context.modId(), context.modId(), context.modVersion());
        context.events()
                .register(
                        ServerEvents.STARTED,
                        server -> LOGGER.info("[{}] Server started at tick {}", context.modId(), server.tickCount()));

        // An item; its name and model come from src/main/resources/assets/my_mod.
        ResourceId ruby = context.content()
                .item(
                        "ruby",
                        ItemDefinition.builder()
                                .rarity(ItemRarity.RARE)
                                .creativeTab(CreativeTab.INGREDIENTS)
                                .build())
                .id();

        // An in-game test; run it with `./gradlew gameTests -PpolyTests=my_mod:*`.
        context.gameTests().register("ruby_can_be_given", test -> {
            PlayerView player = test.createMockPlayer();
            player.give(ruby, 2);
            test.assertTrue(player.countItem(ruby) == 2, "the player holds 2 rubies");
            test.succeed();
        });
    }
}
