package dev.plexusmodloader.compat.bridge;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.util.Objects;

/**
 * Where a host loader's patch moved an injection point that other loaders' Mixins name (ADR-0021 G8): in {@code
 * targetClass}'s method {@code method}, the call or field {@code replaced} (Mixin's target notation, such as {@code
 * Lnet/minecraft/server/Bootstrap;wrapStreams()V}) is gone, and {@code replacement} takes its place as {@code placement}
 * says. A bridge whose Mixin applies another loader's mixins to the host's patched game moves such injections there
 * instead of dropping them. It checks the patched classes first (the replacement is in the method, and a helper makes the
 * replaced call) and leaves an injection out when they do not have that shape.
 *
 * @param targetClass the patched class, internal name ({@code net/minecraft/server/Bootstrap})
 * @param method the method's name
 * @param replaced the vanilla injection target that the patch removed
 * @param replacement the target the patch put in its place
 * @param placement how {@code replacement} stands for {@code replaced}
 */
@ApiStability(StabilityLevel.INTERNAL)
public record InjectionPointReplacement(
        String targetClass, String method, String replaced, String replacement, Placement placement) {

    /** How the host's replacement stands for the injection point its patch removed. */
    public enum Placement {
        /**
         * {@code replacement} stands where {@code replaced} stood, with the same meaning: an injection that only needs
         * the place ({@code @Inject}) moves there, and one bound to the call itself ({@code @Redirect}, {@code
         * @WrapOperation}, ...) only when both have the same owner and descriptor.
         */
        SAME_PLACE,
        /**
         * {@code replacement} is a call, in {@code method}, of a method of {@code targetClass} that returns {@code
         * boolean}; that helper now makes the {@code replaced} call itself and returns true exactly when it did. An
         * {@code @Inject} that ran before {@code replaced} runs right after each such helper call that returned true,
         * with {@code method}'s parameters and locals at that call (Forge's {@code ServerPlayerGameMode.removeBlock},
         * which calls {@code Block.destroy} only when it removed the block).
         */
        AFTER_TRUE_RESULT,
        /**
         * {@code replacement} is the name and descriptor ({@code name(descriptor)}) of another method of {@code
         * targetClass} into which the host's patch moved {@code method}'s body, including {@code replaced} (NeoForge's
         * {@code ServerConfigurationPacketListenerImpl.runConfiguration()V} and {@code
         * Language.parseTranslations(BiConsumer, BiConsumer, String)V}). An injection into {@code method} at {@code
         * replaced} whose handler takes no target method parameters (or where {@code replacement} has the same
         * descriptor) moves to {@code replacement}.
         */
        IN_METHOD,
        /**
         * {@code replaced} is a static {@code List} field, and {@code replacement} a static method of the same class
         * without parameters that returns that field's elements, in order, followed by the host's own (as a {@code
         * List} or a {@code Stream}): MinecraftForge 26.3's {@code RegistryDataLoader.getWorldAndDimensionRegistries()}
         * in place of {@code WORLD_REGISTRIES}. A {@code @Redirect} of the field read, whose handler returns the list a
         * mod reads in its place, moves to {@code replacement} through a bridge that returns the handler's list
         * followed by the host's own elements, so that both loaders' additions are there.
         */
        FIELD_THEN_HOST_ENTRIES,
        /**
         * {@code replaced} names one injection handler, as {@code <mixin's internal name>#<handler name>}, that targets
         * {@code method} of {@code targetClass}; the host's patch replaced the code it changes there with its own code
         * {@code replacement}, which does that job itself (MinecraftForge's hanging sign texture through {@code
         * Identifier.parse(...).withPrefix(...)}, which takes a mod's wood type namespace as Fabric API's handler does).
         * The injection is taken out and the mod runs. Each rule is written after reading the handler and the patched
         * code, and its comment names what, if anything, differs from the injection running.
         */
        HOST_COVERS,
        /**
         * {@code replacement} is {@code <call>#<owner>;<field>}: {@code <call>} is an overload of the instance call
         * {@code replaced} on the same owner, with the same result and one argument appended after the vanilla ones,
         * and {@code <field>} a static field of {@code <owner>} holding the value of that argument that asks for
         * nothing more than the vanilla call (MinecraftForge's {@code ModelBlockRenderer.tesselateBlock(..., long,
         * ModelData)} with {@code ModelData.EMPTY}). A {@code @Redirect} of {@code replaced} runs, through a {@code
         * @WrapOperation} bridge at {@code <call>}, when the host passes that value; with any other value the host's
         * call runs as it is, so what the host's argument carries is not lost.
         */
        HOST_NEUTRAL_ARGUMENT,
        /**
         * {@code replaced} is a call that Fabric Loader's or Quilt Loader's own patch of the game adds where it runs
         * mods' entrypoints ({@code Lnet/fabricmc/loader/impl/game/minecraft/Hooks;startClient(Ljava/io/File;
         * Ljava/lang/Object;)V}), which the game Plexus Mod Loader runs never has; {@code replacement} is Plexus Mod
         * Loader's own call at that place, which runs the same entrypoints (the version adapter's mod initialization
         * call). Mods that inject next to the loader's call (owo-lib freezes its registries right after it) inject
         * next to {@code replacement} instead. Given without a host, where no host loader starts the game.
         */
        LOADER_HOOK,
        /**
         * {@code replaced} names one {@code @Inject} handler ({@code <mixin's internal name>#<handler name>}, or with
         * its descriptor after the name) into {@code method} of {@code targetClass}, at right after the call {@code
         * replacement} ({@code shift = AFTER}), that captures locals by position. The host's patch ends the scope of a
         * captured local at that call, so the capture fails right after it (MinecraftForge 1.20.1's {@code
         * LevelChunk.setBlockEntity}, which Fabric API's lifecycle events capture the replaced block entity in). The
         * injection moves to right before the call, where the locals are those it captures; it is left as it is
         * unless the patched method has that call once and its locals at the call, and only there, are the captured
         * ones. Each rule is written after reading the handler: it must not need the call to have run.
         */
        BEFORE_CALL,
        /**
         * {@code method} is a synthetic lambda of vanilla's {@code targetClass} ({@code lambda$static$4}) whose
         * descriptor is {@code replaced}; the host's patch removed a lambda before it, so javac numbered the same lambda
         * {@code replacement} (NeoForge 26.3.0.119's {@code Ingredient}, whose {@code CODEC} turns an ingredient back
         * into its items through {@code lambda$static$3}). An injection into {@code method} moves to {@code replacement}
         * when the patched class has no {@code method} with that descriptor, and has {@code replacement} with it and with
         * the instructions of vanilla's {@code method}.
         */
        RENUMBERED_LAMBDA
    }

    /** A replacement at the same place ({@link Placement#SAME_PLACE}). */
    public InjectionPointReplacement(String targetClass, String method, String replaced, String replacement) {
        this(targetClass, method, replaced, replacement, Placement.SAME_PLACE);
    }

    public InjectionPointReplacement {
        Objects.requireNonNull(targetClass, "targetClass");
        Objects.requireNonNull(method, "method");
        Objects.requireNonNull(replaced, "replaced");
        Objects.requireNonNull(replacement, "replacement");
        Objects.requireNonNull(placement, "placement");
    }
}
