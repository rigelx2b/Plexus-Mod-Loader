package dev.voidmodloader.game.version.v26_2;

import dev.voidmodloader.api.runtime.GameSide;
import dev.voidmodloader.api.system.SystemLookup;
import dev.voidmodloader.game.version.EventPublisher;
import dev.voidmodloader.game.version.GameLaunchTarget;
import dev.voidmodloader.game.version.GameVersionAdapter;
import dev.voidmodloader.internal.transform.InjectStaticCallAtHead;
import dev.voidmodloader.internal.transform.MethodTarget;
import dev.voidmodloader.internal.transform.ReplaceConstantReturnWithStaticCall;
import dev.voidmodloader.internal.transform.TransformFailurePolicy;
import dev.voidmodloader.internal.transform.TransformRuleDefinition;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Adapter for Minecraft: Java Edition 26.2 (Java 25, unobfuscated release, ADR-0001). The class and
 * method names below were verified with {@code javap} against the 26.2 client jar
 * (SHA-1 {@code 2dc72797acbc1b63fc16a11c4ac393605f453754}).
 */
public final class Minecraft26_2Adapter implements GameVersionAdapter {

    static final String GAME_VERSION = "26.2";
    private static final String HOOKS = "dev/voidmodloader/game/version/v26_2/Minecraft26_2Hooks";

    @Override
    public String adapterId() {
        return "minecraft-" + GAME_VERSION;
    }

    @Override
    public String gameVersion() {
        return GAME_VERSION;
    }

    @Override
    public String mainClass(GameLaunchTarget target) {
        return switch (target) {
            case CLIENT -> "net.minecraft.client.main.Main";
            case DEDICATED_SERVER -> "net.minecraft.server.Main";
            // Mojang's headless GameTest runner; ships in the server jar (verified with javap).
            case GAME_TEST_SERVER -> "net.minecraft.gametest.Main";
        };
    }

    /**
     * Routes the game's mod brand to the {@code vml:game_brand} system. Vanilla returns
     * {@code "vanilla"}; any other brand makes Minecraft report itself as modded (window title,
     * crash reports, server brand). Both rules are optional features, so a mismatch disables the
     * rule instead of stopping the launch.
     */
    @Override
    public void bindSystems(SystemLookup systems) {
        Minecraft26_2Hooks.bind(systems);
    }

    @Override
    public void bindEvents(EventPublisher events) {
        Minecraft26_2Hooks.bindEvents(events);
    }

    @Override
    public List<TransformRuleDefinition> builtInTransformRules() {
        return List.of(
                new TransformRuleDefinition(
                        "vml:client_brand",
                        "vml",
                        GAME_VERSION,
                        Set.of(GameSide.CLIENT),
                        new MethodTarget(
                                "net/minecraft/client/ClientBrandRetriever",
                                "getClientModName",
                                "()Ljava/lang/String;"),
                        new ReplaceConstantReturnWithStaticCall("vanilla", HOOKS, "clientModName"),
                        TransformFailurePolicy.DISABLE_RULE),
                new TransformRuleDefinition(
                        "vml:server_brand",
                        "vml",
                        GAME_VERSION,
                        EnumSet.allOf(GameSide.class),
                        new MethodTarget(
                                "net/minecraft/server/MinecraftServer", "getServerModName", "()Ljava/lang/String;"),
                        new ReplaceConstantReturnWithStaticCall("vanilla", HOOKS, "serverModName"),
                        TransformFailurePolicy.DISABLE_RULE),
                // Server lifecycle events. tickServer and stopServer are declared on MinecraftServer and
                // called by every server kind (dedicated, integrated, game test); verified with javap.
                new TransformRuleDefinition(
                        "vml:server_tick_events",
                        "vml",
                        GAME_VERSION,
                        EnumSet.allOf(GameSide.class),
                        new MethodTarget(
                                "net/minecraft/server/MinecraftServer",
                                "tickServer",
                                "(Ljava/util/function/BooleanSupplier;)V"),
                        new InjectStaticCallAtHead(HOOKS, "onServerTick"),
                        TransformFailurePolicy.DISABLE_RULE),
                new TransformRuleDefinition(
                        "vml:server_stopping_event",
                        "vml",
                        GAME_VERSION,
                        EnumSet.allOf(GameSide.class),
                        new MethodTarget("net/minecraft/server/MinecraftServer", "stopServer", "()V"),
                        new InjectStaticCallAtHead(HOOKS, "onServerStopping"),
                        TransformFailurePolicy.DISABLE_RULE));
    }
}
