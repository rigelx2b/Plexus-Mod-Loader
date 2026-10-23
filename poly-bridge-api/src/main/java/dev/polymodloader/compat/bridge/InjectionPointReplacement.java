package dev.polymodloader.compat.bridge;

import dev.polymodloader.api.stability.ApiStability;
import dev.polymodloader.api.stability.StabilityLevel;
import java.util.Objects;

/**
 * Where a host loader's patch moved an injection point that other loaders' Mixins name (ADR-0021 G8): in {@code
 * targetClass}'s method {@code method}, the call or field {@code replaced} (Mixin's target notation, such as {@code
 * Lnet/minecraft/server/Bootstrap;wrapStreams()V}) is gone, and {@code replacement} stands at the same place with the
 * same meaning. A bridge whose Mixin applies another loader's mixins to the host's patched game moves such injections
 * there instead of dropping them.
 *
 * @param targetClass the patched class, internal name ({@code net/minecraft/server/Bootstrap})
 * @param method the method's name
 * @param replaced the vanilla injection target that the patch removed
 * @param replacement the target the patch put in its place
 */
@ApiStability(StabilityLevel.INTERNAL)
public record InjectionPointReplacement(String targetClass, String method, String replaced, String replacement) {

    public InjectionPointReplacement {
        Objects.requireNonNull(targetClass, "targetClass");
        Objects.requireNonNull(method, "method");
        Objects.requireNonNull(replaced, "replaced");
        Objects.requireNonNull(replacement, "replacement");
    }
}
