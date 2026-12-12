package dev.plexusmodloader.compat.bridge;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.util.Objects;

/**
 * Where a host loader's patch moved a call that another loader's mixin injects right after, for that loader's mixin
 * classes as the host's own Mixin reads them (Forge on NeoForge, ADR-0051 67): in {@code targetClass}'s method {@code
 * method}, the host's patch removed the call {@code replaced}; {@code method} now calls {@code replacement}, a method of
 * {@code targetClass}, and the last call {@code replacement} makes before it returns is {@code replaced}. So the point
 * right after {@code replacement} in {@code method} is the point right after {@code replaced} was, and an {@code @Inject}
 * at {@code INVOKE} {@code replaced} with {@code shift = AFTER} moves to {@code INVOKE} {@code replacement}, still
 * {@code shift = AFTER} ({@link ForeignMixinRetargets}). An injection before the call, or at it without a shift, is not
 * the same point and does not move.
 *
 * <p>Unlike {@link InjectionPointReplacement}, which the bridge whose Mixin applies other loaders' mixins reads, these
 * rules rewrite the mixin class's own annotation, for a host whose loader's Mixin applies the mixin itself.
 *
 * @param targetClass the patched class, internal name ({@code
 *     net/minecraft/client/gui/screens/inventory/AbstractContainerScreen})
 * @param method the method's name, without a descriptor
 * @param replaced the call the patch removed, in Mixin's target notation ({@code Lowner;name(arguments)return})
 * @param replacement the call of a method of {@code targetClass} that took its place, in the same notation
 */
@ApiStability(StabilityLevel.INTERNAL)
public record ForeignMixinRetarget(String targetClass, String method, String replaced, String replacement) {

    public ForeignMixinRetarget {
        Objects.requireNonNull(targetClass, "targetClass");
        Objects.requireNonNull(method, "method");
        Objects.requireNonNull(replaced, "replaced");
        Objects.requireNonNull(replacement, "replacement");
    }
}
