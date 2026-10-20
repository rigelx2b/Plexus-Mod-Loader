package dev.polyloader.runtime.metadata;

import java.util.List;
import java.util.Map;

/**
 * One entry of {@code transforms} in {@code poly.mod.json}. The metadata module only checks the
 * shape; the runtime turns it into an engine rule and the planner validates it against the game.
 *
 * @param id rule ID, must be {@code <mod id>:<path>}
 * @param minecraft exact Minecraft version the target was verified against
 * @param sides {@code client} and/or {@code dedicated_server}
 * @param owner target class (JVM internal name)
 * @param method target method name
 * @param descriptor target method descriptor
 * @param actionType action identifier, e.g. {@code replace_returned_string_constant}
 * @param actionArguments action parameters
 * @param abortOnFailure true for {@code "onFailure": "abort_startup"}, false for {@code "disable_rule"}
 */
public record TransformDeclaration(
        String id,
        String minecraft,
        List<String> sides,
        String owner,
        String method,
        String descriptor,
        String actionType,
        Map<String, String> actionArguments,
        boolean abortOnFailure) {

    /** Action types this PolyLoader version understands, with their required arguments. */
    public static final Map<String, List<String>> ACTIONS =
            Map.of("replace_returned_string_constant", List.of("expected", "replacement"));

    public TransformDeclaration {
        sides = List.copyOf(sides);
        actionArguments = Map.copyOf(actionArguments);
    }
}
