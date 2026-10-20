package dev.polyloader.runtime.transform;

import dev.polyloader.api.runtime.GameSide;
import dev.polyloader.internal.transform.MethodTarget;
import dev.polyloader.internal.transform.MethodTransformAction;
import dev.polyloader.internal.transform.ReplaceReturnedStringConstant;
import dev.polyloader.internal.transform.TransformFailurePolicy;
import dev.polyloader.internal.transform.TransformRuleDefinition;
import dev.polyloader.runtime.metadata.ModMetadata;
import dev.polyloader.runtime.metadata.TransformDeclaration;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Turns the {@code transforms} declared in {@code poly.mod.json} into engine rules. The planner then
 * validates them against the game exactly like PolyLoader's own rules: target, descriptor, precondition,
 * conflicts with every other rule (including PolyLoader's), and game version.
 */
public final class ModTransformRules {

    /**
     * Converted rules plus problems for declarations that could not be converted.
     *
     * @param rules engine rules
     * @param problems one line per unconvertible declaration
     */
    public record Result(List<TransformRuleDefinition> rules, List<String> problems) {
        public Result {
            rules = List.copyOf(rules);
            problems = List.copyOf(problems);
        }
    }

    private ModTransformRules() {}

    /** Converts every transform declared by {@code mods}. */
    public static Result from(List<ModMetadata> mods) {
        List<TransformRuleDefinition> rules = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        for (ModMetadata mod : mods) {
            for (TransformDeclaration declaration : mod.transforms()) {
                try {
                    rules.add(new TransformRuleDefinition(
                            declaration.id(),
                            mod.id().value(),
                            declaration.minecraft(),
                            sides(declaration.sides()),
                            new MethodTarget(declaration.owner(), declaration.method(), declaration.descriptor()),
                            action(declaration),
                            declaration.abortOnFailure()
                                    ? TransformFailurePolicy.ABORT_STARTUP
                                    : TransformFailurePolicy.DISABLE_RULE));
                } catch (IllegalArgumentException invalid) {
                    problems.add("POLY-METADATA-015 mod=" + mod.id() + " transform=" + declaration.id() + ": "
                            + invalid.getMessage());
                }
            }
        }
        return new Result(rules, problems);
    }

    private static Set<GameSide> sides(List<String> sides) {
        Set<GameSide> result = EnumSet.noneOf(GameSide.class);
        for (String side : sides) {
            result.add(side.equals("client") ? GameSide.CLIENT : GameSide.DEDICATED_SERVER);
        }
        return result;
    }

    private static MethodTransformAction action(TransformDeclaration declaration) {
        return switch (declaration.actionType()) {
            case "replace_returned_string_constant" ->
                new ReplaceReturnedStringConstant(
                        declaration.actionArguments().get("expected"),
                        declaration.actionArguments().get("replacement"));
            default -> throw new IllegalArgumentException("unsupported action " + declaration.actionType());
        };
    }
}
