package dev.plexusmodloader.compat.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.compat.bridge.BridgeLaunchContext;
import dev.plexusmodloader.internal.transform.engine.ClassTransformExecutor;
import dev.plexusmodloader.internal.transform.engine.ClassTransformPlanner;
import dev.plexusmodloader.internal.transform.engine.TransformPlan;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * ADR-0025, "NeoForge용 Sodium의 FRAPI": one check turns the three changes on together, and any missing part turns all
 * three off with {@code PLEXUS-COMPAT-232}. Sodium's jar is not committed; the tests build one with the class shape
 * checked with {@code javap} against Sodium 0.9.2 (26.2) and 0.9.3-beta.1 (26.3).
 */
class NeoForgeSodiumFrapiTest {

    private static final String MODS_TOML = """
            modLoader = "javafml"
            loaderVersion = "[4,)"
            license = "Polyform-Shield-1.0.0"

            [[mods]]
            modId = "sodium"
            version = "0.9.3-beta.1+mc26.3"

            [modproperties.sodium]
            "fabric-renderer-api-v1:contains_renderer" = true
            "fabric:provides" = ["indium"]

            [[mixins]]
            config = "sodium-common.mixins.json"

            [[mixins]]
            config = "sodium-frapi.mixins.json"
            requiredMods = ["fabric_renderer_api_v1"]
            """;

    @TempDir
    Path directory;

    @AfterEach
    void reset() {
        NeoForgeSodiumFrapi.reset();
    }

    @Test
    void sodiumsCheckedCodeAndMetadataTurnAllThreeChangesOn() throws Exception {
        Path sodium = sodiumJar(MODS_TOML, runtimeInformation(false));
        NeoForgeSodiumFrapi.Check check = check(sodium, "26.3", GameSide.CLIENT, frapiModules());

        assertTrue(check.classJar().isPresent(), check.reason());
        assertTrue(
                check.classJar().get().startsWith(directory.resolve("extracted")),
                "the nested jar is extracted for the planner");
        assertEquals(
                Optional.of(NeoForgeSodiumFrapi.RULE_ID), check.rule("26.3").map(rule -> rule.ruleId()));

        List<String> log = new ArrayList<>();
        assertTrue(check.decide(Set.of(NeoForgeSodiumFrapi.RULE_ID), log::add));
        assertEquals(1, log.size());
        assertTrue(log.getFirst().startsWith("Sodium is the FRAPI renderer"), log.getFirst());

        BridgeLaunchContext.LoadedMod shown = NeoForgeSodiumFrapi.withRendererValue(List.of(host("sodium", sodium)))
                .getFirst();
        assertEquals(Map.of(NeoForgeSodiumFrapi.CONTAINS_RENDERER, "true"), shown.customValues());
    }

    @Test
    void theRuleIsAcceptedByThePlannerAndTheTransformedClassVerifies() throws Exception {
        byte[] original = runtimeInformation(false);
        Path sodium = sodiumJar(MODS_TOML, original);
        NeoForgeSodiumFrapi.Check check = check(sodium, "26.3", GameSide.CLIENT, frapiModules());

        TransformPlan plan;
        try (JarFile jar = new JarFile(check.classJar().orElseThrow().toFile())) {
            plan = new ClassTransformPlanner()
                    .plan(List.of(check.rule("26.3").orElseThrow()), "26.3", GameSide.CLIENT, name -> read(jar, name));
        }
        assertEquals(List.of(), plan.rejected());
        ClassTransformExecutor executor = new ClassTransformExecutor(plan, Optional.empty(), entry -> {});
        byte[] transformed = executor.transform(NeoForgeSodiumFrapi.RUNTIME_INFORMATION, original);

        ClassLoader loader = new ClassLoader(getClass().getClassLoader()) {
            {
                defineClass(null, transformed, 0, transformed.length);
            }
        };
        // Linking runs the verifier on the hook call (receiver passed as Object); FML's classes are on the test path.
        Class<?> type = Class.forName(NeoForgeSodiumFrapi.RUNTIME_INFORMATION.replace('/', '.'), true, loader);
        assertEquals(
                boolean.class,
                type.getMethod("isModInLoadingList", String.class).getReturnType());
        assertTrue(new String(transformed, StandardCharsets.ISO_8859_1).contains("NeoForgeSodiumFrapi"));
    }

