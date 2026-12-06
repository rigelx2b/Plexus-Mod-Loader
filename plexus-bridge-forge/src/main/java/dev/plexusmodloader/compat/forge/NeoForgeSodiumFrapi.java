package dev.plexusmodloader.compat.forge;

import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.compat.bridge.BridgeLaunchContext;
import dev.plexusmodloader.internal.transform.InvokeHookBeforeReturn;
import dev.plexusmodloader.internal.transform.MethodTarget;
import dev.plexusmodloader.internal.transform.TransformFailurePolicy;
import dev.plexusmodloader.internal.transform.TransformRuleDefinition;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.tomlj.Toml;
import org.tomlj.TomlArray;
import org.tomlj.TomlParseResult;
import org.tomlj.TomlTable;

/**
 * Sodium for NeoForge as the FRAPI renderer (Fabric API's {@code fabric-renderer-api-v1}) when Plexus Mod Loader runs
 * Fabric API's host modules beside NeoForge (ADR-0025, "NeoForge용 Sodium의 FRAPI"). Three changes make Sodium the one
 * renderer, and they go together: with only some of them, the game would have no FRAPI renderer or two.
 *
 * <ol>
 *   <li>Sodium's {@code [[mixins]]} entry for {@code sodium-frapi.mixins.json} requires {@code fabric_renderer_api_v1},
 *       FML's form of the ID; FML's check ({@code FmlSharedMixin}) accepts it as {@code fabric-renderer-api-v1}
 *       ({@link ForeignModIndex#withRequiredModAlias}).
 *   <li>Indigo registers itself unless a mod's metadata has {@code fabric-renderer-api-v1:contains_renderer}, which
 *       Sodium declares in {@code [modproperties.sodium]}; Sodium's entry in Fabric's mod list carries that custom value
 *       ({@link #withRendererValue}).
 *   <li>Sodium's {@code NeoForgeRuntimeInformation.isModInLoadingList(id)} answers {@code LoadingModList.getModFileById(
 *       id.replace('-', '_')) != null} only, so its FRAPI registrar and model emitter stay off. The rule {@link #RULE_ID}
 *       passes that answer through {@link #isModInLoadingList}, which asks the mods Plexus Mod Loader runs when FML
 *       says no. {@code LoadingModList} itself and every other mod's query stay FML's.
 * </ol>
 *
 * <p>One check before the launch ({@link #check}, then {@link Check#decide}) turns all three on or all three off. It
 * reads Sodium's own jar: its {@code neoforge.mods.toml} and the bytecode of {@code isModInLoadingList}, which must be
 * exactly the code checked with {@code javap} against Sodium 0.9.2 (26.2) and 0.9.3-beta.1 (26.3). Then the planner must
 * have accepted the rule. When any part is missing, the launch logs {@code PLEXUS-COMPAT-232} with the reason and runs as
 * before: Sodium without FRAPI, Indigo as the FRAPI renderer.
 *
 * <p>Thread: {@link #check} and {@link Check#decide} on the launching thread; {@link #isModInLoadingList} on any thread.
 */
public final class NeoForgeSodiumFrapi {

    /** The rule that lets Sodium's {@code isModInLoadingList} see the mods Plexus Mod Loader runs. */
    public static final String RULE_ID = "plexus:neoforge_sodium_frapi";

    /** Sodium's FRAPI is off although Sodium and Fabric API's renderer API are both in the launch. */
    static final String CODE = "PLEXUS-COMPAT-232";

    static final String SODIUM = "sodium";
    static final String FRAPI = "fabric-renderer-api-v1";
    static final String FRAPI_REQUIRED = "fabric_renderer_api_v1";
    static final String FRAPI_CONFIG = "sodium-frapi.mixins.json";
    static final String CONTAINS_RENDERER = "fabric-renderer-api-v1:contains_renderer";
    static final String RUNTIME_INFORMATION = "net/caffeinemc/mods/sodium/neoforge/NeoForgeRuntimeInformation";
    static final String IS_MOD_IN_LOADING_LIST = "isModInLoadingList";
    static final String DESCRIPTOR = "(Ljava/lang/String;)Z";

