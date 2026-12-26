package dev.plexusmodloader.runtime.compat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.compat.bridge.BridgedInterfaceInjection;
import dev.plexusmodloader.compat.bridge.ForeignMixinRetarget;
import dev.plexusmodloader.compat.bridge.ForeignMixinRetargets;
import dev.plexusmodloader.compat.bridge.MixinMemberNotation;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationElement;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeElement;
import java.lang.classfile.FieldModel;
import java.lang.classfile.Instruction;
import java.lang.classfile.MethodModel;
import java.lang.classfile.attribute.CodeAttribute;
import java.lang.classfile.instruction.BranchInstruction;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.LabelTarget;
import java.lang.classfile.instruction.LocalVariable;
import java.lang.classfile.instruction.NewObjectInstruction;
import java.lang.classfile.instruction.ReturnInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
import java.util.zip.ZipEntry;

/**
 * Forge on NeoForge (ADR-0051): whether the mixins of a MinecraftForge mod name only what NeoForge's patched game has.
 * NeoForge's FML applies a Forge mod's Mixin configurations (from its manifest's {@code MixinConfigs}, as {@code
 * [[mixins]]} entries) as it applies NeoForge mods'; a mod written for MinecraftForge's patched game may target a
 * class, method or call only Forge's patches have, which would stop the game or run the mod with that part missing.
 *
 * <p>For each configuration and each mixin of this side, the check reads the mixin class's annotations and finds, in the
 * game's classes: each target class, among the classes FML's Mixin transforms (not the loader libraries); each method an
 * injector ({@code @Inject}, {@code @Redirect}, {@code @ModifyArg}, {@code @ModifyArgs}) or {@code @Overwrite} names,
 * declared by the target; each call, field access or object creation its {@code @At} (and {@code @Slice}) names, in that method's code;
 * each member an {@code @Accessor} or {@code @Invoker} names, declared by the target; and each {@code @Shadow} member, in
 * the target or its supertypes; and for a {@code @ModifyConstant} (ADR-0051 26), each constant its {@code @Constant}s
 * name by value, in each method's code, with a handler that takes and returns the constant's type. What it does not
 * read leaves the mod out instead of being trusted: a reference map the jar has, MixinExtras
 * other than an {@code @Inject} handler's {@code @Local} parameters and the injectors below, a {@code
 * @ModifyVariable} other than those below, a
 * {@code @ModifyConstant} without constants or with {@code ordinal}, {@code slice}, {@code expandZeroConditions}, {@code
 * classValue} or {@code nullValue}, selector patterns, captured locals other than an {@code @Inject}'s at {@code HEAD},
 * {@code TAIL}, {@code RETURN}, a call or a field access (ADR-0051 36 and 56, read from the target method's local variable
 * table), and other injection points.
 *
 * <p>ADR-0051 68: a configuration with a {@code plugin} is not checked at all, and neither the plugin nor its mixins
 * are a reason to leave the mod out. NeoForge's Mixin runs the plugin at launch, and the plugin may turn off exactly the
 * mixins that would not fit (EuphoriaPatcher picks target names per Minecraft version). The mod's other configurations
 * are still checked; the skipped one is reported apart from the problems.
 *
 * <p>ADR-0051 56: a {@code @ModifyVariable} (with {@code ordinal}, {@code index}, {@code name} and {@code argsOnly}
 * only, a handler that takes and returns the variable's type, at a point the captured locals check reads) and the {@code
 * @Local} parameters of an {@code @Inject} handler (with the same elements) are checked as Mixin's {@code
 * LocalVariableDiscriminator} (sponge-mixin {@code 0.17.4+mixin.0.8.7}, javap) finds their local at each injection point:
 * among the locals from {@code this} on (or the arguments only), the one of the given ordinal among those of its type,
 * the one in the given slot, the first with one of the given names, or, with none of these, the only one of its type. The
 * locals at a point are those the target method's local variable table has in scope there, as for captured locals.
 *
 * <p>ADR-0051 59: MixinExtras' {@code @WrapOperation} of a method call and {@code @ModifyExpressionValue} of a call's
 * value or a field's read (MixinExtras {@code 0.5.5}, which NeoForge bundles, javap), as TerraBlender's mixins of {@code
 * MultiNoiseBiomeSource} and {@code ChunkGenerator} on 26.3 have: {@code method} may be one name pattern {@code
 * /regex/}, found in the method names with {@code find} as Mixin's {@code MemberMatcher} does; the single {@code @At}
 * names the call or field in full; the handler takes the call's receiver, arguments and an {@code Operation}, or the
 * value, then {@code @Local} parameters, checked as above at the instruction.
 *
 * <p>Thread: stateless.
 */
public final class ForgeOnNeoForgeMixins {

    private static final String MIXIN_PACKAGE = "Lorg/spongepowered/asm/mixin/";
    private static final String MIXIN = MIXIN_PACKAGE + "Mixin;";
    private static final String PSEUDO = MIXIN_PACKAGE + "Pseudo;";

    /** Packages of the game, Forge and NeoForge, whose classes a mixin target missing from the game is a reason in. */
    private static final List<String> GAME_NAMESPACES =
            List.of("net/minecraft/", "com/mojang/", "net/minecraftforge/", "net/neoforged/");

    /** Whether {@code internalName} is in one of {@link #GAME_NAMESPACES}. */
    private static boolean gameNamespace(String internalName) {
        return GAME_NAMESPACES.stream().anyMatch(internalName::startsWith);
    }

    private static final String SHADOW = MIXIN_PACKAGE + "Shadow;";
    private static final String OVERWRITE = MIXIN_PACKAGE + "Overwrite;";
    private static final String ACCESSOR = MIXIN_PACKAGE + "gen/Accessor;";
    private static final String INVOKER = MIXIN_PACKAGE + "gen/Invoker;";
    private static final String INJECTION = MIXIN_PACKAGE + "injection/";
    private static final String MIXIN_EXTRAS = "Lcom/llamalad7/mixinextras/";
    private static final String MODIFY_CONSTANT = INJECTION + "ModifyConstant;";
    private static final String MODIFY_VARIABLE = INJECTION + "ModifyVariable;";
    /** MixinExtras' {@code @Local}, on a handler parameter (ADR-0051 56). */
    private static final String LOCAL = MIXIN_EXTRAS + "sugar/Local;";
    /** MixinExtras' {@code @WrapOperation} (ADR-0051 59). */
    private static final String WRAP_OPERATION = MIXIN_EXTRAS + "injector/wrapoperation/WrapOperation;";
    /** MixinExtras' {@code @ModifyExpressionValue} (ADR-0051 59). */
    private static final String MODIFY_EXPRESSION_VALUE = MIXIN_EXTRAS + "injector/ModifyExpressionValue;";
    /** MixinExtras' {@code @WrapWithCondition}, in its first and second package (ADR-0051 91). */
    private static final Set<String> WRAP_WITH_CONDITION =
            Set.of(MIXIN_EXTRAS + "injector/WrapWithCondition;", MIXIN_EXTRAS + "injector/v2/WrapWithCondition;");
    /** MixinExtras' {@code @ModifyReturnValue} (ADR-0051 110). */
    private static final String MODIFY_RETURN_VALUE = MIXIN_EXTRAS + "injector/ModifyReturnValue;";
    /** MixinExtras' {@code @Share}, on a handler parameter: a local the handlers share, not one of the method's. */
    private static final String SHARE = MIXIN_EXTRAS + "sugar/Share;";
    /** MixinExtras' mutable local references and the type of the local each refers to (ADR-0051 110). */
    private static final Map<String, String> LOCAL_REFERENCES = Map.of(
            "Lcom/llamalad7/mixinextras/sugar/ref/LocalBooleanRef;", "Z",
            "Lcom/llamalad7/mixinextras/sugar/ref/LocalByteRef;", "B",
            "Lcom/llamalad7/mixinextras/sugar/ref/LocalCharRef;", "C",
            "Lcom/llamalad7/mixinextras/sugar/ref/LocalDoubleRef;", "D",
            "Lcom/llamalad7/mixinextras/sugar/ref/LocalFloatRef;", "F",
            "Lcom/llamalad7/mixinextras/sugar/ref/LocalIntRef;", "I",
            "Lcom/llamalad7/mixinextras/sugar/ref/LocalLongRef;", "J",
            "Lcom/llamalad7/mixinextras/sugar/ref/LocalShortRef;", "S");
    /** MixinExtras' {@code LocalRef}, whose local's type is its type argument. */
    private static final String LOCAL_REF = "Lcom/llamalad7/mixinextras/sugar/ref/LocalRef;";
    /** MixinExtras' {@code @WrapMethod} (ADR-0051 91). */
    private static final String WRAP_METHOD = MIXIN_EXTRAS + "injector/wrapmethod/WrapMethod;";
    /** The MixinExtras injectors {@code checkExpressionInjector} reads (ADR-0051 59, 91). */
    private static final Set<String> EXPRESSION_INJECTORS = Set.of(
            WRAP_OPERATION,
            MODIFY_EXPRESSION_VALUE,
            MIXIN_EXTRAS + "injector/WrapWithCondition;",
            MIXIN_EXTRAS + "injector/v2/WrapWithCondition;");
    /** The {@code Operation} a {@code @WrapOperation} handler takes after the call's receiver and arguments. */
    private static final String OPERATION = MIXIN_EXTRAS + "injector/wrapoperation/Operation;";
    /** The elements of a {@code @Local} or {@code @ModifyVariable} that select its local (ADR-0051 56). */
    private static final Set<String> DISCRIMINATOR = Set.of("ordinal", "index", "name", "argsOnly");

    /** The injectors whose {@code method} and {@code at} the check reads. */
    private static final Set<String> INJECTORS =
            Set.of(INJECTION + "Inject;", INJECTION + "Redirect;", INJECTION + "ModifyArg;", INJECTION + "ModifyArgs;");

    /** Mixin annotations that change nothing the check reads. */
    private static final Set<String> NEUTRAL = Set.of(
            MIXIN_PACKAGE + "Unique;",
            MIXIN_PACKAGE + "Final;",
            MIXIN_PACKAGE + "Mutable;",
            MIXIN_PACKAGE + "Dynamic;",
            MIXIN_PACKAGE + "Debug;",
            MIXIN_PACKAGE + "Implements;",
            INJECTION + "Coerce;");

    /** Injection points without a member to find. */
    private static final Set<String> PLAIN_POINTS =
            Set.of("HEAD", "RETURN", "TAIL", "LOAD", "STORE", "JUMP", "CONSTANT");

    private static final Set<String> CALL_POINTS = Set.of("INVOKE", "INVOKE_ASSIGN", "INVOKE_STRING");

    /** The captures checked (ADR-0051 36): those that inject; {@code PRINT} only prints the locals. */
    private static final Set<String> CHECKED_CAPTURES =
            Set.of("CAPTURE_FAILHARD", "CAPTURE_FAILEXCEPTION", "CAPTURE_FAILSOFT");

    /** The injection points whose instructions the captured locals check finds without a target member. */
    private static final Set<String> LOCAL_POINTS = Set.of("HEAD", "TAIL", "RETURN");

    /**
     * Whether the captured locals check reads {@code at}: a point of {@link #LOCAL_POINTS} with nothing else, or an
     * {@code INVOKE} or (ADR-0051 56) a {@code FIELD} with a target and at most an {@code ordinal} and a {@code shift} of
     * {@code BEFORE} or {@code AFTER}, or (ADR-0051 162) a {@code JUMP} with at most an {@code opcode} and an {@code
     * ordinal}.
     */
    private static boolean localsReadable(Annotation at) {
        String value = element(at, "value").map(ForgeOnNeoForgeMixins::string).orElse("");
        if (LOCAL_POINTS.contains(value)) {
            return at.elements().size() == 1;
        }
        if (value.equals("JUMP")) {
            return at.elements().stream()
                    .allMatch(e -> Set.of("value", "opcode", "ordinal")
                            .contains(e.name().stringValue()));
        }
        // ADR-0051 110: INVOKE_ASSIGN as well.
        if (!(value.equals("INVOKE") || value.equals("INVOKE_ASSIGN") || value.equals("FIELD"))
                || element(at, "target").isEmpty()) {
            return false;
        }
        Set<String> allowed = Set.of("value", "target", "ordinal", "shift");
        boolean shiftRead = element(at, "shift")
                .map(shift -> shift instanceof AnnotationValue.OfEnum kind
                        && Set.of("BEFORE", "AFTER")
                                .contains(kind.constantName().stringValue()))
                .orElse(true);
        return shiftRead
                && at.elements().stream()
                        .allMatch(e -> allowed.contains(e.name().stringValue()));
    }

    /**
     * ADR-0051 M4: whether {@code at} is a {@code TAIL} or {@code RETURN} with {@code shift = BY} and a {@code by} and
     * nothing else, which {@link Points} reads when only instructions lie between the return and the point.
     */
    private static boolean shiftedReturn(Annotation at) {
        String value = element(at, "value").map(ForgeOnNeoForgeMixins::string).orElse("");
        return (value.equals("TAIL") || value.equals("RETURN"))
                && shiftBy(at) != 0
                && shiftBy(at) <= MAX_SHIFT_BY
                && at.elements().stream()
                        .allMatch(e ->
                                Set.of("value", "shift", "by").contains(e.name().stringValue()));
    }

    /** Mixin's {@code InjectionPoint.MAX_ALLOWED_SHIFT_BY}: it refuses to move a point further forward. */
    private static final int MAX_SHIFT_BY = 5;

    /** The {@code by} of an {@code @At} with {@code shift = BY}; 0 without one. */
    private static int shiftBy(Annotation at) {
        boolean by = element(at, "shift")
                .filter(value -> value instanceof AnnotationValue.OfEnum shift
                        && shift.constantName().equalsString("BY"))
                .isPresent();
        return !by
                ? 0
                : element(at, "by")
                        .filter(value -> value instanceof AnnotationValue.OfInt)
                        .map(value -> ((AnnotationValue.OfInt) value).intValue())
                        .orElse(0);
    }

    private static final String CALLBACK_INFO = "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo";

    /**
     * The handler's parameters after its {@code CallbackInfo} (or {@code CallbackInfoReturnable}), but for those in
     * {@code sugar} (MixinExtras', which Mixin does not see); null without one.
     */
    private static List<String> capturedLocals(MethodTypeDesc handler, Set<Integer> sugar) {
        List<ClassDesc> parameters = handler.parameterList();
        for (int i = 0; i < parameters.size(); i++) {
            if (parameters.get(i).descriptorString().startsWith(CALLBACK_INFO)) {
                List<String> captured = new ArrayList<>();
                for (int j = i + 1; j < parameters.size(); j++) {
                    if (!sugar.contains(j)) {
                        captured.add(parameters.get(j).descriptorString());
                    }
                }
                return captured;
            }
        }
        return null;
    }

    private ForgeOnNeoForgeMixins() {}