    @Test
    void anyMissingPartTurnsAllThreeOffWithTheReason() throws Exception {
        Map<String, String> cases = new LinkedHashMap<>();
        cases.put("no requiredMods", MODS_TOML.replace("requiredMods = [\"fabric_renderer_api_v1\"]", ""));
        cases.put("no contains_renderer", MODS_TOML.replace("\"fabric-renderer-api-v1:contains_renderer\" = true", ""));
        for (Map.Entry<String, String> entry : cases.entrySet()) {
            Path sodium = sodiumJar(entry.getValue(), runtimeInformation(false));
            NeoForgeSodiumFrapi.Check check = check(sodium, "26.3", GameSide.CLIENT, frapiModules());
            assertOff(check, Set.of(NeoForgeSodiumFrapi.RULE_ID), entry.getKey());
        }

        Path changedCode = sodiumJar(MODS_TOML, runtimeInformation(true));
        assertOff(
                check(changedCode, "26.3", GameSide.CLIENT, frapiModules()),
                Set.of(NeoForgeSodiumFrapi.RULE_ID),
                "other bytecode");

        Path sodium = sodiumJar(MODS_TOML, runtimeInformation(false));
        assertOff(check(sodium, "26.1", GameSide.CLIENT, frapiModules()), Set.of(), "unchecked version");
        NeoForgeSodiumFrapi.Check passed = check(sodium, "26.2", GameSide.CLIENT, frapiModules());
        assertTrue(passed.classJar().isPresent());
        assertOff(passed, Set.of(), "the plan left the rule out");
    }

    @Test
    void launchesWithoutSodiumOrFabricsRendererApiHaveNothingToTurnOn() throws Exception {
        Path sodium = sodiumJar(MODS_TOML, runtimeInformation(false));
        List<NeoForgeSodiumFrapi.Check> checks = List.of(
                check(sodium, "26.3", GameSide.DEDICATED_SERVER, frapiModules()),
                check(sodium, "26.3", GameSide.CLIENT, ForeignModIndex.EMPTY),
                NeoForgeSodiumFrapi.check(
                        "26.3", GameSide.CLIENT, true, List.of(), frapiModules(), directory.resolve("extracted")));
        for (NeoForgeSodiumFrapi.Check check : checks) {
            List<String> log = new ArrayList<>();
            assertFalse(check.decide(Set.of(NeoForgeSodiumFrapi.RULE_ID), log::add));
            assertEquals(List.of(), log, "no message: as before this change");
            assertTrue(check.rule("26.3").isEmpty());
        }
    }

    @Test
    void theHookKeepsFmlsAnswerAndAsksTheOtherModsWhenFmlSaysNo() {
        ForeignModIndex mods = frapiModules();
        assertFalse(NeoForgeSodiumFrapi.isModInLoadingList(null, "fabric-renderer-api-v1", false), "not installed");

        List<String> log = new ArrayList<>();
        NeoForgeSodiumFrapi.install(mods, log::add);

        assertTrue(NeoForgeSodiumFrapi.isModInLoadingList(null, "fabric-renderer-api-v1", false));
        assertTrue(NeoForgeSodiumFrapi.isModInLoadingList(null, "fabric-renderer-api-v1", false));
        assertTrue(NeoForgeSodiumFrapi.isModInLoadingList(null, "embeddium", true), "FML's answer first");
        assertFalse(NeoForgeSodiumFrapi.isModInLoadingList(null, "entityculling", false));
        assertEquals(1, log.size(), "reported once per ID");
    }

    @Test
    void requiredModsTakeTheAliasButOtherQueriesDoNot() {
        ForeignModIndex index = frapiModules().withRequiredModAlias("fabric_renderer_api_v1", "fabric-renderer-api-v1");

        assertEquals(
                "fabric-renderer-api-v1",
                index.findRequired("fabric_renderer_api_v1").orElseThrow().modId());
        assertTrue(index.find("fabric_renderer_api_v1").isEmpty(), "FML's ModList does not see the alias");
        assertTrue(frapiModules().findRequired("fabric_renderer_api_v1").isEmpty(), "no alias unless turned on");
    }

    private NeoForgeSodiumFrapi.Check check(Path sodium, String version, GameSide side, ForeignModIndex others) {
        return NeoForgeSodiumFrapi.check(
                version, side, true, List.of(host("sodium", sodium)), others, directory.resolve("extracted"));
    }

    private static void assertOff(NeoForgeSodiumFrapi.Check check, Set<String> accepted, String why) {
        List<String> log = new ArrayList<>();
        assertFalse(check.decide(accepted, log::add), why);
        assertEquals(1, log.size(), why);
        assertTrue(log.getFirst().startsWith(NeoForgeSodiumFrapi.CODE + " "), why + ": " + log.getFirst());
    }