    /** The Minecraft versions whose Sodium release the check was written against. */
    static final Set<String> GAME_VERSIONS = Set.of("26.2", "26.3");

    /** {@code isModInLoadingList}'s code in Sodium 0.9.2 and 0.9.3-beta.1, as {@link #instructions} writes it. */
    static final List<String> EXPECTED_CODE = List.of(
            "INVOKESTATIC net/neoforged/fml/loading/FMLLoader.getCurrent()Lnet/neoforged/fml/loading/FMLLoader;",
            "INVOKEVIRTUAL net/neoforged/fml/loading/FMLLoader.getLoadingModList()"
                    + "Lnet/neoforged/fml/loading/LoadingModList;",
            "ALOAD 1",
            "BIPUSH 45",
            "BIPUSH 95",
            "INVOKEVIRTUAL java/lang/String.replace(CC)Ljava/lang/String;",
            "INVOKEVIRTUAL net/neoforged/fml/loading/LoadingModList.getModFileById(Ljava/lang/String;)"
                    + "Lnet/neoforged/fml/loading/moddiscovery/ModFileInfo;",
            "IFNULL",
            "ICONST_1",
            "GOTO",
            "ICONST_0",
            "IRETURN");

    private static final String JARJAR = "META-INF/jarjar/";
    private static final String MODS_TOML = "META-INF/neoforge.mods.toml";

    private static volatile ForeignModIndex mods = ForeignModIndex.EMPTY;
    private static volatile Consumer<String> log = message -> {};
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();

    private NeoForgeSodiumFrapi() {}

    /**
     * The first half of the check, before the transformation plan: whether this launch could turn Sodium's FRAPI on.
     *
     * @param hostMods the mods NeoForge runs
     * @param otherMods the mods Plexus Mod Loader runs beside it
     * @param extracted the directory to extract Sodium's nested jar to, for the planner
     */
    static Check check(
            String gameVersion,
            GameSide side,
            boolean sharedMixin,
            List<BridgeLaunchContext.LoadedMod> hostMods,
            ForeignModIndex otherMods,
            Path extracted) {
        Optional<BridgeLaunchContext.LoadedMod> sodium =
                hostMods.stream().filter(mod -> mod.modId().equals(SODIUM)).findFirst();
        if (side != GameSide.CLIENT
                || !sharedMixin
                || sodium.isEmpty()
                || otherMods.find(FRAPI).isEmpty()) {
            return Check.NONE; // nothing to turn on: no message, as before
        }
        if (!GAME_VERSIONS.contains(gameVersion)) {
            return Check.off("Plexus Mod Loader checked Sodium's code for Minecraft "
                    + String.join(" and ", GAME_VERSIONS.stream().sorted().toList()) + " only, not " + gameVersion);
        }
        Path jar = sodium.get().jar();
        try {
            Optional<Path> classJar = jarWithClass(jar, extracted);
            if (classJar.isEmpty()) {
                return Check.off(jar.getFileName() + " has no " + RUNTIME_INFORMATION.replace('/', '.'));
            }
            try (JarFile file = new JarFile(classJar.get().toFile())) {
                Optional<String> metadata = metadataProblem(read(file, MODS_TOML));
                if (metadata.isPresent()) {
                    return Check.off(metadata.get());
                }
                byte[] classFile = read(file, RUNTIME_INFORMATION + ".class");
                List<String> code = instructions(classFile, IS_MOD_IN_LOADING_LIST, DESCRIPTOR);
                if (!code.equals(EXPECTED_CODE)) {
                    return Check.off(RUNTIME_INFORMATION.replace('/', '.') + "." + IS_MOD_IN_LOADING_LIST + DESCRIPTOR
                            + " is not the code Plexus Mod Loader checked (" + String.join("; ", code) + ")");
                }
            }
            return new Check(classJar, "");
        } catch (IOException | RuntimeException e) {
            return Check.off("Sodium's jar " + jar.getFileName() + " could not be read: " + e);
        }
    }

