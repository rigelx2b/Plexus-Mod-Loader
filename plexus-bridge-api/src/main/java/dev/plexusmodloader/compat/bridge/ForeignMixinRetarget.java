package dev.plexusmodloader.compat.bridge;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.util.Objects;

/**
 * Where a host loader's patch moved a call that another loader's mixin injects at, for that loader's mixin classes as
 * the host's own Mixin reads them (Forge on NeoForge, ADR-0051 67 and 73). {@link #kind()} says how; {@link
 * ForeignMixinRetargets} checks the patched class for that shape before it moves anything.
 *
 * <p>Unlike {@link InjectionPointReplacement}, which the bridge whose Mixin applies other loaders' mixins reads, these
 * rules rewrite the mixin class's own annotation, for a host whose loader's Mixin applies the mixin itself.
 *
 * @param targetClass the patched class, internal name ({@code
 *     net/minecraft/client/gui/screens/inventory/AbstractContainerScreen})
 * @param method the method's name, without a descriptor
 * @param replaced the call the patch moved out of {@code method}, in Mixin's target notation ({@code
 *     Lowner;name(arguments)return})
 * @param replacement for {@link Kind#AFTER_CALL}, the call of a method of {@code targetClass} that took its place, in
 *     the same notation; for {@link Kind#MOVED_BODY}, the name and descriptor ({@code name(arguments)return}) of the
 *     method of {@code targetClass} that now holds {@code method}'s body
 * @param kind how {@code replacement} stands for {@code replaced}
 */
@ApiStability(StabilityLevel.INTERNAL)
public record ForeignMixinRetarget(String targetClass, String method, String replaced, String replacement, Kind kind) {

    /** How the host's patch moved {@code replaced}. */
    public enum Kind {
        /**
         * In {@code method}, the host's patch removed the call {@code replaced}; {@code method} now calls {@code
         * replacement}, a method of {@code targetClass}, and the last call {@code replacement} makes before it returns
         * is {@code replaced}. So the point right after {@code replacement} in {@code method} is the point right after
         * {@code replaced} was, and an {@code @Inject} at {@code INVOKE} {@code replaced} with {@code shift = AFTER}
         * moves to {@code INVOKE} {@code replacement}, still {@code shift = AFTER}. An injection before the call, or at
         * it without a shift, is not the same point and does not move (ADR-0051 67).
         */
        AFTER_CALL,
        /**
         * The host's patch moved {@code method}'s body into {@code replacement}, a method of {@code targetClass} with
         * the same descriptor and the same {@code static}-ness, which {@code method} now calls once after the host's
         * own code (NeoForge 26.3.0.119's {@code SoundEngine.play}, which posts its sound event and then calls {@code
         * playWithoutEvent} with the sound it got back). An injector into {@code method} at {@code INVOKE} {@code
         * replaced} moves into {@code replacement}: its {@code method} selector names {@code replacement} instead, and
         * its handler keeps fitting, as the descriptor is the same (ADR-0051 73).
         */
        MOVED_BODY
    }

    /** A rule of {@link Kind#AFTER_CALL}. */
    public ForeignMixinRetarget(String targetClass, String method, String replaced, String replacement) {
        this(targetClass, method, replaced, replacement, Kind.AFTER_CALL);
    }

    public ForeignMixinRetarget {
        Objects.requireNonNull(targetClass, "targetClass");
        Objects.requireNonNull(method, "method");
        Objects.requireNonNull(replaced, "replaced");
        Objects.requireNonNull(replacement, "replacement");
        Objects.requireNonNull(kind, "kind");
    }
}