    private ForeignModIndex frapiModules() {
        return ForeignModIndex.of(
                List.of(
                        new BridgeLaunchContext.LoadedMod(
                                "Fabric",
                                "fabric-renderer-api-v1",
                                "17.0.17",
                                "fabric-renderer-api-v1",
                                List.of(),
                                directory.resolve("frapi.jar"),
                                null,
                                null),
                        new BridgeLaunchContext.LoadedMod(
                                "Fabric",
                                "fabric-renderer-indigo",
                                "9.1.25",
                                "fabric-renderer-indigo",
                                List.of(),
                                directory.resolve("indigo.jar"),
                                null,
                                null)),
                List.of("sodium"));
    }

    private static BridgeLaunchContext.LoadedMod host(String id, Path jar) {
        return new BridgeLaunchContext.LoadedMod("NeoForge", id, "0.9.3", "Sodium", List.of(), jar, null, null, true);
    }

    /** Sodium's outer jar with the mod in {@code META-INF/jarjar/}, as Sodium for NeoForge ships. */
    private Path sodiumJar(String modsToml, byte[] runtimeInformation) throws IOException {
        ByteArrayOutputStream inner = new ByteArrayOutputStream();
        try (JarOutputStream jar = new JarOutputStream(inner)) {
            put(jar, "META-INF/neoforge.mods.toml", modsToml.getBytes(StandardCharsets.UTF_8));
            put(jar, NeoForgeSodiumFrapi.RUNTIME_INFORMATION + ".class", runtimeInformation);
        }
        Path outer = Files.createTempFile(directory, "sodium-neoforge", ".jar");
        try (OutputStream file = Files.newOutputStream(outer);
                JarOutputStream jar = new JarOutputStream(file)) {
            put(jar, "META-INF/neoforge.mods.toml", modsToml.getBytes(StandardCharsets.UTF_8));
            put(jar, "META-INF/jarjar/net.caffeinemc.sodium-neoforge-mod.jar", inner.toByteArray());
        }
        return outer;
    }

    private static void put(JarOutputStream jar, String name, byte[] bytes) throws IOException {
        jar.putNextEntry(new JarEntry(name));
        jar.write(bytes);
        jar.closeEntry();
    }

    private static Optional<byte[]> read(JarFile jar, String internalName) {
        try {
            JarEntry entry = jar.getJarEntry(internalName + ".class");
            return entry == null
                    ? Optional.empty()
                    : Optional.of(jar.getInputStream(entry).readAllBytes());
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /**
     * {@code NeoForgeRuntimeInformation} with {@code isModInLoadingList} as Sodium compiles it, or with one more
     * instruction ({@code changed}).
     */
    private static byte[] runtimeInformation(boolean changed) {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS) {
            @Override
            protected String getCommonSuperClass(String first, String second) {
                return "java/lang/Object";
            }
        };
        writer.visit(
                Opcodes.V21,
                Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER,
                NeoForgeSodiumFrapi.RUNTIME_INFORMATION,
                null,
                "java/lang/Object",
                null);
        MethodVisitor init = writer.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        init.visitCode();
        init.visitVarInsn(Opcodes.ALOAD, 0);
        init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        init.visitInsn(Opcodes.RETURN);
        init.visitMaxs(0, 0);
        init.visitEnd();
        String fml = "net/neoforged/fml/loading/";
        MethodVisitor method =
                writer.visitMethod(Opcodes.ACC_PUBLIC, "isModInLoadingList", "(Ljava/lang/String;)Z", null, null);
        method.visitCode();
        method.visitMethodInsn(
                Opcodes.INVOKESTATIC, fml + "FMLLoader", "getCurrent", "()L" + fml + "FMLLoader;", false);
        method.visitMethodInsn(
                Opcodes.INVOKEVIRTUAL, fml + "FMLLoader", "getLoadingModList", "()L" + fml + "LoadingModList;", false);
        method.visitVarInsn(Opcodes.ALOAD, 1);
        if (changed) {
            method.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/String", "strip", "()Ljava/lang/String;", false);
        }
        method.visitIntInsn(Opcodes.BIPUSH, 45);
        method.visitIntInsn(Opcodes.BIPUSH, 95);
        method.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/String", "replace", "(CC)Ljava/lang/String;", false);
        method.visitMethodInsn(
                Opcodes.INVOKEVIRTUAL,
                fml + "LoadingModList",
                "getModFileById",
                "(Ljava/lang/String;)L" + fml + "moddiscovery/ModFileInfo;",
                false);
        Label absent = new Label();
        Label done = new Label();
        method.visitJumpInsn(Opcodes.IFNULL, absent);
        method.visitInsn(Opcodes.ICONST_1);
        method.visitJumpInsn(Opcodes.GOTO, done);
        method.visitLabel(absent);
        method.visitInsn(Opcodes.ICONST_0);
        method.visitLabel(done);
        method.visitInsn(Opcodes.IRETURN);
        method.visitMaxs(0, 0);
        method.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }
}