    /**
     * What a {@code neoforge.mods.toml} lacks for the three changes: the {@code [[mixins]]} entry for {@link
     * #FRAPI_CONFIG} that requires {@link #FRAPI_REQUIRED}, and {@link #CONTAINS_RENDERER} set to {@code true} in
     * {@code [modproperties.sodium]}. Empty when it has both.
     */
    static Optional<String> metadataProblem(byte[] modsToml) {
        if (modsToml == null) {
            return Optional.of("Sodium's jar has no " + MODS_TOML);
        }
        TomlParseResult toml = Toml.parse(new String(modsToml, StandardCharsets.UTF_8));
        if (toml.hasErrors()) {
            return Optional.of("Sodium's " + MODS_TOML + " does not parse: "
                    + toml.errors().getFirst());
        }
        boolean frapiMixins = false;
        TomlArray mixins = toml.getArray("mixins");
        for (int i = 0; mixins != null && i < mixins.size(); i++) {
            if (mixins.get(i) instanceof TomlTable entry
                    && FRAPI_CONFIG.equals(entry.getString("config"))
                    && entry.getArray("requiredMods") instanceof TomlArray required
                    && required.toList().equals(List.of(FRAPI_REQUIRED))) {
                frapiMixins = true;
            }
        }
        if (!frapiMixins) {
            return Optional.of("Sodium's " + MODS_TOML + " has no [[mixins]] entry for " + FRAPI_CONFIG
                    + " with requiredMods = [\"" + FRAPI_REQUIRED + "\"]");
        }
        TomlTable properties = toml.getTable(List.of("modproperties", SODIUM));
        if (properties == null || !Boolean.TRUE.equals(properties.get(List.of(CONTAINS_RENDERER)))) {
            return Optional.of("Sodium's " + MODS_TOML + " does not set \"" + CONTAINS_RENDERER
                    + "\" = true in [modproperties.sodium]");
        }
        return Optional.empty();
    }

