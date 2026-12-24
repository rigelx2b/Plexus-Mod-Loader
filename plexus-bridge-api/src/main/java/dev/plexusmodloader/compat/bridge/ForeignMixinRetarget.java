package dev.plexusmodloader.compat.bridge;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.util.Objects;

/**
 * Where a host loader's patch moved a call that another loader's mixin injects at, for that loader's mixin classes as
 * the host's own Mixin reads them (Forge on NeoForge, ADR-0051 67, 73 and 82). {@link #kind()} says how; {@link
 * ForeignMixinRetargets} checks the patched class for that shape before it moves anything.
 *
 * <p>Unlike {@link InjectionPointReplacement}, which the bridge whose Mixin applies other loaders' mixins reads, these
 * rules rewrite the mixin class's own annotation, for a host whose loader's Mixin applies the mixin itself.
 *
 * @param targetClass the patched class, internal name ({@code
 *     net/minecraft/client/gui/screens/inventory/AbstractContainerScreen})
 * @param method the method's name, without a descriptor; for {@link Kind#MISSING_FIELD} and {@link
 *     Kind#RENAMED_FIELD}, the field's name
 * @param replaced the call the patch moved out of {@code method}, in Mixin's target notation ({@code
 *     Lowner;name(arguments)return}); for {@link Kind#DROPPED_FLAG}, the name and descriptor of the method the host does
 *     not have
 * @param replacement for {@link Kind#AFTER_CALL}, the call of a method of {@code targetClass} that took its place, in
 *     the same notation; for {@link Kind#MOVED_BODY}, the name and descriptor ({@code name(arguments)return}) of the
 *     method of {@code targetClass} that now holds {@code method}'s body; for {@link Kind#SAME_VALUE}, the call that
 *     gives the value instead; for {@link Kind#DROPPED_FLAG}, the name and descriptor of the host's method; for {@link
 *     Kind#MISSING_FIELD}, the static method that gives the field's value from the object, {@code
 *     Lowner;name(Ljava/lang/Object;)type}; for {@link Kind#CONVERTED_LIST}, the static method that adds what the
 *     mixin's handler made to the host's list, {@code Lowner;name(Ljava/util/List;Ljava/util/List;)Ljava/util/List;}; for
 *     {@link Kind#LONGER_CALL} and {@link Kind#SWAPPED_CALL}, the host's call, in the same notation as {@code
 *     replaced}; for {@link Kind#LONGER_BODY} and {@link Kind#ADDED_ARGUMENT}, the name and descriptor of the host's
 *     longer method ({@code replaced} is then the shorter one's); for {@link
 *     Kind#DROPPED_ARGUMENT}, the name and descriptor of the host's method, {@code #}, and the static method that gives
 *     the dropped argument from the host method's arguments, {@code Lowner;name(arguments)type}; for {@link
 *     Kind#RENAMED_FIELD}, the host's name of the field ({@code replaced} is then the field's descriptor); for {@link
 *     Kind#LOCAL_TO_ARGUMENT}, the host's name and descriptor, {@code #} and the map; for {@link Kind#CALL_SITE}, the
 *     host's method with its owner, {@code #}, the host's call, {@code #} and the map; for {@link Kind#STAND_IN}, the
 *     stand-in's call that takes {@code replaced}'s place, in the same notation, whose owner is the stand-in class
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
        MOVED_BODY,
        /**
         * In {@code method}, the host's patch gets the value that {@code replaced} gave from {@code replacement}, a call
         * that returns the same type (NeoForge's {@code ExperienceOrb.followNearbyPlayer}, which asks its {@code
         * XpOrbTargetingEvent} for the player instead of {@code Level.getNearestPlayer}). An {@code @Inject} or {@code
         * @ModifyVariable} at {@code INVOKE_ASSIGN} {@code replaced} moves to {@code INVOKE_ASSIGN} {@code replacement}:
         * neither handler sees the call's receiver or arguments (ADR-0051 82).
         */
        SAME_VALUE,
        /**
         * The other loader's patch gave {@code method} a form with one more {@code boolean} at the end, and moved the
         * body into it ({@code replaced}); the host has only the form without it ({@code replacement}), which always does
         * what {@code true} asks for (MinecraftForge's {@code Block.dropResources} with its "drop experience" flag). An
         * {@code @Inject} or {@code @ModifyArg} into {@code replaced} moves into {@code replacement}; an {@code @Inject}
         * handler that takes the method's arguments is called with {@code true} for the flag (ADR-0051 82).
         */
        DROPPED_FLAG,
        /**
         * The other loader's patch gave {@code method} one more argument at the end, of a reference type, and moved the
         * body into that form ({@code replaced}); the host has only the form without it, which works the value out
         * itself (MinecraftForge's {@code ModelBlockRenderer.tesselateBlock} with the block's {@code ModelData}, which
         * NeoForge's model asks the level for). An injector into {@code replaced} whose handler does not take the
         * argument moves into the host's form. An {@code @Inject} handler that takes the method's arguments stays as a
         * plain method, and a new handler with the host's arguments calls it with the value the rule's static method
         * gives. A {@code @Shadow} of {@code replaced} shadows the host's form, and the mixin's own calls of it drop the
         * argument (ADR-0051 114).
         */
        DROPPED_ARGUMENT,
        /**
         * The other loader's patch gave {@code targetClass} a field ({@code method}, of descriptor {@code replaced}) that
         * the host's class does not have (MinecraftForge's {@code GuiRenderer.pictureInPictureRenderers}). A mixin's
         * private {@code @Shadow} field of that name and descriptor, which the mixin only reads, goes away, and each read
         * calls {@code replacement} with the object instead (ADR-0051 97).
         */
        MISSING_FIELD,
        /**
         * The host's {@code method} takes, where the other loader's takes a {@code List} (the same erased descriptor), a
         * list of other elements, which it reads with the call {@code replaced} (NeoForge's {@code GuiRenderer}
         * constructor: {@code PictureInPictureRendererRegistration}s for {@code PictureInPictureRendererPool.createPools},
         * where MinecraftForge's takes the renderers). A {@code @ModifyVariable} at {@code HEAD} that takes and returns
         * only that list stays as a plain method; a new handler gives it an empty {@code ArrayList} and returns what
         * {@code replacement} makes of the host's list and the handler's answer (ADR-0051 97).
         */
        CONVERTED_LIST,
        /**
         * In {@code method}, the host's patch calls {@code replacement} where the other loader's calls {@code
         * replaced}: a method or constructor of the same class that returns the same type and takes {@code replaced}'s arguments
         * followed by more, and that does the same work with them (NeoForge's {@code RecipeManager.prepare}, which calls
         * {@code SimpleJsonResourceReloadListener.scanDirectoryWithModifier} with a {@code Consumer} of the read JSON
         * where MinecraftForge's calls {@code scanDirectory}; both fill the same map). An {@code @Inject} at {@code
         * INVOKE} {@code replaced} with {@code shift = AFTER} moves to {@code INVOKE} {@code replacement}, still {@code
         * shift = AFTER}: its handler sees neither call's arguments. A {@code @ModifyArg} of one of {@code replaced}'s arguments, named by
         * its {@code index}, moves too: the argument has the same place in the longer call (Fusion's {@code PackMixin} and
         * the {@code Pack$Metadata} constructor, ADR-0051 171). Another injector, or an {@code @Inject} at or before the
         * call, does not move (ADR-0051 98).
         */
        LONGER_CALL,
        /**
         * The host's patch moved the body of {@code method} ({@code replaced}, its name and descriptor) into {@code
         * replacement}, a method of {@code targetClass} with the same return type and {@code static}-ness that takes
         * {@code replaced}'s arguments followed by more; {@code replaced} only calls {@code replacement}, and the host's
         * game calls {@code replacement} itself (NeoForge's {@code ModelManager.discoverModelDependencies}, which takes
         * its standalone models as a fourth argument). An {@code @Inject} at a call that {@code replacement} makes, or at
         * {@code HEAD} without captured locals (ADR-0051 136), moves into it; a handler that takes the method's arguments
         * gets a new handler that drops the extra ones ({@link ForeignMixinLongerBodies}, ADR-0051 99).
         */
        LONGER_BODY,
        /**
         * In {@code method}, the host's patch calls {@code replacement} at the point where the other loader's calls
         * {@code replaced}, with the same arguments; the two may return different types (NeoForge's block model loading
         * in {@code ModelManager}, which reads each file with {@code UnbakedModelParser.parse} where MinecraftForge's
         * calls {@code CuboidModel.fromStream}). An {@code @Inject} at {@code INVOKE} {@code replaced} before the call
         * ({@code shift = BEFORE}, or no shift) moves to {@code INVOKE} {@code replacement}. Its handler sees the locals
         * there, never the call's result (ADR-0051 115).
         */
        SWAPPED_CALL,
        /**
         * The host's patch gave {@code method} more arguments at the end, and the host has only that form: {@code
         * replaced} is the other loader's name and descriptor, {@code replacement} the host's, with the same return type
         * (NeoForge's lambda in {@code SpriteResourceLoader.create}, which also takes a {@code
         * SpriteContentsConstructor}). That the body is otherwise the other loader's is the rule's claim, checked with
         * {@code javap} when it was written. An {@code @Inject} moves as for {@link #LONGER_BODY} ({@link
         * ForeignMixinLongerBodies}, ADR-0051 116).
         */
        ADDED_ARGUMENT,
        /**
         * The other loader's patch gave {@code targetClass} a field ({@code method}, of descriptor {@code replaced})
         * that the host's class has under another name, {@code replacement}, with the same descriptor and the same
         * contents (MinecraftForge's {@code ParticleResources.providersByName}, NeoForge's {@code providers}). That the
         * contents are the same is the rule's claim, checked with {@code javap} when it was written. An {@code
         * @Accessor} whose {@code value} is {@code method} names {@code replacement} instead (ADR-0051 118).
         */
        RENAMED_FIELD,
        /**
         * The host's form of {@code method} takes as arguments values that the other loader's form keeps in locals, or
         * the other way round, and the host has only that form: {@code replaced} is the other loader's name and
         * descriptor, {@code replacement} the host's, {@code #}, and a map ({@code 0,2,1,4}) that gives, for each of the
         * other loader's arguments and then each of its locals after them, the index of the same value in the host's
         * form, counting the host's arguments and then its locals after them (NeoForge's {@code
         * ServerPlayerGameMode.removeBlock}, which takes the block state that MinecraftForge's reads into a local).
         * That the values are the same is the rule's claim, checked with {@code javap} when it was written. An {@code
         * @Inject} moves as for {@link #ADDED_ARGUMENT}, and its new handler gives the old one its values by the map
         * ({@link ForeignMixinLongerBodies}, ADR-0051 130).
         */
        LOCAL_TO_ARGUMENT,
        /**
         * {@code targetClass} is a class of the other loader's own library, not of the game, and the other loader's game
         * calls its method {@code replaced} (name and descriptor; {@code method} is the name) from one place only; the
         * host's game makes another call at that place with the same values among its arguments. {@code replacement} is
         * the host's method that has that place ({@code Lowner;name(arguments)return}), {@code #}, the host's call there
         * in the same notation, {@code #}, and a map that gives, for each of {@code replaced}'s arguments, the index of
         * the call's argument with the same value (MinecraftForge's {@code ForgeLayerInstance.drawScreen}, which its
         * {@code Gui.extractRenderState} calls where NeoForge's calls {@code ClientHooks.extractScreen}). That the place
         * and the values are the same is the rule's claim, checked with {@code javap} when it was written. A mixin of
         * {@code targetClass} with only {@code @Inject}s at {@code HEAD} of {@code replaced} moves whole to the host's
         * class, around the call ({@link ForeignMixinCallSites}, ADR-0051 133).
         */
        CALL_SITE,
        /**
         * The host never runs {@code method} of {@code targetClass}, a class of the other loader's own that the host's
         * Mixin does not transform (MinecraftForge's {@code GameData.postRegisterEvents}). The host has a stand-in, the
         * class that owns {@code replacement}: it has a {@code static} method of {@code method}'s name and descriptor,
         * which the host calls where the other loader reaches the point an injector targets, and which calls {@code
         * replacement} where {@code method} calls {@code replaced}. A mixin that targets only {@code targetClass} and
         * only injects into {@code method} moves whole to the stand-in: its {@code @Mixin} names the stand-in, and each
         * {@code @At} at {@code replaced} names {@code replacement} ({@link ForeignMixinStandIns}, ADR-0051 106).
         */
        STAND_IN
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