    /**
     * What keeps {@code jar}'s mixins from applying as written on {@code side}, one line per problem ({@code <config>
     * <mixin>: <what>}); empty when they fit or the jar has no Mixin configurations.
     *
     * @param gameClasses the class file of an internal name in the host's patched game or the other mods that run with
     *     it, when they have the class; the jar's own classes are looked up after them
     * @throws IOException when the jar cannot be read
     */
    public static List<String> unfit(Path jar, GameSide side, Function<String, Optional<byte[]>> gameClasses)
            throws IOException {
        return unfit(jar, side, gameClasses, name -> Optional.empty());
    }

    /**
     * As {@link #unfit(Path, GameSide, Function)}, with classes that may be supertypes of a target but not targets
     * themselves: those of the loader libraries, which FML's Mixin in the game layer never transforms.
     *
     * @param transformedClasses the class file of an internal name in the classes FML's Mixin transforms (the host's
     *     patched game, the other mods), when they have the class; the jar's own classes are looked up after them
     * @param libraryClasses the class file of an internal name in the loader libraries, for supertypes only
     * @throws IOException when the jar cannot be read
     */
    public static List<String> unfit(
            Path jar,
            GameSide side,
            Function<String, Optional<byte[]>> transformedClasses,
            Function<String, Optional<byte[]>> libraryClasses)
            throws IOException {
        return unfit(jar, side, transformedClasses, libraryClasses, List.of());
    }

    /**
     * As {@link #unfit(Path, GameSide, Function, Function)}, with the host's rules for calls its patch moved (ADR-0051
     * 67): each mixin class is read as {@link ForeignMixinRetargets#apply} rewrites it, as the host's Mixin reads it.
     *
     * @param retargets the host's rules ({@code GameHost.foreignMixinRetargets()})
     * @throws IOException when the jar cannot be read
     */
    public static List<String> unfit(
            Path jar,
            GameSide side,
            Function<String, Optional<byte[]>> transformedClasses,
            Function<String, Optional<byte[]>> libraryClasses,
            List<ForeignMixinRetarget> retargets)
            throws IOException {
        return unfit(jar, side, transformedClasses, libraryClasses, retargets, note -> {});
    }

    /**
     * As {@link #unfit(Path, GameSide, Function, Function, List)}, with each configuration left unchecked because it has
     * a plugin (ADR-0051 68) passed to {@code skipped}, one line each ({@code <config>: <what>}); those are not problems.
     *
     * @param skipped what the check skipped without it being a reason to leave the mod out
     * @throws IOException when the jar cannot be read
     */
    public static List<String> unfit(
            Path jar,
            GameSide side,
            Function<String, Optional<byte[]>> transformedClasses,
            Function<String, Optional<byte[]>> libraryClasses,
            List<ForeignMixinRetarget> retargets,
            Consumer<String> skipped)
            throws IOException {
        List<String> problems = new ArrayList<>();
        try (JarFile file = new JarFile(jar.toFile())) {
            // A mixin may target the mod's own classes too.
            Function<String, Optional<byte[]>> targets = name -> {
                Optional<byte[]> game = transformedClasses.apply(name);
                if (game.isPresent()) {
                    return game;
                }
                try {
                    return read(file, name + ".class");
                } catch (IOException e) {
                    throw new UncheckedIOException("Failed to read " + name + " from " + jar.getFileName(), e);
                }
            };
            Function<String, Optional<byte[]>> types = name -> {
                Optional<byte[]> target = targets.apply(name);
                return target.isPresent() ? target : libraryClasses.apply(name);
            };
            for (String config : configNames(file.getManifest())) {
                checkConfig(file, config, side, targets, types, retargets, problems, skipped);
            }
        }
        return List.copyOf(problems);
    }

    /**
     * The interfaces the mod's mixins add to their targets on {@code side} (ADR-0051 91), as Mixin adds them: every
     * interface a mixin class implements, and an interface mixin (an accessor or invoker) itself. A Forge mod calls their
     * methods on the game class itself (GeckoLib's {@code EntityRenderState.addGeckolibData}), so the link check counts
     * them as the target's supertypes ({@code ModLinkVerifier.injectInterfaces}). Read from every configuration the
     * manifest lists, with a plugin or not, so this is a superset; a configuration or class that cannot be read adds
     * nothing ({@link #unfit} reports it).
     *
     * @throws IOException when the jar cannot be read
     */
    public static List<BridgedInterfaceInjection> supertypes(Path jar, GameSide side) throws IOException {
        List<BridgedInterfaceInjection> supertypes = new ArrayList<>();
        try (JarFile file = new JarFile(jar.toFile())) {
            for (String config : configNames(file.getManifest())) {
                Optional<byte[]> bytes = read(file, config);
                JsonObject json;
                try {
                    json = bytes.isEmpty()
                            ? null
                            : JsonParser.parseString(new String(bytes.get(), StandardCharsets.UTF_8))
                                    .getAsJsonObject();
                } catch (JsonParseException | IllegalStateException e) {
                    json = null;
                }
                if (json == null) {
                    continue;
                }
                String mixinPackage = json.has("package") ? text(json.get("package")) : "";
                List<String> mixins = new ArrayList<>(names(json.get("mixins")));
                mixins.addAll(names(json.get(side == GameSide.CLIENT ? "client" : "server")));
                for (String mixin : mixins) {
                    String className = (mixinPackage.isEmpty() ? mixin : mixinPackage + "." + mixin).replace('.', '/');
                    Optional<byte[]> mixinBytes = read(file, className + ".class");
                    if (mixinBytes.isEmpty()) {
                        continue;
                    }
                    ClassModel model;
                    try {
                        model = ClassFile.of().parse(mixinBytes.get());
                    } catch (IllegalArgumentException e) {
                        continue;
                    }
                    Optional<Annotation> annotation = find(annotations(model.attributes()), MIXIN);
                    if (annotation.isEmpty()) {
                        continue;
                    }
                    List<String> added = model.flags().has(java.lang.reflect.AccessFlag.INTERFACE)
                            ? List.of(className)
                            : model.interfaces().stream()
                                    .map(type -> type.asInternalName())
                                    .toList();
                    for (String target : targets(annotation.get())) {
                        for (String interfaceName : added) {
                            supertypes.add(
                                    new BridgedInterfaceInjection(config + ":" + mixin, target, interfaceName, false));
                        }
                    }
                }
            }
        }
        return List.copyOf(supertypes);
    }

    /**
     * The methods only MinecraftForge's patched game has that a real mod's mixin, in a configuration with a plugin, is
     * known to inject into (ADR-0051 81): by name and descriptor, as the annotation names them.
     */
    private static final List<String> FORGE_ONLY_TARGETS = List.of(
            // Open Parties and Claims: the shape with MinecraftForge's "drop experience" flag.
            "dropResources(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;"
                    + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/BlockEntity;"
                    + "Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/item/ItemStack;Z)V");

    /**
     * Methods of Forge's own loader classes that Forge on NeoForge never calls, as {@code class.name(descriptor)}
     * (ADR-0051 95). Forge's classes are loader libraries here, which NeoForge's Mixin does not transform, and the host
     * does their work its own way: Forge's {@code GameData.postRegisterEvents} is NeoForge's registration with Forge's
     * {@code RegisterEvent} passed on per mod ({@code ForgeRegistration}). A mixin into one of them applies nowhere and
     * its handler never runs, whatever its {@code require}: the mod would run without that part, which is a reason to
     * leave it out until a rule moves the mixin.
     */
    private static final Set<String> FORGE_METHODS_NOT_RUN =
            Set.of("net/minecraftforge/registries/GameData.postRegisterEvents()V");

    /**
     * Forge's loader classes that only a data generation run uses (ADR-0051 110): MinecraftForge's {@code
     * DatagenModLoader} runs only when FML starts a data run, which Forge on NeoForge never does in a game (decision
     * 100). A mixin into it applies nowhere, as into any loader library class, but the game loses nothing by it, so it is
     * no reason to leave the mod out. Mixin raises no error for such a target, which is present but not transformed
     * (ADR-0051 47).
     */
    private static final Set<String> FORGE_DATA_RUN_CLASSES =
            Set.of("net/minecraftforge/data/loading/DatagenModLoader");

    /**
     * Forge's own loader classes none of whose methods Forge on NeoForge runs as Forge does (ADR-0051 106; {@code
     * ForgeRegistry}, whose objects Forge on NeoForge never makes, ADR-0051 140): a mixin into any method of one is a
     * reason, as for {@link #FORGE_METHODS_NOT_RUN}, unless a rule moved it to a stand-in.
     */
    private static final Set<String> FORGE_CLASSES_NOT_RUN =
            Set.of("net/minecraftforge/registries/GameData", "net/minecraftforge/registries/ForgeRegistry");

    /**
     * The package of the adapters' stand-ins, internal name with its last slash (ADR-0051 106): loader library classes
     * that FML's processors, its Mixin among them, transform as they do the game's (the host's {@code PlexusFml}), and
     * so targets a moved mixin may have (ADR-0051 140).
     */
    private static final String STAND_IN_PACKAGE = "dev/plexusmodloader/compat/forge/adapter/standin/";

