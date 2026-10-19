package dev.voidmodloader.runtime;

import dev.voidmodloader.api.runtime.GameSide;
import dev.voidmodloader.api.system.SystemLookup;
import dev.voidmodloader.game.version.GameLaunchTarget;
import dev.voidmodloader.game.version.GameVersionAdapter;
import dev.voidmodloader.internal.transform.MethodTarget;
import dev.voidmodloader.internal.transform.ReplaceConstantReturnWithStaticCall;
import dev.voidmodloader.internal.transform.TransformFailurePolicy;
import dev.voidmodloader.internal.transform.TransformRuleDefinition;
import java.util.EnumSet;
import java.util.List;

/** Adapter for the synthetic game built by {@link VmlRuntimeTest}; registered via META-INF/services. */
public final class TestGameVersionAdapter implements GameVersionAdapter {

    static final String GAME_VERSION = "test-1";

    @Override
    public String adapterId() {
        return "test-game";
    }

    @Override
    public String gameVersion() {
        return GAME_VERSION;
    }

    @Override
    public String mainClass(GameLaunchTarget target) {
        return "fakegame.Main";
    }

    @Override
    public void bindSystems(SystemLookup systems) {
        TestGameHooks.bind(systems);
    }

    @Override
    public List<TransformRuleDefinition> builtInTransformRules() {
        return List.of(new TransformRuleDefinition(
                "test:brand",
                "vml",
                GAME_VERSION,
                EnumSet.allOf(GameSide.class),
                new MethodTarget("fakegame/Brand", "brand", "()Ljava/lang/String;"),
                new ReplaceConstantReturnWithStaticCall("vanilla", "dev/voidmodloader/runtime/TestGameHooks", "brand"),
                TransformFailurePolicy.DISABLE_RULE));
    }
}