    /**
     * The jar that has {@link #RUNTIME_INFORMATION}: {@code jar} itself, or a jar nested in its {@code META-INF/jarjar/}
     * (Sodium's outer jar holds the mod's classes in one), extracted to {@code extracted} so the planner can read it.
     */
    static Optional<Path> jarWithClass(Path jar, Path extracted) throws IOException {
        String classFile = RUNTIME_INFORMATION + ".class";
        try (JarFile file = new JarFile(jar.toFile())) {
            if (file.getEntry(classFile) != null) {
                return Optional.of(jar);
            }
            List<? extends ZipEntry> nested = file.stream()
                    .filter(entry -> entry.getName().startsWith(JARJAR)
                            && entry.getName().endsWith(".jar"))
                    .toList();
            for (ZipEntry entry : nested) {
                Path target = extracted.resolve(
                        entry.getName().substring(JARJAR.length()).replace('/', '_'));
                if (!Files.isRegularFile(target) || Files.size(target) != entry.getSize()) {
                    Files.createDirectories(extracted);
                    Path partial = Files.createTempFile(extracted, "nested", ".part");
                    try (InputStream input = file.getInputStream(entry)) {
                        Files.copy(input, partial, StandardCopyOption.REPLACE_EXISTING);
                        Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING);
                    } finally {
                        Files.deleteIfExists(partial);
                    }
                }
                try (JarFile inner = new JarFile(target.toFile())) {
                    if (inner.getEntry(classFile) != null) {
                        return Optional.of(target);
                    }
                }
            }
        }
        return Optional.empty();
    }

    /**
     * The instructions of method {@code name}{@code descriptor} in {@code classFile}, one line each: the opcode, and
     * for calls the owner, name and descriptor, for local loads the slot, for pushes the value. Jumps show the opcode
     * only. Labels, line numbers and frames are left out. Empty when the class has no such method or the method is not
     * public and not static.
     */
    static List<String> instructions(byte[] classFile, String name, String descriptor) {
        List<String> code = new ArrayList<>();
        boolean[] found = {false};
        new ClassReader(classFile)
                .accept(
                        new ClassVisitor(Opcodes.ASM9) {
                            @Override
                            public MethodVisitor visitMethod(
                                    int access, String method, String desc, String signature, String[] exceptions) {
                                if (!method.equals(name)
                                        || !desc.equals(descriptor)
                                        || (access & Opcodes.ACC_PUBLIC) == 0
                                        || (access & Opcodes.ACC_STATIC) != 0) {
                                    return null;
                                }
                                found[0] = true;
                                return new InstructionText(code);
                            }
                        },
                        ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return found[0] ? List.copyOf(code) : List.of();
    }

    /**
     * The rule for NeoForge's client of {@code gameVersion}: {@code isModInLoadingList} returns through {@link
     * #isModInLoadingList}. Only offered when {@link #check} found the checked code, and optional: if the planner
     * rejects it, {@link Check#decide} turns the other two changes off as well.
     */
    static TransformRuleDefinition rule(String gameVersion) {
        return new TransformRuleDefinition(
                RULE_ID,
                "plexus",
                gameVersion,
                Set.of(GameSide.CLIENT),
                new MethodTarget(RUNTIME_INFORMATION, IS_MOD_IN_LOADING_LIST, DESCRIPTOR),
                new InvokeHookBeforeReturn(
                        NeoForgeSodiumFrapi.class.getName().replace('.', '/'), IS_MOD_IN_LOADING_LIST, true),
                TransformFailurePolicy.DISABLE_RULE);
    }

    /** {@code hostMods} with {@link #CONTAINS_RENDERER} on Sodium's entry, for Fabric's mod list (change 2). */
    static List<BridgeLaunchContext.LoadedMod> withRendererValue(List<BridgeLaunchContext.LoadedMod> hostMods) {
        return hostMods.stream()
                .map(mod -> mod.modId().equals(SODIUM)
                        ? mod.withCustomValues(withEntry(mod.customValues(), CONTAINS_RENDERER, "true"))
                        : mod)
                .toList();
    }

    private static Map<String, String> withEntry(Map<String, String> values, String key, String value) {
        Map<String, String> copy = new java.util.LinkedHashMap<>(values);
        copy.put(key, value);
        return copy;
    }

    /**
     * Lets {@link #isModInLoadingList} answer for {@code otherMods} (change 3), once the check turned Sodium's FRAPI on.
     */
    static void install(ForeignModIndex otherMods, Consumer<String> reporter) {
        REPORTED.clear();
        log = Objects.requireNonNull(reporter, "reporter");
        mods = Objects.requireNonNull(otherMods, "otherMods");
    }

    /** Back to answering for no other mod (tests, and a launch that turned Sodium's FRAPI off). */
    static void reset() {
        mods = ForeignModIndex.EMPTY;
        log = message -> {};
        REPORTED.clear();
    }

    /**
     * What Sodium's {@code NeoForgeRuntimeInformation.isModInLoadingList(modId)} returns: FML's answer, or whether
     * Plexus Mod Loader runs a mod with that ID (Fabric API's {@code fabric-renderer-api-v1}). Called by the transformed
     * method before it returns.
     *
     * @param runtimeInformation Sodium's object, unused
     * @param modId the ID Sodium asks about, in Fabric's form ({@code fabric-renderer-api-v1})
     * @param fmlAnswer whether FML's {@code LoadingModList} has the mod
     */
    public static boolean isModInLoadingList(Object runtimeInformation, String modId, boolean fmlAnswer) {
        if (fmlAnswer || modId == null) {
            return fmlAnswer;
        }
        Optional<ForeignModIndex.ForeignMod> mod = mods.find(modId);
        if (mod.isPresent() && REPORTED.add(modId)) {
            log.accept("Sodium's isModInLoadingList(\"" + modId + "\") is true: Plexus Mod Loader runs "
                    + mod.get().displayName() + " " + mod.get().version() + " ("
                    + mod.get().loader() + ", ADR-0025)");
        }
        return mod.isPresent();
    }

    /**
     * The first half of the check. {@link #NONE}: nothing to turn on, no message. Otherwise either the jar the rule
     * targets ({@link #classJar}) or why Sodium's FRAPI stays off ({@link #reason}).
     *
     * @param classJar the jar with Sodium's {@code NeoForgeRuntimeInformation}, for the planner
     * @param reason why the three changes stay off; empty when the rule is offered or there is nothing to do
     */
    record Check(Optional<Path> classJar, String reason) {

        /** Not a launch with both Sodium for NeoForge and Fabric API's renderer API. */
        static final Check NONE = new Check(Optional.empty(), "");

        static Check off(String reason) {
            return new Check(Optional.empty(), reason);
        }

        /** The rule to offer, when the first half passed. */
        Optional<TransformRuleDefinition> rule(String gameVersion) {
            return classJar.map(jar -> NeoForgeSodiumFrapi.rule(gameVersion));
        }

        /**
         * The second half: on when the first half passed and the plan accepted the rule. Logs the verdict, unless there
         * was nothing to do.
         *
         * @param acceptedRuleIds the IDs of the rules the plan accepted
         * @return whether the three changes are on
         */
        boolean decide(Set<String> acceptedRuleIds, Consumer<String> reporter) {
            if (classJar.isEmpty()) {
                if (!reason.isEmpty()) {
                    reporter.accept(offMessage(reason));
                }
                return false;
            }
            if (!acceptedRuleIds.contains(RULE_ID)) {
                reporter.accept(offMessage("the transformation plan did not accept the rule " + RULE_ID
                        + " (its reason is logged above, or -Dplexus.transform.disable named it)"));
                return false;
            }
            reporter.accept("Sodium is the FRAPI renderer beside Fabric API's host modules (ADR-0025):"
                    + " sodium-frapi.mixins.json applies with " + FRAPI_REQUIRED + " as " + FRAPI
                    + ", Indigo sees Sodium's " + CONTAINS_RENDERER + ", and Sodium's isModInLoadingList also asks"
                    + " Plexus Mod Loader's mods");
            return true;
        }

        private static String offMessage(String reason) {
            return CODE + " Sodium's FRAPI renderer stays off beside Fabric API's host modules: " + reason
                    + ". Sodium runs without FRAPI, and Indigo renders FRAPI models, as before (ADR-0025)";
        }
    }

    /** Writes each instruction of a method as {@link #instructions} describes. */
    private static final class InstructionText extends MethodVisitor {

        private final List<String> code;

        InstructionText(List<String> code) {
            super(Opcodes.ASM9);
            this.code = code;
        }

        @Override
        public void visitInsn(int opcode) {
            code.add(name(opcode));
        }

        @Override
        public void visitIntInsn(int opcode, int operand) {
            code.add(name(opcode) + " " + operand);
        }

        @Override
        public void visitVarInsn(int opcode, int slot) {
            code.add(name(opcode) + " " + slot);
        }

        @Override
        public void visitTypeInsn(int opcode, String type) {
            code.add(name(opcode) + " " + type);
        }

        @Override
        public void visitFieldInsn(int opcode, String owner, String name, String descriptor) {
            code.add(name(opcode) + " " + owner + "." + name + ":" + descriptor);
        }

        @Override
        public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean isInterface) {
            code.add(name(opcode) + " " + owner + "." + name + descriptor);
        }

        @Override
        public void visitInvokeDynamicInsn(
                String name, String descriptor, org.objectweb.asm.Handle bootstrap, Object... arguments) {
            code.add("INVOKEDYNAMIC " + name + descriptor);
        }

        @Override
        public void visitJumpInsn(int opcode, Label label) {
            code.add(name(opcode));
        }

        @Override
        public void visitLdcInsn(Object value) {
            code.add("LDC " + value);
        }

        @Override
        public void visitIincInsn(int slot, int increment) {
            code.add("IINC " + slot + " " + increment);
        }

        @Override
        public void visitTableSwitchInsn(int min, int max, Label fallback, Label... labels) {
            code.add("TABLESWITCH");
        }

        @Override
        public void visitLookupSwitchInsn(Label fallback, int[] keys, Label[] labels) {
            code.add("LOOKUPSWITCH");
        }

        @Override
        public void visitMultiANewArrayInsn(String descriptor, int dimensions) {
            code.add("MULTIANEWARRAY " + descriptor + " " + dimensions);
        }

        private static String name(int opcode) {
            return OPCODE_NAMES.getOrDefault(opcode, "OPCODE_" + opcode);
        }
    }

    /**
     * Names of the opcodes a short method like {@code isModInLoadingList} is made of; any other opcode is written as
     * {@code OPCODE_<n>}, which no expected line has.
     */
    private static final Map<Integer, String> OPCODE_NAMES = Map.ofEntries(
            Map.entry(Opcodes.NOP, "NOP"),
            Map.entry(Opcodes.ACONST_NULL, "ACONST_NULL"),
            Map.entry(Opcodes.ICONST_M1, "ICONST_M1"),
            Map.entry(Opcodes.ICONST_0, "ICONST_0"),
            Map.entry(Opcodes.ICONST_1, "ICONST_1"),
            Map.entry(Opcodes.ICONST_2, "ICONST_2"),
            Map.entry(Opcodes.BIPUSH, "BIPUSH"),
            Map.entry(Opcodes.SIPUSH, "SIPUSH"),
            Map.entry(Opcodes.ILOAD, "ILOAD"),
            Map.entry(Opcodes.ALOAD, "ALOAD"),
            Map.entry(Opcodes.ISTORE, "ISTORE"),
            Map.entry(Opcodes.ASTORE, "ASTORE"),
            Map.entry(Opcodes.POP, "POP"),
            Map.entry(Opcodes.DUP, "DUP"),
            Map.entry(Opcodes.IFEQ, "IFEQ"),
            Map.entry(Opcodes.IFNE, "IFNE"),
            Map.entry(Opcodes.GOTO, "GOTO"),
            Map.entry(Opcodes.IRETURN, "IRETURN"),
            Map.entry(Opcodes.ARETURN, "ARETURN"),
            Map.entry(Opcodes.RETURN, "RETURN"),
            Map.entry(Opcodes.GETSTATIC, "GETSTATIC"),
            Map.entry(Opcodes.GETFIELD, "GETFIELD"),
            Map.entry(Opcodes.INVOKEVIRTUAL, "INVOKEVIRTUAL"),
            Map.entry(Opcodes.INVOKESPECIAL, "INVOKESPECIAL"),
            Map.entry(Opcodes.INVOKESTATIC, "INVOKESTATIC"),
            Map.entry(Opcodes.INVOKEINTERFACE, "INVOKEINTERFACE"),
            Map.entry(Opcodes.CHECKCAST, "CHECKCAST"),
            Map.entry(Opcodes.INSTANCEOF, "INSTANCEOF"),
            Map.entry(Opcodes.IFNULL, "IFNULL"),
            Map.entry(Opcodes.IFNONNULL, "IFNONNULL"));

    private static byte[] read(JarFile jar, String entryName) throws IOException {
        ZipEntry entry = jar.getEntry(entryName);
        if (entry == null) {
            return null;
        }
        try (InputStream input = jar.getInputStream(entry)) {
            return input.readAllBytes();
        }
    }
}