    /**
     * The mixins of {@code config} on {@code side}, after the rules that move them ({@code retargets}), with an injector,
     * {@code @ModifyVariable} included, into one of {@link #FORGE_METHODS_NOT_RUN} (ADR-0051 95), for a configuration
     * with a plugin: Mixin raises no error for them. So is a mixin that still targets a class of {@link
     * ForgeOnNeoForgeScope#CALL_SITE_MIXIN_TARGETS} after the rules (ADR-0051 142), which the scope check lets through
     * only because this check names it. Any other mixin of such a configuration into a loader library class is left
     * alone, since the plugin may turn it off (supermartijn642corelib's {@code dev} mixins outside a development game); a
     * configuration without a plugin already names every target in the loader libraries.
     */
    private static void checkForgeMethodsNotRun(
            JarFile file,
            String config,
            JsonObject json,
            GameSide side,
            Function<String, Optional<byte[]>> targetClasses,
            List<ForeignMixinRetarget> retargets,
            List<String> problems)
            throws IOException {
        String mixinPackage = json.has("package") ? text(json.get("package")) : "";
        List<String> mixins = new ArrayList<>(names(json.get("mixins")));
        mixins.addAll(names(json.get(side == GameSide.CLIENT ? "client" : "server")));
        for (String mixin : mixins) {
            String className = (mixinPackage.isEmpty() ? mixin : mixinPackage + "." + mixin).replace('.', '/');
            Optional<byte[]> bytes = read(file, className + ".class")
                    .map(mixinClass -> ForeignMixinRetargets.apply(mixinClass, retargets, targetClasses));
            if (bytes.isEmpty()) {
                continue;
            }
            ClassModel model;
            try {
                model = ClassFile.of().parse(bytes.get());
            } catch (IllegalArgumentException e) {
                continue;
            }
            Optional<Annotation> mixinAnnotation = find(annotations(model.attributes()), MIXIN);
            if (mixinAnnotation.isEmpty()) {
                continue;
            }
            List<String> targets = targets(mixinAnnotation.get());
            // ADR-0051 142: the scope check lets a mixin of a CALL_SITE target class through because this check names
            // one that no rule moved; a plugin does not change that, the target is still a loader library class.
            if (find(annotations(model.attributes()), PSEUDO).isEmpty()) {
                for (String target : targets) {
                    if (ForgeOnNeoForgeScope.CALL_SITE_MIXIN_TARGETS.contains(target)) {
                        problems.add(config + " " + mixin + ": target " + dotted(target)
                                + " is in the loader libraries, which FML's Mixin does not transform");
                    }
                }
            }
            for (MethodModel method : model.methods()) {
                for (Annotation annotation : annotations(method.attributes())) {
                    String type = annotation.className().stringValue();
                    if (!INJECTORS.contains(type) && !type.equals(MODIFY_VARIABLE)) {
                        continue;
                    }
                    for (String selector : strings(element(annotation, "method"))) {
                        for (String target : targets) {
                            if (FORGE_CLASSES_NOT_RUN.contains(target)
                                    || FORGE_METHODS_NOT_RUN.contains(target + "." + selector)) {
                                problems.add(config + " " + mixin + ": " + target.replace('/', '.') + "." + selector
                                        + " is Forge's own and does not run on NeoForge, so the mixin would never"
                                        + " apply");
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * For a configuration with a plugin, whose mixins are not checked one by one: the mixins with an injector into one of
     * {@link #FORGE_ONLY_TARGETS} that no rule moves (ADR-0051 82), whose failed injection would stop the game.
     */
    private static void checkForgeOnlyTargets(
            JarFile file,
            String config,
            JsonObject json,
            Function<String, Optional<byte[]>> targetClasses,
            List<ForeignMixinRetarget> retargets,
            List<String> problems)
            throws IOException {
        String mixinPackage = json.has("package") ? text(json.get("package")) : "";
        for (String mixin : names(json.get("mixins"))) {
            String className = (mixinPackage.isEmpty() ? mixin : mixinPackage + "." + mixin).replace('.', '/');
            Optional<byte[]> bytes = read(file, className + ".class")
                    .map(mixinClass -> ForeignMixinRetargets.apply(mixinClass, retargets, targetClasses));
            if (bytes.isEmpty()) {
                continue;
            }
            for (MethodModel method : ClassFile.of().parse(bytes.get()).methods()) {
                for (Annotation annotation : annotations(method.attributes())) {
                    if (!INJECTORS.contains(annotation.className().stringValue())) {
                        continue;
                    }
                    for (String target : strings(element(annotation, "method"))) {
                        if (FORGE_ONLY_TARGETS.contains(target)) {
                            problems.add(
                                    config + " " + mixin + ": " + target + " is only in MinecraftForge's patched game");
                        }
                    }
                }
            }
        }
    }

    private static void checkConfig(
            JarFile file,
            String config,
            GameSide side,
            Function<String, Optional<byte[]>> targetClasses,
            Function<String, Optional<byte[]>> typeClasses,
            List<ForeignMixinRetarget> retargets,
            List<String> problems,
            Consumer<String> skipped)
            throws IOException {
        Optional<byte[]> bytes = read(file, config);
        if (bytes.isEmpty()) {
            problems.add(config + " is not in the jar");
            return;
        }
        JsonObject json;
        try {
            json = JsonParser.parseString(new String(bytes.get(), StandardCharsets.UTF_8))
                    .getAsJsonObject();
        } catch (JsonParseException | IllegalStateException e) {
            problems.add(config + " is not a JSON object: " + e.getMessage());
            return;
        }
        // ADR-0051 68: NeoForge's Mixin runs a configuration's plugin at launch, and the plugin may turn off the very
        // mixins that would not fit (EuphoriaPatcher picks target names per version), so such a configuration is not
        // checked part by part.
        if (json.has("plugin")) {
            skipped.accept(config + ": plugin " + text(json.get("plugin"))
                    + " decides at launch which mixins apply; the configuration is not checked");
            // The rules read the classes a mixin may move to from the loader libraries too: the adapters' stand-ins
            // (ADR-0051 106).
            checkForgeOnlyTargets(file, config, json, typeClasses, retargets, problems);
            checkForgeMethodsNotRun(file, config, json, side, typeClasses, retargets, problems);
            return;
        }
        // A reference map the jar lacks is none: Mixin warns and uses the names as written.
        if (json.has("refmap") && file.getEntry(text(json.get("refmap"))) != null) {
            problems.add(config + ": refmap " + text(json.get("refmap")) + " is not checked");
        }
        String mixinPackage = json.has("package") ? text(json.get("package")) : "";
        List<String> mixins = new ArrayList<>(names(json.get("mixins")));
        mixins.addAll(names(json.get(side == GameSide.CLIENT ? "client" : "server")));
        int defaultRequire = 1;
        if (json.get("injectors") instanceof JsonObject injectors && injectors.has("defaultRequire")) {
            try {
                defaultRequire = injectors.get("defaultRequire").getAsInt();
            } catch (NumberFormatException | UnsupportedOperationException | IllegalStateException e) {
                problems.add(
                        config + ": injectors.defaultRequire " + injectors.get("defaultRequire") + " is not checked");
            }
        }
        for (String mixin : mixins) {
            String className = (mixinPackage.isEmpty() ? mixin : mixinPackage + "." + mixin).replace('.', '/');
            // ADR-0051 67: the class as the host's Mixin reads it, with the injections its patch moved retargeted.
            Optional<byte[]> classBytes = read(file, className + ".class")
                    .map(mixinClass -> ForeignMixinRetargets.apply(mixinClass, retargets, typeClasses));
            String where = config + " " + mixin;
            if (classBytes.isEmpty()) {
                problems.add(where + ": the mixin class is not in the jar");
                continue;
            }
            new MixinCheck(
                            where,
                            ClassFile.of().parse(classBytes.get()),
                            targetClasses,
                            typeClasses,
                            problems,
                            defaultRequire,
                            json.has("required") && json.get("required").getAsBoolean())
                    .run();
        }
    }

    /**
     * One mixin class against the game; {@code defaultRequire} is its configuration's {@code injectors} default and
     * {@code required} its {@code required}.
     */
    private record MixinCheck(
            String where,
            ClassModel mixin,
            Function<String, Optional<byte[]>> targetClasses,
            Function<String, Optional<byte[]>> typeClasses,
            List<String> problems,
            int defaultRequire,
            boolean required) {

        void run() {
            List<Annotation> annotations = annotations(mixin.attributes());
            Optional<Annotation> mixinAnnotation = find(annotations, MIXIN);
            if (mixinAnnotation.isEmpty()) {
                problems.add(where + ": no @Mixin annotation");
                return;
            }
            boolean pseudo = find(annotations, PSEUDO).isPresent();
            List<ClassModel> targets = new ArrayList<>();
            for (String target : targets(mixinAnnotation.get())) {
                Optional<ClassModel> model = targetClasses.apply(target).map(ClassFile.of()::parse);
                if (model.isPresent()) {
                    targets.add(model.get());
                } else if (FORGE_DATA_RUN_CLASSES.contains(target)) {
                    continue;
                } else if (target.startsWith(STAND_IN_PACKAGE)
                        && typeClasses.apply(target).isPresent()) {
                    // ADR-0051 140: a stand-in is among the loader libraries, but FML's processors reach it.
                    targets.add(ClassFile.of().parse(typeClasses.apply(target).get()));
                } else if (typeClasses.apply(target).isPresent()) {
                    problems.add(where + ": target " + dotted(target)
                            + " is in the loader libraries, which FML's Mixin does not transform");
                } else if (!pseudo && (required || gameNamespace(target))) {
                    // ADR-0051 92: NeoForge's Mixin (Fabric's, compatibility 0.17.4) throws for a target class it
                    // cannot find only in a required configuration and otherwise warns, so in a configuration that
                    // is not required a mixin for another mod that is not installed does nothing, as on MinecraftForge.
                    problems.add(where + ": target " + dotted(target) + " is not in the game");
                }
            }
            if (targets.isEmpty()) {
                return;
            }
            for (FieldModel field : mixin.fields()) {
                for (Annotation annotation : annotations(field.attributes())) {
                    String type = annotation.className().stringValue();
                    if (type.equals(SHADOW)) {
                        String name = field.fieldName().stringValue();
                        String descriptor = field.fieldType().stringValue();
                        for (ClassModel target : targets) {
                            if (!hasField(target, name, descriptor, true)) {
                                missing("@Shadow " + name + " (" + descriptor + ")", target);
                            }
                        }
                    } else {
                        other(type);
                    }
                }
            }
            for (MethodModel method : mixin.methods()) {
                // The injectors read their handler's @Local parameters themselves (ADR-0051 56).
                boolean localsRead = annotations(method.attributes()).stream()
                        .map(annotation -> annotation.className().stringValue())
                        .anyMatch(type -> INJECTORS.contains(type)
                                || type.equals(MODIFY_VARIABLE)
                                || EXPRESSION_INJECTORS.contains(type)
                                || type.equals(MODIFY_RETURN_VALUE)
                                || type.equals(WRAP_METHOD));
                checkParameters(method, localsRead);
                for (Annotation annotation : annotations(method.attributes())) {
                    checkMethod(method, annotation, targets);
                }
            }
        }

        private void checkMethod(MethodModel method, Annotation annotation, List<ClassModel> targets) {
            String type = annotation.className().stringValue();
            String name = method.methodName().stringValue();
            String descriptor = method.methodType().stringValue();
            if (INJECTORS.contains(type)) {
                checkInjector(simpleName(type), annotation, method, targets);
            } else if (type.equals(MODIFY_CONSTANT)) {
                checkModifyConstant(annotation, method, targets);
            } else if (type.equals(MODIFY_VARIABLE)) {
                checkModifyVariable(annotation, method, targets);
            } else if (EXPRESSION_INJECTORS.contains(type)) {
                checkExpressionInjector(type, annotation, method, targets);
            } else if (type.equals(WRAP_METHOD)) {
                checkWrapMethod(annotation, method, targets);
            } else if (type.equals(MODIFY_RETURN_VALUE)) {
                checkModifyReturnValue(annotation, method, targets);
            } else if (type.equals(SHADOW) || type.equals(OVERWRITE)) {
                for (ClassModel target : targets) {
                    if (!hasMethod(target, name, descriptor, type.equals(SHADOW))) {
                        missing(simpleName(type) + " " + name + descriptor, target);
                    }
                }
            } else if (type.equals(ACCESSOR)) {
                MethodTypeDesc signature = method.methodTypeSymbol();
                String fieldType = signature.parameterCount() == 0
                        ? signature.returnType().descriptorString()
                        : signature.parameterType(0).descriptorString();
                List<String> names = memberNames(annotation, name, List.of("get", "is", "set"));
                for (ClassModel target : targets) {
                    if (names.stream().noneMatch(field -> hasField(target, field, fieldType, false))) {
                        missing("@Accessor " + names.getFirst() + " (" + fieldType + ")", target);
                    }
                }
            } else if (type.equals(INVOKER)) {
                for (ClassModel target : targets) {
                    checkInvoker(annotation, name, method.methodTypeSymbol(), target);
                }
            } else {
                other(type);
            }
        }

        private void checkInvoker(Annotation annotation, String name, MethodTypeDesc signature, ClassModel target) {
            List<String> names = memberNames(annotation, name, List.of("call", "invoke"));
            // Mixin's AccessorInfo: an invoker named "<init>" (Iris's VertexFormatInvoker) or one whose name starts
            // with
            // "new" or "create" and that returns the target calls a constructor (ADR-0051 94).
            boolean constructor = names.contains("<init>")
                    || ((name.startsWith("new") || name.startsWith("create"))
                            && signature.returnType().equals(target.thisClass().asSymbol()));
            if (constructor) {
                String descriptor = signature
                        .changeReturnType(java.lang.constant.ConstantDescs.CD_void)
                        .descriptorString();
                if (!hasMethod(target, "<init>", descriptor, false)) {
                    missing("@Invoker <init>" + descriptor, target);
                }
                return;
            }
            String descriptor = signature.descriptorString();
            if (names.stream().noneMatch(method -> hasMethod(target, method, descriptor, false))) {
                missing("@Invoker " + names.getFirst() + descriptor, target);
            }
        }

        private void checkInjector(
                String injector, Annotation annotation, MethodModel handler, List<ClassModel> targets) {
            Map<Integer, Optional<LocalSelector>> sugar = localSugar(handler);
            if (element(annotation, "target").isPresent()) {
                problems.add(where + ": " + injector + " target (@Desc) is not checked");
                return;
            }
            // ADR-0051 56: an @Inject handler's @Local parameters, at points the captured locals check reads, without a
            // slice; MixinExtras' other injectors and other @Local uses are not read. ADR-0051 110: a @ModifyArg's as
            // well
            // (it injects at its call as an @Inject there does).
            List<Annotation> atPoints = nestedAnnotations(element(annotation, "at"));
            boolean sugarRead = (injector.equals("@Inject") || injector.equals("@ModifyArg"))
                    && element(annotation, "slice").isEmpty()
                    && atPoints.stream().allMatch(ForgeOnNeoForgeMixins::localsReadable);
            List<LocalSelector> locals = new ArrayList<>();
            for (Optional<LocalSelector> local : sugar.values()) {
                if (sugarRead && local.isPresent()) {
                    locals.add(local.get());
                } else {
                    other(LOCAL);
                }
            }
            Optional<String> capture = element(annotation, "locals")
                    .filter(value -> value instanceof AnnotationValue.OfEnum)
                    .map(value ->
                            ((AnnotationValue.OfEnum) value).constantName().stringValue())
                    .filter(name -> !name.equals("NO_CAPTURE"));
            // ADR-0051 36: an @Inject that captures locals at HEAD, TAIL, RETURN or a call (INVOKE, with its ordinal
            // and shift), without a slice, is checked against the local variable table of the method in NeoForge's
            // patched game; other captures are not read.
            List<Annotation> capturePoints = new ArrayList<>();
            if (capture.isPresent()) {
                capturePoints = nestedAnnotations(element(annotation, "at"));
                boolean readable = injector.equals("@Inject")
                        && CHECKED_CAPTURES.contains(capture.get())
                        && element(annotation, "slice").isEmpty()
                        && !capturePoints.isEmpty()
                        && capturePoints.stream().allMatch(ForgeOnNeoForgeMixins::localsReadable);
                if (!readable) {
                    problems.add(where + ": " + injector + " captured locals are not checked");
                    return;
                }
            }
            List<Annotation> points = new ArrayList<>(nestedAnnotations(element(annotation, "at")));
            for (Annotation slice : nestedAnnotations(element(annotation, "slice"))) {
                points.addAll(nestedAnnotations(element(slice, "from")));
                points.addAll(nestedAnnotations(element(slice, "to")));
            }
            for (String selector : strings(element(annotation, "method"))) {
                Optional<Selector> parsed = Selector.parse(selector);
                if (parsed.isEmpty()) {
                    problems.add(where + ": " + injector + " method " + selector + " is not checked");
                    continue;
                }
                for (ClassModel target : targets) {
                    List<MethodModel> methods = parsed.get().in(target);
                    if (methods.isEmpty()) {
                        noMethod(injector + " method " + selector, target, annotation);
                        continue;
                    }
                    for (Annotation point : points) {
                        checkPoint(injector, point, target, methods);
                    }
                    if (capture.isPresent()) {
                        for (MethodModel method : methods) {
                            for (Annotation point : capturePoints) {
                                checkLocals(handler, sugarIndexes(handler, sugar), target, method, point);
                            }
                        }
                    }
                    for (LocalSelector local : locals) {
                        for (MethodModel method : methods) {
                            for (Annotation point : atPoints) {
                                checkLocalSelector(local, target, method, point, true);
                            }
                        }
                    }
                }
            }
        }

        /**
         * The locals {@code handler} captures (its parameters after the {@code CallbackInfo}) are, in order, the first
         * locals in scope after {@code method}'s parameters at each instruction {@code at} injects before (HEAD: the
         * first; TAIL: the last return; RETURN: every return; INVOKE: each matching call, or the given ordinal of them,
         * or with {@code shift = AFTER} the instruction after it), by the method's local variable table, as Mixin's
         * capture finds them; a method without that table is not checked.
         */
        private void checkLocals(
                MethodModel handler, Set<Integer> sugar, ClassModel target, MethodModel method, Annotation at) {
            String in = dotted(target.thisClass().asInternalName()) + "#"
                    + method.methodName().stringValue();
            List<String> captured = capturedLocals(handler.methodTypeSymbol(), sugar);
            if (captured == null) {
                problems.add(where + ": @Inject captured locals without a CallbackInfo parameter are not checked");
                return;
            }
            Optional<Points> found = Points.of(method, at);
            if (found.isPresent()
                    && found.get().offsets().isEmpty()
                    && element(at, "value")
                            .map(ForgeOnNeoForgeMixins::string)
                            .orElse("")
                            .equals("JUMP")) {
                problems.add(where + ": @Inject captures locals at a JUMP that " + in + " does not have");
                return;
            }
            if (found.isEmpty() || found.get().offsets().isEmpty()) {
                // The point itself is checked with the injector's other points; nothing to capture at.
                return;
            }
            Points points = found.get();
            if (points.table().isEmpty()) {
                problems.add(where + ": @Inject captured locals in " + in + ", which has no local variable table, are"
                        + " not checked");
                return;
            }
            int first = argumentSlots(method);
            for (int position : points.offsets()) {
                List<String> locals = new ArrayList<>();
                Slot[] frame = points.frame(target, method, position, false);
                for (int slot = first; slot < frame.length; slot++) {
                    if (frame[slot] != null) {
                        locals.add(frame[slot].descriptor());
                    }
                }
                if (captured.size() > locals.size()
                        || !locals.subList(0, captured.size()).equals(captured)) {
                    problems.add(where + ": @Inject captures " + captured + " at " + pointText(at) + " of " + in
                            + ", where the locals are " + locals);
                    return;
                }
            }
        }

        /**
         * ADR-0051 56: {@code local} finds its local at each point {@code at} injects at in {@code method}, as Mixin's
         * {@code LocalVariableDiscriminator.findLocal} does.
         *
         * <p>ADR-0051 119: for a MixinExtras {@code @Local} ({@code sugar}), at one point at least. MixinExtras's {@code
         * SugarInjector.validateApplicators} (0.5.4 in Forge mods, 0.5.5 in NeoForge 26.2) drops each point where a
         * sugar fails to validate and keeps the error only for when the injection fails afterwards, so the handler
         * still injects at the other points, on Forge as on NeoForge.
         */
        private void checkLocalSelector(
                LocalSelector local, ClassModel target, MethodModel method, Annotation at, boolean sugar) {
            String in = dotted(target.thisClass().asInternalName()) + "#"
                    + method.methodName().stringValue();
            Optional<Points> found = Points.of(method, at);
            if (found.isEmpty() || found.get().offsets().isEmpty()) {
                return;
            }
            Points points = found.get();
            if (points.table().isEmpty() && (!local.argsOnly() || !local.names().isEmpty())) {
                problems.add(
                        where + ": " + local + " in " + in + ", which has no local variable table, is not checked");
                return;
            }
            int base = method.flags().has(java.lang.reflect.AccessFlag.STATIC) ? 0 : 1;
            String missed = null;
            for (int position : points.offsets()) {
                Slot[] frame = points.frame(target, method, local.argsOnly() ? 0 : position, local.argsOnly());
                if (local.argsOnly()) {
                    frame = java.util.Arrays.copyOf(frame, Math.min(frame.length, argumentSlots(method)));
                }
                if (local.find(frame, base) >= 0) {
                    if (sugar) {
                        return;
                    }
                    continue;
                }
                if (missed == null) {
                    String what = local.implicit(base)
                            ? "finds " + local.count(frame, base) + " locals of its type"
                            : "finds no local";
                    List<String> locals = new ArrayList<>();
                    for (Slot slot : frame) {
                        if (slot != null) {
                            locals.add(slot.toString());
                        }
                    }
                    missed = local + " " + what + " at " + pointText(at) + " of " + in + ", where the locals are "
                            + locals;
                }
                if (!sugar) {
                    break;
                }
            }
            if (missed != null) {
                problems.add(where + ": " + (sugar ? missed + ", nor at any other point" : missed));
            }
        }

        /**
         * ADR-0051 56: a {@code @ModifyVariable} with only a method, a point the captured locals check reads and the
         * local's selector, whose handler takes and returns the variable's type (and is static when the method is; ADR-0051 86: it may take
         * the method's first arguments after the variable, as Mixin's {@code ModifyVariableInjector} allows),
         * finds its local in each method it names.
         */
        private void checkModifyVariable(Annotation annotation, MethodModel handler, List<ClassModel> targets) {
            String injector = "@ModifyVariable";
            for (AnnotationElement element : annotation.elements()) {
                String name = element.name().stringValue();
                if (!Set.of("method", "at", "remap", "require").contains(name) && !DISCRIMINATOR.contains(name)) {
                    problems.add(where + ": " + injector + " " + name + " is not checked");
                    return;
                }
            }
            List<Annotation> points = nestedAnnotations(element(annotation, "at"));
            if (points.size() != 1) {
                problems.add(where + ": " + injector + " without an @At is not checked");
                return;
            }
            Annotation at = points.getFirst();
            boolean load = argumentLoad(annotation, at);
            boolean store = storePoint(at);
            boolean shifted = shiftedReturn(at);
            if (!load && !store && !shifted && !localsReadable(at)) {
                problems.add(where + ": " + injector + " at "
                        + element(at, "value")
                                .map(ForgeOnNeoForgeMixins::string)
                                .orElse("") + " is not checked");
                return;
            }
            MethodTypeDesc signature = handler.methodTypeSymbol();
            if (signature.parameterCount() < 1 || !signature.parameterType(0).equals(signature.returnType())) {
                problems.add(where + ": " + injector + " handler " + signature.descriptorString() + " is not checked");
                return;
            }
            Optional<LocalSelector> parsedLocal = LocalSelector.parse(
                    injector, annotation, signature.returnType().descriptorString(), Set.of("method", "at", "require"));
            if (parsedLocal.isEmpty()) {
                problems.add(where + ": " + injector + " local selector is not checked");
                return;
            }
            LocalSelector local = parsedLocal.get();
            boolean staticHandler = handler.flags().has(java.lang.reflect.AccessFlag.STATIC);
            for (String selector : strings(element(annotation, "method"))) {
                // ADR-0051 169: Mixin injects at the stores it finds in every method the selector names, and none in
                // the
                // others (the compiler's bridges); together they answer for the injector's require.
                Optional<Selector> every = store ? Selector.everyNamed(selector) : Optional.empty();
                Optional<Selector> parsed = every.isPresent() ? every : Selector.parse(selector);
                if (parsed.isEmpty()) {
                    problems.add(where + ": " + injector + " method " + selector + " is not checked");
                    continue;
                }
                for (ClassModel target : targets) {
                    List<MethodModel> methods = parsed.get().in(target);
                    if (methods.isEmpty()) {
                        noMethod(injector + " method " + selector, target, annotation);
                        continue;
                    }
                    if (every.isPresent()) {
                        List<MethodModel> storing = methods.stream()
                                .filter(method -> storesKind(method, local.type()))
                                .toList();
                        if (storing.isEmpty()) {
                            problems.add(where + ": " + local + " at STORE finds no store in "
                                    + dotted(target.thisClass().asInternalName()) + "#" + selector);
                            continue;
                        }
                        methods = storing;
                    }
                    if (!load && !store) {
                        checkPoint(injector, at, target, methods);
                    }
                    for (MethodModel method : methods) {
                        if (shifted
                                && Points.of(method, at)
                                        .filter(moved -> !moved.offsets().isEmpty())
                                        .isEmpty()) {
                            problems.add(where + ": " + injector + " at " + pointText(at) + " shifted by "
                                    + shiftBy(at) + " in "
                                    + dotted(target.thisClass().asInternalName()) + "#"
                                    + method.methodName().stringValue() + " is not checked");
                            continue;
                        }
                        // ADR-0051 96: Mixin checks a @ModifyVariable handler's modifiers only loosely (Injector
                        // checkTargetForNode -> checkTargetModifiers(target, false)): a static handler may modify a
                        // local of an instance method; a handler that is not static may not serve a static method.
                        if (!staticHandler && method.flags().has(java.lang.reflect.AccessFlag.STATIC)) {
                            problems.add(where + ": " + injector + " handler is not static, unlike "
                                    + dotted(target.thisClass().asInternalName()) + "#"
                                    + method.methodName().stringValue());
                            continue;
                        }
                        List<ClassDesc> captured = signature.parameterList().subList(1, signature.parameterCount());
                        List<ClassDesc> arguments = method.methodTypeSymbol().parameterList();
                        if (captured.size() > arguments.size()
                                || !arguments.subList(0, captured.size()).equals(captured)) {
                            problems.add(where + ": " + injector + " handler " + signature.descriptorString()
                                    + " does not take the arguments of "
                                    + dotted(target.thisClass().asInternalName()) + "#"
                                    + method.methodName().stringValue());
                            continue;
                        }
                        if (load) {
                            checkArgumentLoad(local, target, method, at);
                            continue;
                        }
                        if (store) {
                            checkStore(local, target, method, at);
                            continue;
                        }
                        checkLocalSelector(local, target, method, at, false);
                    }
                }
            }
        }

        /** Whether {@code method} has a store instruction of the opcode {@code STORE} takes for {@code type}. */
        private static boolean storesKind(MethodModel method, String type) {
            java.lang.classfile.TypeKind kind = java.lang.classfile.TypeKind.from(ClassDesc.ofDescriptor(type))
                    .asLoadable();
            return method.findAttribute(Attributes.code()).stream()
                    .flatMap(code -> code.elementList().stream())
                    .anyMatch(element -> element instanceof java.lang.classfile.instruction.StoreInstruction stored
                            && stored.typeKind() == kind);
        }

        /** ADR-0051 131: whether {@code at} is a {@code STORE} with at most an {@code ordinal}. */
        private static boolean storePoint(Annotation at) {
            return element(at, "value")
                            .filter(value -> string(value).equals("STORE"))
                            .isPresent()
                    && at.elements().stream()
                            .allMatch(e ->
                                    Set.of("value", "ordinal").contains(e.name().stringValue()));
        }

        /** Whether {@code at} is a {@code LOAD} with at most an {@code ordinal}, of an argument ({@code argsOnly}). */
        private static boolean argumentLoad(Annotation injector, Annotation at) {
            return element(at, "value")
                            .filter(value -> string(value).equals("LOAD"))
                            .isPresent()
                    && at.elements().stream()
                            .allMatch(e ->
                                    Set.of("value", "ordinal").contains(e.name().stringValue()))
                    && element(injector, "argsOnly")
                            .filter(value -> value instanceof AnnotationValue.OfBoolean flag && flag.booleanValue())
                            .isPresent();
        }

        /**
         * ADR-0051 86: Mixin's {@code BeforeLoadLocal} takes each instruction that loads the slot the selector finds
         * (or the {@code ordinal}-th). An argument keeps its slot and type for the whole method, so the frame at the
         * method's start answers for every load.
         */
        private void checkArgumentLoad(LocalSelector local, ClassModel target, MethodModel method, Annotation at) {
            String in = dotted(target.thisClass().asInternalName()) + "#"
                    + method.methodName().stringValue();
            int base = method.flags().has(java.lang.reflect.AccessFlag.STATIC) ? 0 : 1;
            Optional<CodeAttribute> code = method.findAttribute(Attributes.code());
            Slot[] frame = code.isEmpty()
                    ? new Slot[0]
                    : new Points(List.of(), List.of(), Map.of(), 0).frame(target, method, 0, true);
            int slot = local.find(frame, base);
            if (slot < 0) {
                problems.add(where + ": " + local + " finds no argument of " + in);
                return;
            }
            int ordinal = element(at, "ordinal")
                    .filter(value -> value instanceof AnnotationValue.OfInt)
                    .map(value -> ((AnnotationValue.OfInt) value).intValue())
                    .orElse(0);
            long loads = code.get().elementList().stream()
                    .filter(element -> element instanceof java.lang.classfile.instruction.LoadInstruction instruction
                            && instruction.slot() == slot)
                    .count();
            if (loads <= Math.max(ordinal, 0)) {
                problems.add(where + ": " + local + " at LOAD " + ordinal + " finds " + loads + " load(s) in " + in);
            }
        }

        /**
         * ADR-0051 131: Mixin's {@code AfterStoreLocal} ({@code STORE}) takes each store instruction of the handler's
         * type ({@code Type.getOpcode(ISTORE)}: one opcode for every reference type, one for the int-like types) and,
         * at the instruction after it, asks the selector for its local; the store counts when that local is the slot
         * it stored to. The {@code @At}'s {@code ordinal} picks one of the counted stores; without it, each one.
         */
        private void checkStore(LocalSelector local, ClassModel target, MethodModel method, Annotation at) {
            String in = dotted(target.thisClass().asInternalName()) + "#"
                    + method.methodName().stringValue();
            Optional<Points> found = Points.of(method, at);
            Optional<CodeAttribute> code = method.findAttribute(Attributes.code());
            if (found.isEmpty() || code.isEmpty()) {
                return;
            }
            Points points = found.get();
            if (points.table().isEmpty() && (!local.argsOnly() || !local.names().isEmpty())) {
                problems.add(
                        where + ": " + local + " in " + in + ", which has no local variable table, is not checked");
                return;
            }
            java.lang.classfile.TypeKind kind = java.lang.classfile.TypeKind.from(ClassDesc.ofDescriptor(local.type()))
                    .asLoadable();
            int base = method.flags().has(java.lang.reflect.AccessFlag.STATIC) ? 0 : 1;
            int ordinal = element(at, "ordinal")
                    .filter(value -> value instanceof AnnotationValue.OfInt)
                    .map(value -> ((AnnotationValue.OfInt) value).intValue())
                    .orElse(-1);
            int stores = 0;
            int offset = 0;
            for (CodeElement element : code.get().elementList()) {
                if (!(element instanceof Instruction instruction)) {
                    continue;
                }
                offset += instruction.sizeInBytes();
                if (instruction instanceof java.lang.classfile.instruction.StoreInstruction stored
                        && stored.typeKind() == kind) {
                    Slot[] frame = points.frame(target, method, local.argsOnly() ? 0 : offset, local.argsOnly());
                    if (local.argsOnly()) {
                        frame = java.util.Arrays.copyOf(frame, Math.min(frame.length, argumentSlots(method)));
                    }
                    if (local.find(frame, base) == stored.slot()) {
                        stores++;
                    }
                }
            }
            if (stores <= Math.max(ordinal, 0)) {
                problems.add(where + ": " + local + " at STORE" + (ordinal < 0 ? "" : " " + ordinal) + " finds "
                        + stores + " store(s) in " + in);
            }
        }

        /**
         * ADR-0051 59: MixinExtras' {@code @WrapOperation} of a method call and {@code @ModifyExpressionValue} of a
         * call's value or a field's read, with only {@code method} (names, or a name pattern {@code /regex/} matched as
         * Mixin's {@code MemberMatcher} matches one) and one {@code @At} ({@code INVOKE}, or {@code FIELD} for {@code
         * @ModifyExpressionValue}) with a full target and at most an {@code ordinal}. A {@code @WrapOperation} handler
         * takes the call's receiver (unless the call is static) and arguments, then an {@code Operation}, and returns the
         * call's type; a {@code @ModifyExpressionValue} handler takes and returns the value's type, and each instruction
         * it selects has a value (a call that is not {@code void}, a field read), as MixinExtras' {@code
         * checkTargetReturnsAValue} asks. Then come only {@code @Local} parameters the check reads; the handler is static
         * when the method is, as Mixin's {@code checkTargetModifiers} asks. Each method it names has the instruction (and
         * its ordinal), and each {@code @Local} finds its local there, as MixinExtras' {@code LocalSugarApplicator} finds
         * it with Mixin's {@code LocalVariableDiscriminator}.
         */
        private void checkExpressionInjector(
                String type, Annotation annotation, MethodModel handler, List<ClassModel> targets) {
            boolean wrap = type.equals(WRAP_OPERATION);
            boolean condition = WRAP_WITH_CONDITION.contains(type);
            String injector = simpleName(type);
            for (AnnotationElement element : annotation.elements()) {
                String name = element.name().stringValue();
                if (!Set.of("method", "at", "remap", "require", "allow").contains(name)) {
                    problems.add(where + ": " + injector + " " + name + " is not checked");
                    return;
                }
            }
            List<Annotation> points = nestedAnnotations(element(annotation, "at"));
            if (points.size() != 1) {
                problems.add(where + ": " + injector + " without one @At is not checked");
                return;
            }
            Annotation at = points.getFirst();
            String point =
                    element(at, "value").map(ForgeOnNeoForgeMixins::string).orElse("");
            // ADR-0051 91: a @WrapOperation of a constructor call (NEW) names the constructor as (arguments)Lowner;.
            // ADR-0051 110: a @ModifyExpressionValue of a new object (NEW) names only its class, Lowner;.
            boolean newValue = !wrap && !condition && point.equals("NEW");
            Optional<Access> access = element(at, "target")
                    .map(ForgeOnNeoForgeMixins::string)
                    .flatMap(target -> newValue
                            ? Access.parseNewClass(target)
                            : point.equals("NEW") ? Access.parseNew(target) : Access.parse(target));
            boolean readable = access.isPresent()
                    && (point.equals("INVOKE") && access.get().call() != null
                            || wrap && point.equals("NEW")
                            || newValue
                            || !wrap
                                    && !condition
                                    && point.equals("FIELD")
                                    && access.get().field() != null)
                    && at.elements().stream()
                            .allMatch(e -> Set.of("value", "target", "ordinal", "remap")
                                    .contains(e.name().stringValue()));
            if (!readable) {
                problems.add(where + ": " + injector + " at " + pointText(at) + " is not checked");
                return;
            }
            Map<Integer, Optional<LocalSelector>> sugar = localSugar(handler);
            if (sugar.values().stream().anyMatch(Optional::isEmpty)) {
                other(LOCAL);
                return;
            }
            List<ClassDesc> parameters = handler.methodTypeSymbol().parameterList();
            Set<Integer> sugarIndexes = sugarIndexes(handler, sugar);
            int leading = parameters.size() - sugarIndexes.size();
            if (sugarIndexes.stream().anyMatch(index -> index < leading)) {
                problems.add(where + ": " + injector + " handler with @Local before other parameters is not checked");
                return;
            }
            List<ClassDesc> taken = parameters.subList(0, leading);
            boolean staticHandler = handler.flags().has(java.lang.reflect.AccessFlag.STATIC);
            int ordinal = element(at, "ordinal")
                    .filter(value -> value instanceof AnnotationValue.OfInt)
                    .map(value -> ((AnnotationValue.OfInt) value).intValue())
                    .orElse(-1);
            // Mixin counts the injections into one target class against require and allow.
            int require = element(annotation, "require")
                    .filter(value -> value instanceof AnnotationValue.OfInt)
                    .map(value -> ((AnnotationValue.OfInt) value).intValue())
                    .filter(value -> value >= 0)
                    .orElse(defaultRequire);
            int allow = element(annotation, "allow")
                    .filter(value -> value instanceof AnnotationValue.OfInt)
                    .map(value -> ((AnnotationValue.OfInt) value).intValue())
                    .orElse(-1);
            List<Selector> selectors = new ArrayList<>();
            for (String selector : strings(element(annotation, "method"))) {
                Optional<Selector> parsed = Selector.parse(selector).or(() -> Selector.namePattern(selector));
                if (parsed.isEmpty()) {
                    problems.add(where + ": " + injector + " method " + selector + " is not checked");
                    return;
                }
                selectors.add(parsed.get());
            }
            for (ClassModel target : targets) {
                String owner = dotted(target.thisClass().asInternalName());
                java.util.LinkedHashMap<String, MethodModel> methods = new java.util.LinkedHashMap<>();
                for (Selector selector : selectors) {
                    List<MethodModel> matched = selector.in(target);
                    if (matched.isEmpty()) {
                        noMethod(injector + " method " + selector.name(), target, annotation);
                    }
                    matched.forEach(method -> methods.putIfAbsent(
                            method.methodName().stringValue()
                                    + method.methodType().stringValue(),
                            method));
                }
                int injections = 0;
                for (MethodModel method : methods.values()) {
                    String in = owner + "#" + method.methodName().stringValue();
                    List<Instruction> found = newValue
                            ? newObjects(method, access.get().owner())
                            : access.get().in(method);
                    List<Instruction> selected =
                            ordinal < 0 ? found : ordinal < found.size() ? List.of(found.get(ordinal)) : List.of();
                    if (selected.isEmpty()) {
                        continue;
                    }
                    injections += selected.size();
                    if (!staticHandler && method.flags().has(java.lang.reflect.AccessFlag.STATIC)) {
                        problems.add(where + ": " + injector + " handler is not static, unlike " + in);
                        continue;
                    }
                    List<ClassDesc> wanted = new ArrayList<>();
                    ClassDesc returned;
                    if (wrap && access.get().constructs()) {
                        wanted.addAll(access.get().call().parameterList());
                        wanted.add(ClassDesc.ofDescriptor(OPERATION));
                        returned = access.get().owner();
                    } else if (wrap || condition) {
                        if (selected.getFirst().opcode() != java.lang.classfile.Opcode.INVOKESTATIC) {
                            wanted.add(access.get().owner());
                        }
                        wanted.addAll(access.get().call().parameterList());
                        if (wrap) {
                            wanted.add(ClassDesc.ofDescriptor(OPERATION));
                            returned = access.get().call().returnType();
                        } else if (!access.get().call().returnType().equals(java.lang.constant.ConstantDescs.CD_void)) {
                            // MixinExtras wraps only a call that leaves no value in a condition.
                            problems.add(where + ": " + injector + " at " + pointText(at) + " selects a call with a"
                                    + " value in " + in);
                            continue;
                        } else {
                            returned = java.lang.constant.ConstantDescs.CD_boolean;
                        }
                    } else if (newValue) {
                        returned = access.get().owner();
                        wanted.add(returned);
                    } else {
                        if (selected.stream()
                                .anyMatch(instruction -> !access.get().hasValue(instruction))) {
                            problems.add(where + ": " + injector + " at " + pointText(at) + " selects an"
                                    + " instruction without a value in " + in);
                            continue;
                        }
                        returned = access.get().valueType();
                        wanted.add(returned);
                    }
                    // After what the injector passes, Mixin's validateParams lets the handler take the leading
                    // arguments of the method (captureTargetArgs).
                    List<ClassDesc> arguments = method.methodTypeSymbol().parameterList();
                    boolean fits = taken.size() >= wanted.size()
                            && taken.subList(0, wanted.size()).equals(wanted)
                            && taken.size() - wanted.size() <= arguments.size()
                            && taken.subList(wanted.size(), taken.size())
                                    .equals(arguments.subList(0, taken.size() - wanted.size()))
                            && handler.methodTypeSymbol().returnType().equals(returned);
                    if (!fits) {
                        problems.add(where + ": " + injector + " handler "
                                + handler.methodTypeSymbol().descriptorString() + " does not take "
                                + wanted.stream()
                                        .map(ClassDesc::descriptorString)
                                        .toList()
                                + " (then leading arguments of the method) and return " + returned.descriptorString()
                                + " for " + in);
                        continue;
                    }
                    for (Optional<LocalSelector> local : sugar.values()) {
                        checkLocalSelector(local.orElseThrow(), target, method, at, true);
                    }
                }
                if (injections < require) {
                    problems.add(where + ": " + injector + " at " + pointText(at) + " finds " + injections
                            + " instruction(s) in " + owner + ", fewer than require " + require);
                }
                if (allow >= 0 && injections > allow) {
                    problems.add(where + ": " + injector + " at " + pointText(at) + " finds " + injections
                            + " instruction(s) in " + owner + ", more than allow " + allow);
                }
            }
        }

        /** The {@code new} instructions of {@code owner} in {@code method}, in order. */
        private static List<Instruction> newObjects(MethodModel method, ClassDesc owner) {
            List<Instruction> found = new ArrayList<>();
            method.findAttribute(Attributes.code()).ifPresent(code -> {
                for (CodeElement element : code.elementList()) {
                    if (element instanceof NewObjectInstruction created
                            && created.className().asSymbol().equals(owner)) {
                        found.add(created);
                    }
                }
            });
            return found;
        }

        /**
         * ADR-0051 110: MixinExtras' {@code @ModifyReturnValue}, with only {@code method} (full selectors or names),
         * {@code at} (one plain {@code RETURN} or {@code TAIL}), {@code remap}, {@code require} and {@code allow}. Its
         * handler takes the method's return type (then, optionally, the method's leading arguments, as Mixin's {@code
         * captureTargetArgs} allows, then {@code @Local} and {@code @Share} parameters), returns that type, and is static
         * when the method is; the method returns a value; its {@code @Local} parameters find their locals at each
         * return; at least {@code require} (default: the configuration's {@code defaultRequire}) and at most {@code
         * allow} returns of each target are found.
         */
        private void checkModifyReturnValue(Annotation annotation, MethodModel handler, List<ClassModel> targets) {
            String injector = "@ModifyReturnValue";
            for (AnnotationElement element : annotation.elements()) {
                String name = element.name().stringValue();
                if (!Set.of("method", "at", "remap", "require", "allow").contains(name)) {
                    problems.add(where + ": " + injector + " " + name + " is not checked");
                    return;
                }
            }
            List<Annotation> points = nestedAnnotations(element(annotation, "at"));
            String point = points.size() == 1
                    ? element(points.getFirst(), "value")
                            .map(ForgeOnNeoForgeMixins::string)
                            .orElse("")
                    : "";
            if (!Set.of("RETURN", "TAIL").contains(point)
                    || points.getFirst().elements().size() != 1) {
                problems.add(where + ": " + injector + " without one plain @At(RETURN) or @At(TAIL) is not checked");
                return;
            }
            Annotation at = points.getFirst();
            Map<Integer, Optional<LocalSelector>> sugar = localSugar(handler);
            if (sugar.values().stream().anyMatch(Optional::isEmpty)) {
                other(LOCAL);
                return;
            }
            List<ClassDesc> parameters = handler.methodTypeSymbol().parameterList();
            Set<Integer> sugarIndexes = sugarIndexes(handler, sugar);
            int leading = parameters.size() - sugarIndexes.size();
            if (leading < 1 || sugarIndexes.stream().anyMatch(index -> index < leading)) {
                problems.add(where + ": " + injector + " handler with sugar before other parameters is not checked");
                return;
            }
            List<ClassDesc> taken = parameters.subList(0, leading);
            boolean staticHandler = handler.flags().has(java.lang.reflect.AccessFlag.STATIC);
            int require = element(annotation, "require")
                    .filter(value -> value instanceof AnnotationValue.OfInt)
                    .map(value -> ((AnnotationValue.OfInt) value).intValue())
                    .filter(value -> value >= 0)
                    .orElse(defaultRequire);
            int allow = element(annotation, "allow")
                    .filter(value -> value instanceof AnnotationValue.OfInt)
                    .map(value -> ((AnnotationValue.OfInt) value).intValue())
                    .orElse(-1);
            List<Selector> selectors = new ArrayList<>();
            for (String selector : strings(element(annotation, "method"))) {
                Optional<Selector> parsed = Selector.parse(selector).or(() -> Selector.namePattern(selector));
                if (parsed.isEmpty()) {
                    problems.add(where + ": " + injector + " method " + selector + " is not checked");
                    return;
                }
                selectors.add(parsed.get());
            }
            for (ClassModel target : targets) {
                String owner = dotted(target.thisClass().asInternalName());
                java.util.LinkedHashMap<String, MethodModel> methods = new java.util.LinkedHashMap<>();
                for (Selector selector : selectors) {
                    List<MethodModel> matched = selector.in(target);
                    if (matched.isEmpty()) {
                        noMethod(injector + " method " + selector.name(), target, annotation);
                    }
                    matched.forEach(method -> methods.putIfAbsent(
                            method.methodName().stringValue()
                                    + method.methodType().stringValue(),
                            method));
                }
                int injections = 0;
                for (MethodModel method : methods.values()) {
                    String in = owner + "#" + method.methodName().stringValue();
                    ClassDesc returned = method.methodTypeSymbol().returnType();
                    if (returned.equals(java.lang.constant.ConstantDescs.CD_void)) {
                        problems.add(where + ": " + injector + " selects " + in + ", which returns no value");
                        continue;
                    }
                    injections += Points.of(method, at)
                            .map(found -> found.offsets().size())
                            .orElse(0);
                    if (!staticHandler && method.flags().has(java.lang.reflect.AccessFlag.STATIC)) {
                        problems.add(where + ": " + injector + " handler is not static, unlike " + in);
                        continue;
                    }
                    List<ClassDesc> arguments = method.methodTypeSymbol().parameterList();
                    boolean fits = taken.getFirst().equals(returned)
                            && taken.size() - 1 <= arguments.size()
                            && taken.subList(1, taken.size()).equals(arguments.subList(0, taken.size() - 1))
                            && handler.methodTypeSymbol().returnType().equals(returned);
                    if (!fits) {
                        problems.add(where + ": " + injector + " handler "
                                + handler.methodTypeSymbol().descriptorString() + " does not take and return "
                                + returned.descriptorString() + " (then leading arguments of the method) for " + in);
                        continue;
                    }
                    for (Optional<LocalSelector> local : sugar.values()) {
                        checkLocalSelector(local.orElseThrow(), target, method, at, true);
                    }
                }
                if (injections < require) {
                    problems.add(where + ": " + injector + " at " + pointText(at) + " finds " + injections
                            + " return(s) in " + owner + ", fewer than require " + require);
                }
                if (allow >= 0 && injections > allow) {
                    problems.add(where + ": " + injector + " at " + pointText(at) + " finds " + injections
                            + " return(s) in " + owner + ", more than allow " + allow);
                }
            }
        }

        /**
         * ADR-0051 91: MixinExtras' {@code @WrapMethod}, with only {@code method} (full selectors or names), {@code
         * remap}, {@code require} and {@code allow}. Its handler takes the method's parameters, then an {@code
         * Operation}, returns the method's type, and is static when the method is; at least {@code require} (default: the
         * configuration's {@code defaultRequire}) and at most {@code allow} methods of each target are wrapped.
         */
        private void checkWrapMethod(Annotation annotation, MethodModel handler, List<ClassModel> targets) {
            String injector = "@WrapMethod";
            for (AnnotationElement element : annotation.elements()) {
                String name = element.name().stringValue();
                if (!Set.of("method", "remap", "require", "allow").contains(name)) {
                    problems.add(where + ": " + injector + " " + name + " is not checked");
                    return;
                }
            }
            int require = element(annotation, "require")
                    .filter(value -> value instanceof AnnotationValue.OfInt)
                    .map(value -> ((AnnotationValue.OfInt) value).intValue())
                    .filter(value -> value >= 0)
                    .orElse(defaultRequire);
            int allow = element(annotation, "allow")
                    .filter(value -> value instanceof AnnotationValue.OfInt)
                    .map(value -> ((AnnotationValue.OfInt) value).intValue())
                    .orElse(-1);
            List<Selector> selectors = new ArrayList<>();
            for (String selector : strings(element(annotation, "method"))) {
                Optional<Selector> parsed = Selector.parse(selector);
                if (parsed.isEmpty()) {
                    problems.add(where + ": " + injector + " method " + selector + " is not checked");
                    return;
                }
                selectors.add(parsed.get());
            }
            boolean staticHandler = handler.flags().has(java.lang.reflect.AccessFlag.STATIC);
            for (ClassModel target : targets) {
                String owner = dotted(target.thisClass().asInternalName());
                java.util.LinkedHashMap<String, MethodModel> methods = new java.util.LinkedHashMap<>();
                for (Selector selector : selectors) {
                    List<MethodModel> matched = selector.in(target);
                    if (matched.isEmpty()) {
                        missing(injector + " method " + selector.name(), target);
                    }
                    matched.forEach(method -> methods.putIfAbsent(
                            method.methodName().stringValue()
                                    + method.methodType().stringValue(),
                            method));
                }
                for (MethodModel method : methods.values()) {
                    String in = owner + "#" + method.methodName().stringValue();
                    if (staticHandler != method.flags().has(java.lang.reflect.AccessFlag.STATIC)) {
                        problems.add(where + ": " + injector + " handler is " + (staticHandler ? "" : "not ")
                                + "static, unlike " + in);
                        continue;
                    }
                    List<ClassDesc> wanted =
                            new ArrayList<>(method.methodTypeSymbol().parameterList());
                    wanted.add(ClassDesc.ofDescriptor(OPERATION));
                    ClassDesc returned = method.methodTypeSymbol().returnType();
                    if (!handler.methodTypeSymbol().parameterList().equals(wanted)
                            || !handler.methodTypeSymbol().returnType().equals(returned)) {
                        problems.add(where + ": " + injector + " handler "
                                + handler.methodTypeSymbol().descriptorString() + " does not take "
                                + wanted.stream()
                                        .map(ClassDesc::descriptorString)
                                        .toList() + " and return "
                                + returned.descriptorString() + " for " + in);
                    }
                }
                if (methods.size() < require) {
                    problems.add(where + ": " + injector + " finds " + methods.size() + " method(s) in " + owner
                            + ", fewer than require " + require);
                }
                if (allow >= 0 && methods.size() > allow) {
                    problems.add(where + ": " + injector + " finds " + methods.size() + " method(s) in " + owner
                            + ", more than allow " + allow);
                }
            }
        }

        /** The indexes of the handler's sugar parameters: its {@code @Local} ones ({@code locals}) and {@code @Share} ones. */
        private static Set<Integer> sugarIndexes(MethodModel handler, Map<Integer, Optional<LocalSelector>> locals) {
            Set<Integer> indexes = new java.util.TreeSet<>(locals.keySet());
            List<List<Annotation>> parameters = parameterAnnotations(handler);
            for (int i = 0; i < parameters.size(); i++) {
                if (parameters.get(i).stream().anyMatch(a -> a.className().equalsString(SHARE))) {
                    indexes.add(i);
                }
            }
            return indexes;
        }

        /**
         * The type of the local a parameter of type {@code type} selects: a mutable reference's local type ({@code
         * LocalRef}'s from the handler's generic signature), else {@code type} itself; a reference the signature does
         * not name a class for stays {@code type} (and is not read).
         */
        private static String referredType(MethodModel handler, int index, String type) {
            if (LOCAL_REFERENCES.containsKey(type)) {
                return LOCAL_REFERENCES.get(type);
            }
            if (!type.equals(LOCAL_REF)) {
                return type;
            }
            return handler.findAttribute(Attributes.signature())
                    .map(signature -> java.lang.classfile.MethodSignature.parseFrom(
                            signature.signature().stringValue()))
                    .filter(signature -> signature.arguments().size()
                            == handler.methodTypeSymbol().parameterCount())
                    .map(signature -> signature.arguments().get(index))
                    .filter(argument -> argument instanceof java.lang.classfile.Signature.ClassTypeSig)
                    .map(argument -> ((java.lang.classfile.Signature.ClassTypeSig) argument).typeArgs())
                    .filter(arguments -> arguments.size() == 1
                            && arguments.getFirst() instanceof java.lang.classfile.Signature.TypeArg.Bounded bounded
                            && bounded.wildcardIndicator()
                                    == java.lang.classfile.Signature.TypeArg.Bounded.WildcardIndicator.NONE
                            && bounded.boundType() instanceof java.lang.classfile.Signature.ClassTypeSig)
                    .map(arguments -> ((java.lang.classfile.Signature.ClassTypeSig)
                                    ((java.lang.classfile.Signature.TypeArg.Bounded) arguments.getFirst()).boundType())
                            .classDesc()
                            .descriptorString())
                    .orElse(type);
        }

        /** The handler's {@code @Local} parameters by index: the selector, or empty when the check does not read it. */
        private Map<Integer, Optional<LocalSelector>> localSugar(MethodModel handler) {
            Map<Integer, Optional<LocalSelector>> sugar = new java.util.TreeMap<>();
            List<List<Annotation>> parameters = parameterAnnotations(handler);
            List<ClassDesc> types = handler.methodTypeSymbol().parameterList();
            for (int i = 0; i < parameters.size(); i++) {
                for (Annotation annotation : parameters.get(i)) {
                    if (!annotation.className().equalsString(LOCAL)) {
                        continue;
                    }
                    // A parameter list Mixin does not line up with the descriptor is not read. ADR-0051 110: a mutable
                    // reference selects a local of the type it refers to (LocalRef: its type argument).
                    String type = parameters.size() == types.size()
                            ? referredType(handler, i, types.get(i).descriptorString())
                            : "Lcom/llamalad7/mixinextras/sugar/ref/";
                    sugar.put(
                            i,
                            type.startsWith("Lcom/llamalad7/mixinextras/")
                                    ? Optional.empty()
                                    : LocalSelector.parse("@Local", annotation, type, Set.of()));
                }
            }
            return sugar;
        }

        /**
         * A {@code @ModifyConstant} with typed constants (ADR-0051 26): each method it names has each constant, and its
         * handler takes the constant's type (then, optionally, the leading parameters of the method) and returns it, and
         * is static when the method is; at least {@code require} (default: the configuration's {@code defaultRequire},
         * else 1) and at most {@code allow} constants are found.
         */
        private void checkModifyConstant(Annotation annotation, MethodModel handler, List<ClassModel> targets) {
            String injector = "@ModifyConstant";
            for (String unread : List.of("target", "slice", "locals")) {
                if (element(annotation, unread).isPresent()) {
                    problems.add(where + ": " + injector + " " + unread + " is not checked");
                    return;
                }
            }
            List<Annotation> constants = nestedAnnotations(element(annotation, "constant"));
            if (constants.isEmpty()) {
                problems.add(where + ": " + injector + " without a @Constant is not checked");
                return;
            }
            List<Constant> wanted = new ArrayList<>();
            for (Annotation constant : constants) {
                Optional<Constant> parsed = Constant.parse(constant);
                if (parsed.isEmpty()) {
                    problems.add(where + ": " + injector + " @Constant "
                            + constant.elements().stream()
                                    .map(element -> element.name().stringValue())
                                    .toList()
                            + " is not checked");
                    return;
                }
                wanted.add(parsed.get());
            }
            MethodTypeDesc signature = handler.methodTypeSymbol();
            int require = element(annotation, "require")
                    .filter(value -> value instanceof AnnotationValue.OfInt)
                    .map(value -> ((AnnotationValue.OfInt) value).intValue())
                    .filter(value -> value >= 0)
                    .orElse(defaultRequire);
            // Mixin's allow: at most this many injections (-1: no limit).
            int allow = element(annotation, "allow")
                    .filter(value -> value instanceof AnnotationValue.OfInt)
                    .map(value -> ((AnnotationValue.OfInt) value).intValue())
                    .orElse(-1);
            boolean staticHandler = handler.flags().has(java.lang.reflect.AccessFlag.STATIC);
            for (String selector : strings(element(annotation, "method"))) {
                Optional<Selector> parsed = Selector.parse(selector);
                if (parsed.isEmpty()) {
                    problems.add(where + ": " + injector + " method " + selector + " is not checked");
                    continue;
                }
                for (ClassModel target : targets) {
                    List<MethodModel> methods = parsed.get().in(target);
                    if (methods.isEmpty()) {
                        noMethod(injector + " method " + selector, target, annotation);
                        continue;
                    }
                    String owner = dotted(target.thisClass().asInternalName());
                    int found = 0;
                    for (MethodModel method : methods) {
                        String in = owner + "#" + method.methodName().stringValue();
                        if (staticHandler != method.flags().has(java.lang.reflect.AccessFlag.STATIC)) {
                            problems.add(where + ": " + injector + " handler is " + (staticHandler ? "" : "not ")
                                    + "static, unlike " + in);
                        }
                        for (Constant constant : wanted) {
                            if (!constant.handledBy(signature, method.methodTypeSymbol())) {
                                problems.add(where + ": " + injector + " handler " + signature.descriptorString()
                                        + " does not take and return "
                                        + constant.type().descriptorString() + " for "
                                        + in);
                                continue;
                            }
                            int count = constant.count(method);
                            if (count == 0) {
                                problems.add(
                                        where + ": " + injector + " constant " + constant.value() + " is not in " + in);
                            }
                            found += count;
                        }
                    }
                    if (found < require) {
                        problems.add(where + ": " + injector + " finds " + found + " constant(s) in " + owner
                                + ", fewer than require " + require);
                    }
                    if (allow >= 0 && found > allow) {
                        problems.add(where + ": " + injector + " finds " + found + " constant(s) in " + owner
                                + ", more than allow " + allow);
                    }
                }
            }
        }

        private void checkPoint(String injector, Annotation at, ClassModel target, List<MethodModel> methods) {
            String value =
                    element(at, "value").map(ForgeOnNeoForgeMixins::string).orElse("");
            if (PLAIN_POINTS.contains(value)) {
                return;
            }
            if (element(at, "desc").isPresent()) {
                problems.add(where + ": " + injector + " at " + value + " with @Desc is not checked");
                return;
            }
            String member =
                    element(at, "target").map(ForgeOnNeoForgeMixins::string).orElse("");
            boolean known = CALL_POINTS.contains(value) || value.equals("FIELD") || value.equals("NEW");
            if (!known || member.isEmpty()) {
                problems.add(where + ": " + injector + " at " + value + " " + member + " is not checked");
                return;
            }
            for (MethodModel method : methods) {
                if (!contains(method, value, member)) {
                    problems.add(where + ": " + injector + " at " + value + " " + member + " is not in "
                            + dotted(target.thisClass().asInternalName()) + "#"
                            + method.methodName().stringValue());
                }
            }
        }

        /** The handler's parameter annotations; {@code @Local} is left to the injector when {@code localsRead}. */
        private void checkParameters(MethodModel method, boolean localsRead) {
            for (List<Annotation> list : parameterAnnotations(method)) {
                for (Annotation annotation : list) {
                    String type = annotation.className().stringValue();
                    if (!(localsRead && (type.equals(LOCAL) || type.equals(SHARE)))) {
                        other(type);
                    }
                }
            }
        }

        /** A Mixin or MixinExtras annotation the check does not read; others (the mod's own, JDK's) are fine. */
        private void other(String type) {
            if (type.startsWith(MIXIN_EXTRAS)) {
                problems.add(where + ": " + simpleName(type) + " (MixinExtras) is not checked");
            } else if (type.startsWith(MIXIN_PACKAGE) && !NEUTRAL.contains(type)) {
                problems.add(where + ": " + simpleName(type) + " is not checked");
            }
        }

        /**
         * A method selector of {@code annotation} that matches no method of {@code target}. Mixin's {@code
         * TargetSelectors.validate} fails for it only when the injector's {@code require} (its own, else the
         * configuration's {@code defaultRequire}) is above 0; otherwise the injector does nothing there, on
         * MinecraftForge as well (ADR-0051 92).
         */
        private void noMethod(String what, ClassModel target, Annotation annotation) {
            int require = element(annotation, "require")
                    .filter(value -> value instanceof AnnotationValue.OfInt)
                    .map(value -> ((AnnotationValue.OfInt) value).intValue())
                    .filter(value -> value >= 0)
                    .orElse(defaultRequire);
            if (require > 0) {
                missing(what, target);
            }
        }

        private void missing(String what, ClassModel target) {
            problems.add(where + ": " + what + " is not in "
                    + dotted(target.thisClass().asInternalName()));
        }

        private Optional<ClassModel> gameClass(String internalName) {
            return typeClasses.apply(internalName).map(ClassFile.of()::parse);
        }

        private boolean hasField(ClassModel type, String name, String descriptor, boolean inherited) {
            Set<String> seen = new HashSet<>();
            for (Optional<ClassModel> current = Optional.of(type); current.isPresent(); ) {
                ClassModel model = current.get();
                if (!seen.add(model.thisClass().asInternalName())) {
                    return false;
                }
                if (model.fields().stream()
                        .anyMatch(field -> field.fieldName().equalsString(name)
                                && field.fieldType().equalsString(descriptor))) {
                    return true;
                }
                if (!inherited) {
                    return false;
                }
                current = model.superclass().flatMap(entry -> gameClass(entry.asInternalName()));
            }
            return false;
        }

        private boolean hasMethod(ClassModel type, String name, String descriptor, boolean inherited) {
            if (declares(type, name, descriptor)) {
                return true;
            }
            if (!inherited) {
                return false;
            }
            Set<String> seen = new HashSet<>();
            List<ClassModel> pending = new ArrayList<>(List.of(type));
            while (!pending.isEmpty()) {
                ClassModel model = pending.removeLast();
                if (!seen.add(model.thisClass().asInternalName())) {
                    continue;
                }
                if (declares(model, name, descriptor)) {
                    return true;
                }
                model.superclass()
                        .flatMap(entry -> gameClass(entry.asInternalName()))
                        .ifPresent(pending::add);
                model.interfaces()
                        .forEach(entry -> gameClass(entry.asInternalName()).ifPresent(pending::add));
            }
            return false;
        }
    }

    /** A local variable at an injection point: its name (null without one in the table) and descriptor. */
    private record Slot(String name, String descriptor) {
        @Override
        public String toString() {
            return (name == null ? "?" : name) + ":" + descriptor;
        }
    }

    /**
     * The code offsets an {@code @At} (a point {@link #localsReadable} reads) injects before in a method, with the
     * method's local variable table, its labels' offsets and the code's length.
     */
    private record Points(
            List<Integer> offsets, List<LocalVariable> table, Map<java.lang.classfile.Label, Integer> labels, int end) {

        /**
         * HEAD: the first instruction; TAIL: the last return; RETURN: every return; INVOKE or FIELD: each matching call
         * or field access, or the given ordinal of them, or with {@code shift = AFTER} the instruction after it;
         * JUMP: each branch, of the given opcode if there is one, or the given ordinal of them. Empty for a method
         * without code.
         */
        static Optional<Points> of(MethodModel method, Annotation at) {
            String point =
                    element(at, "value").map(ForgeOnNeoForgeMixins::string).orElse("");
            String member =
                    element(at, "target").map(ForgeOnNeoForgeMixins::string).orElse("");
            int ordinal = element(at, "ordinal")
                    .filter(value -> value instanceof AnnotationValue.OfInt)
                    .map(value -> ((AnnotationValue.OfInt) value).intValue())
                    .orElse(-1);
            int opcode = element(at, "opcode")
                    .filter(value -> value instanceof AnnotationValue.OfInt)
                    .map(value -> ((AnnotationValue.OfInt) value).intValue())
                    .orElse(-1);
            boolean after = element(at, "shift")
                    .filter(value -> value instanceof AnnotationValue.OfEnum shift
                            && shift.constantName().equalsString("AFTER"))
                    .isPresent();
            Optional<CodeAttribute> code = method.findAttribute(Attributes.code());
            if (code.isEmpty()) {
                return Optional.empty();
            }
            List<LocalVariable> table = new ArrayList<>();
            List<Integer> offsets = new ArrayList<>();
            int matched = 0;
            boolean afterMatch = false;
            // ADR-0051 110: INVOKE_ASSIGN (Mixin's AfterInvoke) points at the instruction after the call, or after the
            // store that follows it; then countdown counts the instructions left before the point (and its shift).
            boolean assigned = false;
            int countdown = -1;
            Map<java.lang.classfile.Label, Integer> labels = new java.util.HashMap<>();
            int offset = 0;
            for (CodeElement element : code.get().elementList()) {
                if (element instanceof LocalVariable local) {
                    table.add(local);
                } else if (element instanceof LabelTarget bound) {
                    labels.put(bound.label(), offset);
                } else if (element instanceof Instruction instruction) {
                    if (afterMatch) {
                        offsets.add(offset);
                        afterMatch = false;
                    }
                    if (assigned) {
                        assigned = false;
                        countdown = (instruction instanceof java.lang.classfile.instruction.StoreInstruction ? 1 : 0)
                                + (after ? 1 : 0);
                    }
                    if (countdown == 0) {
                        offsets.add(offset);
                    }
                    if (countdown >= 0) {
                        countdown--;
                    }
                    boolean here = switch (point) {
                        case "HEAD" -> offset == 0;
                        case "INVOKE", "INVOKE_ASSIGN" ->
                            instruction instanceof InvokeInstruction invoke
                                    && matches(
                                            member,
                                            invoke.owner().asInternalName(),
                                            invoke.name().stringValue(),
                                            invoke.type().stringValue())
                                    && (ordinal < 0 || matched++ == ordinal);
                        case "FIELD" ->
                            instruction instanceof FieldInstruction field
                                    && matches(
                                            member,
                                            field.owner().asInternalName(),
                                            field.name().stringValue(),
                                            ":" + field.type().stringValue())
                                    && (ordinal < 0 || matched++ == ordinal);
                        case "JUMP" ->
                            instruction instanceof BranchInstruction branch
                                    && (opcode < 0 || branch.opcode().bytecode() == opcode)
                                    && (ordinal < 0 || matched++ == ordinal);
                        default -> instruction instanceof ReturnInstruction;
                    };
                    if (here && point.equals("INVOKE_ASSIGN")) {
                        assigned = true;
                    } else if (here && after && (point.equals("INVOKE") || point.equals("FIELD"))) {
                        afterMatch = true;
                    } else if (here) {
                        offsets.add(offset);
                    }
                    offset += instruction.sizeInBytes();
                }
            }
            if (point.equals("TAIL") && !offsets.isEmpty()) {
                offsets = List.of(offsets.getLast());
            }
            int by = shiftBy(at);
            if (by != 0) {
                offsets = shifted(code.get().elementList(), offsets, by);
            }
            return Optional.of(new Points(List.copyOf(offsets), List.copyOf(table), labels, offset));
        }

        /**
         * ADR-0051 M4: {@code offsets} moved by {@code by} nodes, as Mixin's {@code InjectionPoint.Shift} moves along
         * ASM's instruction list. That list holds labels, line numbers and frames too, so the move is read only when
         * every node passed and landed on is an instruction; empty when one is not, or the method ends first.
         */
        private static List<Integer> shifted(List<CodeElement> elements, List<Integer> offsets, int by) {
            List<Integer> nodes = new ArrayList<>();
            int offset = 0;
            for (CodeElement element : elements) {
                if (element instanceof Instruction instruction) {
                    nodes.add(offset);
                    offset += instruction.sizeInBytes();
                } else if (element instanceof LabelTarget
                        || element instanceof java.lang.classfile.instruction.LineNumber) {
                    nodes.add(-1);
                }
            }
            List<Integer> moved = new ArrayList<>();
            for (int from : offsets) {
                int at = nodes.indexOf(from);
                int step = Integer.signum(by);
                for (int left = Math.abs(by); left > 0; left--) {
                    at += step;
                    if (at < 0 || at >= nodes.size() || nodes.get(at) < 0) {
                        return List.of();
                    }
                }
                moved.add(nodes.get(at));
            }
            return List.copyOf(moved);
        }

        /**
         * The locals by slot at {@code position}: {@code this} and the arguments, then (unless {@code argsOnly}) each
         * entry of the table in scope there; the second slot of a {@code long} or {@code double} is null.
         */
        Slot[] frame(ClassModel owner, MethodModel method, int position, boolean argsOnly) {
            java.util.TreeMap<Integer, Slot> slots = new java.util.TreeMap<>();
            int slot = 0;
            if (!method.flags().has(java.lang.reflect.AccessFlag.STATIC)) {
                slots.put(slot++, new Slot(null, owner.thisClass().asSymbol().descriptorString()));
            }
            for (ClassDesc parameter : method.methodTypeSymbol().parameterList()) {
                slots.put(slot, new Slot(null, parameter.descriptorString()));
                slot += wide(parameter.descriptorString()) ? 2 : 1;
            }
            int arguments = slot;
            for (LocalVariable local : table) {
                int start = labels.getOrDefault(local.startScope(), -1);
                int stop = labels.getOrDefault(local.endScope(), end);
                if (start <= position && position < stop && (!argsOnly || local.slot() < arguments)) {
                    slots.put(
                            local.slot(),
                            new Slot(
                                    local.name().stringValue(),
                                    local.typeSymbol().descriptorString()));
                }
            }
            Slot[] frame = new Slot[slots.isEmpty() ? 0 : slots.lastKey() + 1];
            slots.forEach((index, value) -> frame[index] = value);
            for (int index = 0; index < frame.length; index++) {
                if (frame[index] != null && wide(frame[index].descriptor()) && index + 1 < frame.length) {
                    frame[index + 1] = null;
                }
            }
            return frame;
        }

        private static boolean wide(String descriptor) {
            return descriptor.equals("J") || descriptor.equals("D");
        }
    }

    /**
     * What a {@code @Local} or {@code @ModifyVariable} selects (ADR-0051 56), as Mixin's {@code
     * LocalVariableDiscriminator}: {@code ordinal} among the locals of {@code type}, slot {@code index}, or one of {@code
     * names}; with none of these (implicit), the only local of {@code type}. {@code argsOnly} looks at the arguments only.
     */
    private record LocalSelector(
            String injector, String type, int ordinal, int index, Set<String> names, boolean argsOnly) {

        /** The selector, or empty when the annotation has an element besides the selector's and {@code others}. */
        static Optional<LocalSelector> parse(String injector, Annotation annotation, String type, Set<String> others) {
            int ordinal = -1;
            int index = -1;
            Set<String> names = new java.util.LinkedHashSet<>();
            boolean argsOnly = false;
            for (AnnotationElement element : annotation.elements()) {
                String name = element.name().stringValue();
                AnnotationValue value = element.value();
                if (others.contains(name) || name.equals("remap")) {
                    continue;
                }
                switch (name) {
                    case "ordinal" -> {
                        if (!(value instanceof AnnotationValue.OfInt number)) {
                            return Optional.empty();
                        }
                        ordinal = number.intValue();
                    }
                    case "index" -> {
                        if (!(value instanceof AnnotationValue.OfInt number)) {
                            return Optional.empty();
                        }
                        index = number.intValue();
                    }
                    case "name" -> names.addAll(strings(Optional.of(value)));
                    case "argsOnly" -> {
                        if (!(value instanceof AnnotationValue.OfBoolean flag)) {
                            return Optional.empty();
                        }
                        argsOnly = flag.booleanValue();
                    }
                    default -> {
                        return Optional.empty();
                    }
                }
            }
            return Optional.of(new LocalSelector(injector, type, ordinal, index, Set.copyOf(names), argsOnly));
        }

        boolean implicit(int base) {
            return ordinal < 0 && index < base && names.isEmpty();
        }

        /** The slot Mixin's {@code findLocal} returns in {@code frame}, from {@code base} on; -1 for none. */
        int find(Slot[] frame, int base) {
            if (implicit(base)) {
                int found = -1;
                int count = 0;
                for (int slot = base; slot < frame.length; slot++) {
                    if (frame[slot] != null && frame[slot].descriptor().equals(type)) {
                        count++;
                        found = slot;
                    }
                }
                return count == 1 ? found : -1;
            }
            for (int slot = base; slot < frame.length; slot++) {
                if (frame[slot] == null || !frame[slot].descriptor().equals(type)) {
                    continue;
                }
                if (ordinal > -1) {
                    if (ordinal == ordinalOf(frame, slot)) {
                        return slot;
                    }
                    continue;
                }
                if (index >= base) {
                    if (index == slot) {
                        return slot;
                    }
                    continue;
                }
                if (names.contains(frame[slot].name())) {
                    return slot;
                }
            }
            return -1;
        }

        /** How many locals of {@code type} {@code frame} has from {@code base} on. */
        int count(Slot[] frame, int base) {
            int count = 0;
            for (int slot = base; slot < frame.length; slot++) {
                if (frame[slot] != null && frame[slot].descriptor().equals(type)) {
                    count++;
                }
            }
            return count;
        }

        /** The local's place among those of its type, counted from slot 0, as Mixin's {@code initOrdinals}. */
        private static int ordinalOf(Slot[] frame, int slot) {
            int ordinal = -1;
            for (int index = 0; index <= slot; index++) {
                if (frame[index] != null && frame[index].descriptor().equals(frame[slot].descriptor())) {
                    ordinal++;
                }
            }
            return ordinal;
        }

        @Override
        public String toString() {
            List<String> parts = new ArrayList<>();
            if (ordinal > -1) {
                parts.add("ordinal " + ordinal);
            }
            if (index > -1) {
                parts.add("index " + index);
            }
            if (!names.isEmpty()) {
                parts.add("name " + new java.util.TreeSet<>(names));
            }
            if (parts.isEmpty()) {
                parts.add("implicit");
            }
            if (argsOnly) {
                parts.add("argsOnly");
            }
            return injector + " " + type + " (" + String.join(", ", parts) + ")";
        }
    }

    /** {@code at} as the problems name it: the point, and its call or field (with " (after)" when shifted). */
    private static String pointText(Annotation at) {
        String point = element(at, "value").map(ForgeOnNeoForgeMixins::string).orElse("");
        String member = element(at, "target").map(ForgeOnNeoForgeMixins::string).orElse("");
        boolean after = element(at, "shift")
                .filter(value -> value instanceof AnnotationValue.OfEnum shift
                        && shift.constantName().equalsString("AFTER"))
                .isPresent();
        return point + (member.isEmpty() ? "" : " " + member + (after ? " (after)" : ""));
    }

    /** The slots {@code this} and the method's arguments take. */
    private static int argumentSlots(MethodModel method) {
        int slots = method.flags().has(java.lang.reflect.AccessFlag.STATIC) ? 0 : 1;
        for (ClassDesc parameter : method.methodTypeSymbol().parameterList()) {
            slots += parameter.descriptorString().equals("J")
                            || parameter.descriptorString().equals("D")
                    ? 2
                    : 1;
        }
        return slots;
    }

    /** A method's parameter annotations, visible and invisible, by parameter. */
    private static List<List<Annotation>> parameterAnnotations(MethodModel method) {
        List<List<Annotation>> parameters = new ArrayList<>();
        method.findAttribute(Attributes.runtimeInvisibleParameterAnnotations())
                .ifPresent(attribute ->
                        attribute.parameterAnnotations().forEach(list -> parameters.add(new ArrayList<>(list))));
        method.findAttribute(Attributes.runtimeVisibleParameterAnnotations()).ifPresent(attribute -> {
            List<List<Annotation>> visible = attribute.parameterAnnotations();
            for (int i = 0; i < visible.size(); i++) {
                if (i < parameters.size()) {
                    parameters.get(i).addAll(visible.get(i));
                } else {
                    parameters.add(new ArrayList<>(visible.get(i)));
                }
            }
        });
        return parameters;
    }

    /** One {@code @Constant} with a typed value: an {@code int}, {@code float}, {@code long}, {@code double} or string. */
    private record Constant(java.lang.constant.ConstantDesc value, ClassDesc type) {

        /** The constant, or empty for what the check does not read (other elements, or not exactly one value). */
        static Optional<Constant> parse(Annotation constant) {
            Constant found = null;
            for (AnnotationElement element : constant.elements()) {
                AnnotationValue value = element.value();
                if (element.name().equalsString("log")) {
                    // Logging changes nothing the injection does.
                    continue;
                }
                Constant next = switch (element.name().stringValue()) {
                    case "intValue" ->
                        value instanceof AnnotationValue.OfInt v
                                ? new Constant(v.intValue(), java.lang.constant.ConstantDescs.CD_int)
                                : null;
                    case "floatValue" ->
                        value instanceof AnnotationValue.OfFloat v
                                ? new Constant(v.floatValue(), java.lang.constant.ConstantDescs.CD_float)
                                : null;
                    case "longValue" ->
                        value instanceof AnnotationValue.OfLong v
                                ? new Constant(v.longValue(), java.lang.constant.ConstantDescs.CD_long)
                                : null;
                    case "doubleValue" ->
                        value instanceof AnnotationValue.OfDouble v
                                ? new Constant(v.doubleValue(), java.lang.constant.ConstantDescs.CD_double)
                                : null;
                    case "stringValue" ->
                        value instanceof AnnotationValue.OfString v
                                ? new Constant(v.stringValue(), java.lang.constant.ConstantDescs.CD_String)
                                : null;
                    default -> null;
                };
                if (next == null || found != null) {
                    return Optional.empty();
                }
                found = next;
            }
            return Optional.ofNullable(found);
        }

        /**
         * Whether {@code handler} takes this constant's type, then none or the leading parameters of {@code target}, and
         * returns the constant's type.
         */
        boolean handledBy(MethodTypeDesc handler, MethodTypeDesc target) {
            if (handler.parameterCount() == 0
                    || !handler.parameterType(0).equals(type)
                    || !handler.returnType().equals(type)
                    || handler.parameterCount() - 1 > target.parameterCount()) {
                return false;
            }
            for (int i = 1; i < handler.parameterCount(); i++) {
                if (!handler.parameterType(i).equals(target.parameterType(i - 1))) {
                    return false;
                }
            }
            return true;
        }

        /** How many times {@code method}'s code loads this constant ({@code ldc}, {@code fconst_1}, {@code bipush}...). */
        int count(MethodModel method) {
            Optional<CodeAttribute> code = method.findAttribute(Attributes.code());
            if (code.isEmpty()) {
                return 0;
            }
            int count = 0;
            for (CodeElement element : code.get().elementList()) {
                if (element instanceof java.lang.classfile.instruction.ConstantInstruction load
                        && value.equals(load.constantValue())) {
                    count++;
                }
            }
            return count;
        }
    }

    /**
     * A call or a field an {@code @At} names in full ({@code Lowner;name(arguments)return} or {@code Lowner;name:type}):
     * {@code call} is the call's type, {@code field} the field's, the other null.
     */
    private record Access(ClassDesc owner, String name, MethodTypeDesc call, ClassDesc field) {

        /**
         * The constructor a {@code NEW} point names as {@code (arguments)Lowner;} (ADR-0051 91): its {@code <init>}
         * call, found where the object is constructed; empty for any other form.
         */
        static Optional<Access> parseNew(String written) {
            String target = written.strip();
            int close = target.indexOf(')');
            if (!target.startsWith("(") || close < 0 || !target.endsWith(";")) {
                return Optional.empty();
            }
            try {
                MethodTypeDesc constructor = MethodTypeDesc.ofDescriptor(target);
                if (constructor.returnType().isPrimitive()
                        || constructor.returnType().isArray()) {
                    return Optional.empty();
                }
                return Optional.of(new Access(
                        constructor.returnType(),
                        "<init>",
                        MethodTypeDesc.of(java.lang.constant.ConstantDescs.CD_void, constructor.parameterArray()),
                        null));
            } catch (IllegalArgumentException e) {
                return Optional.empty();
            }
        }

        /**
         * ADR-0051 110: the new objects of a class, written {@code Lowner;} (Mixin's {@code BeforeNew} without a
         * constructor); empty for anything else, such as an array.
         */
        static Optional<Access> parseNewClass(String written) {
            String target = written.strip();
            if (!target.startsWith("L") || !target.endsWith(";") || target.indexOf('(') >= 0) {
                return Optional.empty();
            }
            try {
                return Optional.of(new Access(ClassDesc.ofDescriptor(target), "<init>", null, null));
            } catch (IllegalArgumentException e) {
                return Optional.empty();
            }
        }

        /** Whether this is a constructor ({@link #parseNew}). */
        boolean constructs() {
            return name.equals("<init>");
        }

        /** The call or field, or empty when {@code target} lacks the owner or the descriptor. */
        static Optional<Access> parse(String written) {
            String target = MixinMemberNotation.canonical(written);
            int end = target.indexOf(';');
            if (!target.startsWith("L") || end < 0) {
                return Optional.empty();
            }
            String rest = target.substring(end + 1);
            int parenthesis = rest.indexOf('(');
            int colon = rest.indexOf(':');
            try {
                ClassDesc owner = ClassDesc.ofDescriptor(target.substring(0, end + 1));
                if (parenthesis > 0 && colon < 0) {
                    return Optional.of(new Access(
                            owner,
                            rest.substring(0, parenthesis),
                            MethodTypeDesc.ofDescriptor(rest.substring(parenthesis)),
                            null));
                }
                if (colon > 0 && parenthesis < 0) {
                    return Optional.of(new Access(
                            owner, rest.substring(0, colon), null, ClassDesc.ofDescriptor(rest.substring(colon + 1))));
                }
            } catch (IllegalArgumentException e) {
                return Optional.empty();
            }
            return Optional.empty();
        }

        /** The instructions of {@code method} that make this call or access this field (read or write), in order. */
        List<Instruction> in(MethodModel method) {
            List<Instruction> found = new ArrayList<>();
            method.findAttribute(Attributes.code()).ifPresent(code -> {
                for (CodeElement element : code.elementList()) {
                    boolean here = call != null
                            ? element instanceof InvokeInstruction invoke
                                    && invoke.owner().asSymbol().equals(owner)
                                    && invoke.name().equalsString(name)
                                    && invoke.typeSymbol().equals(call)
                            : element instanceof FieldInstruction access
                                    && access.owner().asSymbol().equals(owner)
                                    && access.name().equalsString(name)
                                    && access.typeSymbol().equals(field);
                    if (here) {
                        found.add((Instruction) element);
                    }
                }
            });
            return found;
        }

        /** The type of the value this call returns or this field holds. */
        ClassDesc valueType() {
            return call != null ? call.returnType() : field;
        }

        /** Whether {@code instruction} (one of {@link #in}) leaves a value: a call that is not void, a field read. */
        boolean hasValue(Instruction instruction) {
            if (call != null) {
                return !call.returnType().equals(java.lang.constant.ConstantDescs.CD_void);
            }
            return instruction.opcode() == java.lang.classfile.Opcode.GETFIELD
                    || instruction.opcode() == java.lang.classfile.Opcode.GETSTATIC;
        }
    }

    /**
     * A {@code method} selector: an optional owner, a name, and an optional descriptor; or (ADR-0051 59, for {@code
     * @WrapOperation} and {@code @ModifyExpressionValue} only) a name pattern.
     */
    private record Selector(String name, String descriptor, java.util.regex.Pattern pattern, boolean every) {

        Selector(String name, String descriptor) {
            this(name, descriptor, null, false);
        }

        /**
         * ADR-0051 169: a name followed by {@code *}, which {@code MemberInfo.parse} reads as {@code Quantifier.ANY}:
         * every method of exactly that name. Empty for any other selector.
         */
        static Optional<Selector> everyNamed(String selector) {
            if (!selector.endsWith("*") || selector.contains("(")) {
                return Optional.empty();
            }
            return parse(selector.substring(0, selector.length() - 1))
                    .filter(parsed -> !parsed.name().isEmpty())
                    .map(parsed -> new Selector(parsed.name(), null, null, true));
        }

        /**
         * A selector that is one name pattern, {@code /regex/} (no {@code owner=}, {@code name=} or {@code desc=} key,
         * no other {@code /}), which Mixin's {@code MemberMatcher} matches against the method's name with {@code
         * Matcher.find}; empty otherwise or when the expression does not compile.
         */
        static Optional<Selector> namePattern(String selector) {
            if (selector.length() < 2
                    || !selector.startsWith("/")
                    || !selector.endsWith("/")
                    || selector.substring(1, selector.length() - 1).contains("/")) {
                return Optional.empty();
            }
            try {
                return Optional.of(new Selector(
                        selector,
                        null,
                        java.util.regex.Pattern.compile(selector.substring(1, selector.length() - 1)),
                        false));
            } catch (java.util.regex.PatternSyntaxException e) {
                return Optional.empty();
            }
        }

        /** The selector, or empty for what the check does not read (patterns, regular expressions, quantifiers). */
        static Optional<Selector> parse(String selector) {
            String text = selector;
            if (text.isEmpty() || text.contains("*") || text.startsWith("/") || text.contains("{")) {
                return Optional.empty();
            }
            if (text.startsWith("L") && text.indexOf(';') > 0 && text.indexOf(';') < text.indexOf('(')) {
                text = text.substring(text.indexOf(';') + 1);
            }
            int parenthesis = text.indexOf('(');
            return parenthesis < 0
                    ? Optional.of(new Selector(text, null))
                    : Optional.of(new Selector(text.substring(0, parenthesis), text.substring(parenthesis)));
        }

        /**
         * The methods of {@code target} the selector picks. ADR-0051 132: without a quantifier Mixin's {@code
         * MemberInfo.configure(SELECT_MEMBER)} takes {@code Quantifier.SINGLE}, and {@code
         * TargetSelectors.findRootTargets} stops at that many matches, so a name (with or without a descriptor) picks
         * only the first such method in the class's order, as on MinecraftForge. A name pattern keeps every match.
         */
        List<MethodModel> in(ClassModel target) {
            return target.methods().stream()
                    .filter(method -> pattern != null
                            ? pattern.matcher(method.methodName().stringValue()).find()
                            : method.methodName().equalsString(name)
                                    && (descriptor == null
                                            || method.methodType().equalsString(descriptor)))
                    .limit(pattern != null || every ? Long.MAX_VALUE : 1)
                    .toList();
        }
    }

    /** Whether {@code method}'s code has the call, field access or object creation {@code target} names. */
    private static boolean contains(MethodModel method, String point, String target) {
        Optional<CodeAttribute> code = method.findAttribute(Attributes.code());
        if (code.isEmpty()) {
            return false;
        }
        for (CodeElement element : code.get().elementList()) {
            if (CALL_POINTS.contains(point) && element instanceof InvokeInstruction invoke) {
                if (matches(
                        target,
                        invoke.owner().asInternalName(),
                        invoke.name().stringValue(),
                        invoke.type().stringValue())) {
                    return true;
                }
            } else if (point.equals("FIELD") && element instanceof FieldInstruction field) {
                if (matches(
                        target,
                        field.owner().asInternalName(),
                        field.name().stringValue(),
                        ":" + field.type().stringValue())) {
                    return true;
                }
            } else if (point.equals("NEW") && element instanceof NewObjectInstruction creation) {
                String type = creation.className().asInternalName();
                String wanted = target.startsWith("L") && target.endsWith(";")
                        ? target.substring(1, target.length() - 1)
                        : target.replace('.', '/');
                if (type.equals(wanted)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Whether {@code target} ({@code Lowner;name(desc)ret} or {@code Lowner;name:desc}; owner and descriptor optional)
     * names {@code owner.name} with {@code descriptor} (a method's, or {@code :} and a field's).
     */
    private static boolean matches(String target, String owner, String name, String descriptor) {
        String rest = MixinMemberNotation.canonical(target);
        if (rest.startsWith("L") && rest.indexOf(';') > 0) {
            int end = rest.indexOf(';');
            if (!rest.substring(1, end).equals(owner)) {
                return false;
            }
            rest = rest.substring(end + 1);
        }
        int split = indexOfDescriptor(rest);
        String wantedName = split < 0 ? rest : rest.substring(0, split);
        return wantedName.equals(name) && (split < 0 || rest.substring(split).equals(descriptor));
    }

    private static int indexOfDescriptor(String text) {
        int parenthesis = text.indexOf('(');
        int colon = text.indexOf(':');
        if (parenthesis < 0) {
            return colon;
        }
        return colon < 0 ? parenthesis : Math.min(parenthesis, colon);
    }

    private static boolean declares(ClassModel type, String name, String descriptor) {
        return type.methods().stream()
                .anyMatch(method -> method.methodName().equalsString(name)
                        && method.methodType().equalsString(descriptor));
    }

    /**
     * The member names an accessor or invoker {@code method} may mean: its annotation's {@code value}, or the method
     * name without its first matching prefix, as Mixin infers it (lower-cased first letter, or as is when the rest is in
     * capitals, such as a constant's name).
     */
    private static List<String> memberNames(Annotation annotation, String method, List<String> prefixes) {
        Optional<String> value = element(annotation, "value").map(ForgeOnNeoForgeMixins::string);
        if (value.isPresent() && !value.get().isEmpty()) {
            return List.of(value.get());
        }
        for (String prefix : prefixes) {
            if (method.startsWith(prefix) && method.length() > prefix.length()) {
                String rest = method.substring(prefix.length());
                String lower = Character.toLowerCase(rest.charAt(0)) + rest.substring(1);
                return rest.equals(rest.toUpperCase(Locale.ROOT)) ? List.of(rest, lower) : List.of(lower, rest);
            }
        }
        return List.of(method);
    }

    /** The internal names of {@code @Mixin}'s {@code value} classes and {@code targets} strings. */
    private static List<String> targets(Annotation mixin) {
        List<String> targets = new ArrayList<>();
        element(mixin, "value")
                .ifPresent(value -> values(value).forEach(element -> {
                    if (element instanceof AnnotationValue.OfClass type) {
                        ClassDesc desc = ClassDesc.ofDescriptor(type.className().stringValue());
                        targets.add(desc.descriptorString()
                                .substring(1, desc.descriptorString().length() - 1));
                    }
                }));
        strings(element(mixin, "targets")).forEach(target -> targets.add(target.replace('.', '/')));
        return targets;
    }

    private static List<String> configNames(Manifest manifest) {
        String value = manifest == null ? null : manifest.getMainAttributes().getValue("MixinConfigs");
        if (value == null) {
            return List.of();
        }
        List<String> names = new ArrayList<>();
        for (String name : value.split(",")) {
            if (!name.isBlank()) {
                names.add(name.trim());
            }
        }
        return names;
    }

    private static Optional<byte[]> read(JarFile file, String name) throws IOException {
        ZipEntry entry = file.getEntry(name);
        if (entry == null) {
            return Optional.empty();
        }
        try (InputStream input = file.getInputStream(entry)) {
            return Optional.of(input.readAllBytes());
        }
    }

    private static List<String> names(JsonElement list) {
        List<String> names = new ArrayList<>();
        if (list instanceof JsonArray array) {
            array.forEach(element -> names.add(text(element)));
        }
        return names;
    }

    private static String text(JsonElement element) {
        return element.isJsonPrimitive() ? element.getAsString() : element.toString();
    }

    private static List<Annotation> annotations(List<? extends java.lang.classfile.Attribute<?>> attributes) {
        List<Annotation> annotations = new ArrayList<>();
        for (java.lang.classfile.Attribute<?> attribute : attributes) {
            if (attribute instanceof java.lang.classfile.attribute.RuntimeInvisibleAnnotationsAttribute invisible) {
                annotations.addAll(invisible.annotations());
            } else if (attribute instanceof java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute visible) {
                annotations.addAll(visible.annotations());
            }
        }
        return annotations;
    }

    private static Optional<Annotation> find(List<Annotation> annotations, String type) {
        return annotations.stream()
                .filter(annotation -> annotation.className().equalsString(type))
                .findFirst();
    }

    private static Optional<AnnotationValue> element(Annotation annotation, String name) {
        return annotation.elements().stream()
                .filter(element -> element.name().equalsString(name))
                .map(AnnotationElement::value)
                .findFirst();
    }

    private static List<AnnotationValue> values(AnnotationValue value) {
        return value instanceof AnnotationValue.OfArray array ? array.values() : List.of(value);
    }

    private static List<Annotation> nestedAnnotations(Optional<AnnotationValue> value) {
        List<Annotation> annotations = new ArrayList<>();
        value.ifPresent(present -> values(present).forEach(element -> {
            if (element instanceof AnnotationValue.OfAnnotation nested) {
                annotations.add(nested.annotation());
            }
        }));
        return annotations;
    }

    private static List<String> strings(Optional<AnnotationValue> value) {
        List<String> strings = new ArrayList<>();
        value.ifPresent(present -> values(present).forEach(element -> strings.add(string(element))));
        return strings;
    }

    private static String string(AnnotationValue value) {
        return value instanceof AnnotationValue.OfString text ? text.stringValue() : value.toString();
    }

    private static String simpleName(String descriptor) {
        String name = descriptor.substring(descriptor.lastIndexOf('/') + 1, descriptor.length() - 1);
        return "@" + name;
    }

    private static String dotted(String internalName) {
        return internalName.replace('/', '.');
    }
}
