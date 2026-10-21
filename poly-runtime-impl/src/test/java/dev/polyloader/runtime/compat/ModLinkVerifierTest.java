package dev.polyloader.runtime.compat;

import static java.lang.constant.ConstantDescs.CD_Object;
import static java.lang.constant.ConstantDescs.CD_String;
import static java.lang.constant.ConstantDescs.CD_int;
import static java.lang.constant.ConstantDescs.CD_void;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.polyloader.api.runtime.GameSide;
import dev.polyloader.compat.bridge.BridgeAssessment;
import dev.polyloader.compat.bridge.BridgedEntrypoint;
import dev.polyloader.compat.bridge.CompatibilityFinding;
import dev.polyloader.compat.bridge.ModLoaderBridge;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.classfile.ClassBuilder;
import java.lang.classfile.ClassFile;
import java.lang.classfile.CodeBuilder;
import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ModLinkVerifierTest {

    private static final ClassDesc BASE = ClassDesc.of("net.minecraft.world.Base");
    private static final ClassDesc CHILD = ClassDesc.of("net.minecraft.world.Child");
    private static final ModLoaderBridge FABRIC_LIKE = new ModLoaderBridge() {
        @Override
        public String loaderName() {
            return "Fabric";
        }

        @Override
        public String metadataPath() {
            return "fabric.mod.json";
        }

        @Override
        public BridgeAssessment assess(String metadata, GameSide side) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void invokeEntrypoint(BridgedEntrypoint entrypoint, ClassLoader gameClassLoader) {}

        @Override
        public List<String> runtimePackages() {
            return List.of("net/fabricmc/");
        }

        @Override
        public List<String> providedPackages() {
            return List.of("net/fabricmc/api/");
        }
    };

    @TempDir
    Path directory;

    private Path gameJar;

    /** A game with {@code Base.tick()V}, {@code Base.count I} and {@code Child extends Base}. */
    @BeforeEach
    void writeGame() throws IOException {
        Map<String, byte[]> classes = new LinkedHashMap<>();
        classes.put("net/minecraft/world/Base", ClassFile.of().build(BASE, base -> {
            base.withField("count", CD_int, ClassFile.ACC_PUBLIC);
            base.withMethodBody("tick", MethodTypeDesc.of(CD_void), ClassFile.ACC_PUBLIC, CodeBuilder::return_);
        }));
        classes.put("net/minecraft/world/Child", ClassFile.of().build(CHILD, child -> child.withSuperclass(BASE)));
        gameJar = jar("game.jar", classes);
    }

    private Path jar(String name, Map<String, byte[]> classes) throws IOException {
        Path path = directory.resolve(name);
        try (OutputStream file = Files.newOutputStream(path);
                JarOutputStream jar = new JarOutputStream(file)) {
            for (Map.Entry<String, byte[]> entry : classes.entrySet()) {
                jar.putNextEntry(new JarEntry(entry.getKey() + ".class"));
                jar.write(entry.getValue());
                jar.closeEntry();
            }
        }
        return path;
    }

    /** A mod class whose one method runs {@code body}. */
    private Path mod(String name, Consumer<CodeBuilder> body) throws IOException {
        ClassDesc type = ClassDesc.of("com.example." + name + ".Entry");
        Consumer<ClassBuilder> build = cb -> cb.withMethodBody(
                "run", MethodTypeDesc.of(CD_void), ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC, code -> {
                    body.accept(code);
                    code.return_();
                });
        byte[] bytes = ClassFile.of(ClassFile.StackMapsOption.DROP_STACK_MAPS).build(type, build);
        return jar(name + ".jar", Map.of("com/example/" + name + "/Entry", bytes));
    }

    private List<CompatibilityFinding> verify(Path mod, GameSide side, List<Path> others, List<String> entrypoints) {
        try (ModLinkVerifier verifier =
                new ModLinkVerifier(List.of(gameJar), getClass().getClassLoader(), side)) {
            return verifier.verify(mod, others, FABRIC_LIKE, entrypoints);
        }
    }

    private static List<String> blockingCodes(List<CompatibilityFinding> findings) {
        return findings.stream()
                .filter(CompatibilityFinding::blocking)
                .map(CompatibilityFinding::code)
                .toList();
    }

    @Test
    void inheritedGameMembersAndJdkMembersResolve() throws IOException {
        Path mod = mod("fine", code -> {
            code.new_(CHILD);
            code.invokevirtual(CHILD, "tick", MethodTypeDesc.of(CD_void));
            code.getstatic(CHILD, "count", CD_int);
            code.invokevirtual(CHILD, "toString", MethodTypeDesc.of(CD_String));
            code.invokestatic(ClassDesc.of("java.lang.String"), "valueOf", MethodTypeDesc.of(CD_String, CD_Object));
            code.ldc(ClassDesc.of("net.fabricmc.api.ModInitializer"));
        });
        // The provided part of the loader runtime is on PolyLoader's class path, as in a real launch.
        Path fabricApi = jar(
                "fabric-api-interfaces.jar",
                Map.of(
                        "net/fabricmc/api/ModInitializer",
                        ClassFile.of()
                                .build(
                                        ClassDesc.of("net.fabricmc.api.ModInitializer"),
                                        cb -> cb.withFlags(ClassFile.ACC_PUBLIC | ClassFile.ACC_INTERFACE))));

        try (URLClassLoader platform = new URLClassLoader(
                        new URL[] {fabricApi.toUri().toURL()}, getClass().getClassLoader());
                ModLinkVerifier verifier = new ModLinkVerifier(List.of(gameJar), platform, GameSide.CLIENT)) {
            assertEquals(List.of(), verifier.verify(mod, List.of(), FABRIC_LIKE, List.of("com.example.fine.Entry")));
        }
    }

    @Test
    void membersAndClassesThisGameLacksBlock() throws IOException {
        Path mod = mod("stale", code -> {
            code.invokevirtual(CHILD, "removed", MethodTypeDesc.of(CD_void));
            code.getstatic(BASE, "count", CD_String);
            code.ldc(ClassDesc.of("net.minecraft.world.Gone"));
        });

        List<CompatibilityFinding> findings = verify(mod, GameSide.CLIENT, List.of(), List.of());

        assertEquals(List.of("POLY-COMPAT-112", "POLY-COMPAT-112"), blockingCodes(findings));
        String all = findings.toString();
        assertTrue(all.contains("net.minecraft.world.Child#removed()V"), all);
        assertTrue(all.contains("net.minecraft.world.Base.countLjava/lang/String;"), all);
        assertTrue(all.contains("net.minecraft.world.Gone"), all);
    }

    @Test
    void theLoadersOwnRuntimeBlocksUnlessProvided() throws IOException {
        Path mod = mod("loader_user", code -> code.ldc(ClassDesc.of("net.fabricmc.loader.api.FabricLoader")));

        List<CompatibilityFinding> findings = verify(mod, GameSide.CLIENT, List.of(), List.of());

        assertEquals(List.of("POLY-COMPAT-111"), blockingCodes(findings));
        assertTrue(findings.getFirst().detail().contains("net.fabricmc.loader.api.FabricLoader"));
    }

    @Test
    void classesOfAnotherInstalledModResolve() throws IOException {
        Path library = jar(
                "library.jar",
                Map.of(
                        "net/fabricmc/fabric/api/Event",
                        ClassFile.of().build(ClassDesc.of("net.fabricmc.fabric.api.Event"), cb -> {})));
        Path mod = mod("api_user", code -> code.ldc(ClassDesc.of("net.fabricmc.fabric.api.Event")));

        assertEquals(List.of(), verify(mod, GameSide.CLIENT, List.of(library), List.of()));
        assertEquals(List.of("POLY-COMPAT-111"), blockingCodes(verify(mod, GameSide.CLIENT, List.of(), List.of())));
    }

    @Test
    void optionalIntegrationsAndClientClassesOnAServerOnlyNote() throws IOException {
        Path mod = mod("integrations", code -> {
            code.ldc(ClassDesc.of("com.othermod.api.Hook"));
            code.ldc(ClassDesc.of("net.minecraft.client.Minecraft"));
        });

        List<CompatibilityFinding> server = verify(mod, GameSide.DEDICATED_SERVER, List.of(), List.of());
        List<CompatibilityFinding> client = verify(mod, GameSide.CLIENT, List.of(), List.of());

        assertEquals(List.of(), blockingCodes(server));
        assertEquals(2, server.size(), server::toString);
        assertEquals(List.of("POLY-COMPAT-112"), blockingCodes(client), "this fake game has no client classes");
    }

    @Test
    void aMissingEntrypointClassBlocks() throws IOException {
        Path mod = mod("typo", code -> {});

        assertEquals(
                List.of("POLY-COMPAT-119"),
                blockingCodes(verify(mod, GameSide.CLIENT, List.of(), List.of("com.example.typo.Entyr"))));
    }

    @Test
    void jdkClassesThisRuntimeLacksBlock() throws IOException {
        Path mod = mod("future_java", code -> code.ldc(ClassDesc.of("java.lang.FutureFeature")));

        assertEquals(List.of("POLY-COMPAT-118"), blockingCodes(verify(mod, GameSide.CLIENT, List.of(), List.of())));
    }
}
