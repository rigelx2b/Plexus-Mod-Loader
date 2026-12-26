package dev.plexusmodloader.runtime.compat;

import static java.lang.constant.ConstantDescs.CD_Object;
import static java.lang.constant.ConstantDescs.CD_String;
import static java.lang.constant.ConstantDescs.CD_boolean;
import static java.lang.constant.ConstantDescs.CD_int;
import static java.lang.constant.ConstantDescs.CD_void;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.compat.bridge.BridgeAssessment;
import dev.plexusmodloader.compat.bridge.BridgedAccessWidening;
import dev.plexusmodloader.compat.bridge.BridgedAccessWidening.Access;
import dev.plexusmodloader.compat.bridge.BridgedAccessWidening.Kind;
import dev.plexusmodloader.compat.bridge.BridgedEntrypoint;
import dev.plexusmodloader.compat.bridge.BridgedInterfaceInjection;
import dev.plexusmodloader.compat.bridge.CompatibilityFinding;
import dev.plexusmodloader.compat.bridge.ModLoaderBridge;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.classfile.ClassBuilder;
import java.lang.classfile.ClassFile;
import java.lang.classfile.CodeBuilder;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.DirectMethodHandleDesc;
import java.lang.constant.DynamicCallSiteDesc;
import java.lang.constant.DynamicConstantDesc;
import java.lang.constant.MethodHandleDesc;
import java.lang.constant.MethodTypeDesc;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
        return verify(mod, side, others, entrypoints, FABRIC_LIKE);
    }

    private List<CompatibilityFinding> verify(
            Path mod, GameSide side, List<Path> others, List<String> entrypoints, ModLoaderBridge bridge) {
        try (ModLinkVerifier verifier =
                new ModLinkVerifier(List.of(gameJar), getClass().getClassLoader(), side)) {
            return verifier.verify(mod, others, bridge, entrypoints);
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
        // The provided part of the loader runtime is on Plexus Mod Loader's class path, as in a real launch.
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
    void oneVerifierFollowsTheJarsEachCheckIsGiven() throws IOException {
        Path mod = mod("uses", code -> code.ldc(ClassDesc.of("com.example.lib.Helper")));
        Path helper = jar(
                "helper.jar",
                Map.of(
                        "com/example/lib/Helper",
                        ClassFile.of()
                                .build(
                                        ClassDesc.of("com.example.lib.Helper"),
                                        cb -> cb.withFlags(ClassFile.ACC_PUBLIC))));

        try (ModLinkVerifier verifier =
                new ModLinkVerifier(List.of(gameJar), getClass().getClassLoader(), GameSide.CLIENT)) {
            // Without the helper's jar the class is missing; a second check with it must see it, not a cached answer.
            assertTrue(!verifier.verify(mod, List.of(), FABRIC_LIKE, List.of()).isEmpty());
            assertEquals(List.of(), verifier.verify(mod, List.of(helper), FABRIC_LIKE, List.of()));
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

        assertEquals(List.of("PLEXUS-COMPAT-112", "PLEXUS-COMPAT-112"), blockingCodes(findings));
        String all = findings.toString();
        assertTrue(all.contains("net.minecraft.world.Child#removed()V"), all);
        assertTrue(all.contains("net.minecraft.world.Base.countLjava/lang/String;"), all);
        assertTrue(all.contains("net.minecraft.world.Gone"), all);
    }

    /**
     * A class of another loader's code path (it uses NeoForge's API, which nothing installed has) fails as it loads, so
     * Minecraft members it uses that this game lacks, such as methods NeoForge patches in, only note, as collective's
     * NeoForge network handler does on Fabric. The same member in other code still blocks.
     */
    @Test
    void membersUsedByAnotherLoadersCodePathOnlyNote() throws IOException {
        Path neoForgePath = mod("multi_loader", code -> {
            code.ldc(ClassDesc.of("net.neoforged.neoforge.network.handling.IPayloadContext"));
            code.invokevirtual(CHILD, "removed", MethodTypeDesc.of(CD_void));
        });
        Path plain = mod("stale", code -> code.invokevirtual(CHILD, "removed", MethodTypeDesc.of(CD_void)));

        List<CompatibilityFinding> findings = verify(neoForgePath, GameSide.CLIENT, List.of(), List.of());

        assertEquals(List.of(), blockingCodes(findings));
        assertTrue(findings.toString().contains("net.minecraft.world.Child#removed()V"), findings::toString);
        assertEquals(List.of("PLEXUS-COMPAT-112"), blockingCodes(verify(plain, GameSide.CLIENT, List.of(), List.of())));
    }

    /**
     * Forge on NeoForge (ADR-0051): a Forge mod's class uses Forge's API, and Forge's API jars are among the installed
     * jars, so it is not another loader's code path; a member only Forge's patches add, missing from this game, blocks.
     * Without Forge's jars the same class only notes.
     */
    @Test
    void withTheOtherLoadersApiInstalledItsMissingMembersBlock() throws IOException {
        ClassDesc busGroup = ClassDesc.of("net.minecraftforge.eventbus.api.bus.BusGroup");
        Path forgeMod = mod("forge_mod", code -> {
            code.ldc(busGroup);
            code.invokevirtual(CHILD, "removed", MethodTypeDesc.of(CD_void));
        });
        Path forgeApi = jar(
                "eventbus.jar",
                Map.of(
                        "net/minecraftforge/eventbus/api/bus/BusGroup",
                        ClassFile.of()
                                .build(busGroup, cb -> cb.withFlags(ClassFile.ACC_PUBLIC | ClassFile.ACC_INTERFACE))));

        assertEquals(List.of(), blockingCodes(verify(forgeMod, GameSide.CLIENT, List.of(), List.of())));
        assertEquals(
                List.of("PLEXUS-COMPAT-112"),
                blockingCodes(verify(forgeMod, GameSide.CLIENT, List.of(forgeApi), List.of())));
    }

    /**
     * A call such as {@code this.canUpdate()} in a mod's subclass of a game class names the mod's class: checked only for
     * mods built for another loader's patch ({@link ModLinkVerifier#builtForAnotherPatch}), reported with its note.
     */
    @Test
    void aMemberReachedThroughAModSubclassBlocksWhenBuiltForAnotherPatch() throws IOException {
        ClassDesc sub = ClassDesc.of("com.example.sub.Sub");
        byte[] bytes = ClassFile.of(ClassFile.StackMapsOption.DROP_STACK_MAPS)
                .build(
                        sub,
                        cb -> cb.withSuperclass(BASE)
                                .withMethodBody(
                                        "updates", MethodTypeDesc.of(CD_boolean), ClassFile.ACC_PUBLIC, code -> {
                                            code.aload(0);
                                            code.invokevirtual(sub, "canUpdate", MethodTypeDesc.of(CD_boolean));
                                            code.ireturn();
                                        })
                                .withMethodBody("ticks", MethodTypeDesc.of(CD_void), ClassFile.ACC_PUBLIC, code -> {
                                    code.aload(0);
                                    code.invokevirtual(sub, "tick", MethodTypeDesc.of(CD_void));
                                    code.return_();
                                }));
        Path mod = jar("sub.jar", Map.of("com/example/sub/Sub", bytes));

        assertEquals(List.of(), blockingCodes(verify(mod, GameSide.CLIENT, List.of(), List.of())));
        try (ModLinkVerifier verifier =
                new ModLinkVerifier(List.of(gameJar), getClass().getClassLoader(), GameSide.CLIENT)) {
            verifier.builtForAnotherPatch("only the other loader's patches add them");
            List<CompatibilityFinding> findings = verifier.verify(mod, List.of(), FABRIC_LIKE, List.of());
            assertEquals(List.of("PLEXUS-COMPAT-112"), blockingCodes(findings));
            String all = findings.toString();
            // The inherited tick() resolves in the game class; only canUpdate() is missing.
            assertTrue(
                    all.contains("(only the other loader's patches add them): com.example.sub.Sub#canUpdate()Z"), all);
            assertTrue(!all.contains("tick"), all);
        }
    }

    /**
     * ADR-0051 50: a call of a Forge patch member that the host rewrites ({@link ModLinkVerifier#answeredByHost}) links
     * when the game has the member's NeoForge counterpart, and blocks as before when it does not.
     */
    @Test
    void aForgePatchMemberTheHostAnswersLinksOnlyWhenTheGameHasItsCounterpart() throws IOException {
        ClassDesc registry = ClassDesc.of("net.minecraft.core.MappedRegistry");
        byte[] caller = ClassFile.of(ClassFile.StackMapsOption.DROP_STACK_MAPS)
                .build(
                        ClassDesc.of("com.example.unfreeze.Caller"),
                        cb -> cb.withMethodBody(
                                "open",
                                MethodTypeDesc.of(CD_void, registry),
                                ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC,
                                code -> {
                                    code.aload(0);
                                    code.invokevirtual(registry, "unfreeze", MethodTypeDesc.of(CD_void));
                                    code.return_();
                                }));
        Path mod = jar("unfreeze.jar", Map.of("com/example/unfreeze/Caller", caller));
        Path withCounterpart = gameWithRegistryCounterpart(registry);
        Path withoutCounterpart = jar(
                "other-game.jar",
                Map.of("net/minecraft/core/MappedRegistry", ClassFile.of().build(registry, type -> {})));
        for (Path game : List.of(withCounterpart, withoutCounterpart)) {
            try (ModLinkVerifier verifier =
                    new ModLinkVerifier(List.of(game), getClass().getClassLoader(), GameSide.CLIENT)) {
                verifier.builtForAnotherPatch("only the other loader's patches add them");
                verifier.answeredByHost(dev.plexusmodloader.compat.bridge.ForgePatchMembers.MEMBERS);
                assertEquals(
                        game == withCounterpart ? List.of() : List.of("PLEXUS-COMPAT-112"),
                        blockingCodes(verifier.verify(mod, List.of(), FABRIC_LIKE, List.of())),
                        game.getFileName().toString());
            }
        }

        // ADR-0051 141: a super call of the member is not rewritten by the host, so it blocks even with the
        // counterpart.
        byte[] superCaller = ClassFile.of(ClassFile.StackMapsOption.DROP_STACK_MAPS)
                .build(
                        ClassDesc.of("com.example.unfreeze.OwnRegistry"),
                        cb -> cb.withSuperclass(registry)
                                .withMethodBody("open", MethodTypeDesc.of(CD_void), ClassFile.ACC_PUBLIC, code -> {
                                    code.aload(0);
                                    code.invokespecial(registry, "unfreeze", MethodTypeDesc.of(CD_void));
                                    code.return_();
                                }));
        Path superMod = jar("unfreeze-super.jar", Map.of("com/example/unfreeze/OwnRegistry", superCaller));
        try (ModLinkVerifier verifier =
                new ModLinkVerifier(List.of(withCounterpart), getClass().getClassLoader(), GameSide.CLIENT)) {
            verifier.builtForAnotherPatch("only the other loader's patches add them");
            verifier.answeredByHost(dev.plexusmodloader.compat.bridge.ForgePatchMembers.MEMBERS);
            assertEquals(
                    List.of("PLEXUS-COMPAT-112"),
                    blockingCodes(verifier.verify(superMod, List.of(), FABRIC_LIKE, List.of())));
        }
    }

    private Path gameWithRegistryCounterpart(ClassDesc registry) throws IOException {
        return jar(
                "neoforge-game.jar",
                Map.of(
                        "net/minecraft/core/MappedRegistry",
                        ClassFile.of()
                                .build(
                                        registry,
                                        type -> type.withMethodBody(
                                                "unfreeze",
                                                MethodTypeDesc.of(CD_void, ConstantDescs.CD_boolean),
                                                ClassFile.ACC_PUBLIC,
                                                CodeBuilder::return_))));
    }

    @Test
    void aForgeHandleInsideADynamicConstantBlocksEvenWithTheCounterpart() throws IOException {
        ClassDesc registry = ClassDesc.of("net.minecraft.core.MappedRegistry");
        Path game = gameWithRegistryCounterpart(registry);
        DirectMethodHandleDesc handle = MethodHandleDesc.ofMethod(
                DirectMethodHandleDesc.Kind.VIRTUAL, registry, "unfreeze", MethodTypeDesc.of(CD_void));
        DynamicConstantDesc<?> inner = DynamicConstantDesc.ofNamed(
                ConstantDescs.BSM_EXPLICIT_CAST, "inner", ConstantDescs.CD_MethodHandle, handle);
        DynamicConstantDesc<?> outer = DynamicConstantDesc.ofNamed(
                ConstantDescs.BSM_EXPLICIT_CAST, "outer", ConstantDescs.CD_MethodHandle, inner);
        Path loaded = mod("loaded", code -> {
            code.ldc(outer);
            code.pop();
        });
        Path argument = mod("argument", code -> {
            code.invokedynamic(DynamicCallSiteDesc.of(
                    ConstantDescs.ofCallsiteBootstrap(
                            ClassDesc.of("java.lang.invoke.StringConcatFactory"),
                            "makeConcatWithConstants",
                            ConstantDescs.CD_CallSite,
                            CD_String,
                            CD_Object.arrayType()),
                    "concat",
                    MethodTypeDesc.of(CD_String),
                    "\002",
                    outer));
            code.pop();
        });

        // ADR-0051 141 checks the entire pool, even when no instruction loads the constant or uses it as an argument.
        Path unused = mod("unused", code -> code.constantPool().constantDynamicEntry(inner));

        for (Path mod : List.of(loaded, argument, unused)) {
            try (ModLinkVerifier verifier =
                    new ModLinkVerifier(List.of(game), getClass().getClassLoader(), GameSide.CLIENT)) {
                verifier.builtForAnotherPatch("only the other loader's patches add them");
                verifier.answeredByHost(dev.plexusmodloader.compat.bridge.ForgePatchMembers.MEMBERS);
                assertEquals(
                        List.of("PLEXUS-COMPAT-112"),
                        blockingCodes(verifier.verify(mod, List.of(), FABRIC_LIKE, List.of())),
                        mod.getFileName().toString());
            }
        }
    }

    /**
     * A runtime class Plexus Mod Loader provides only in part (a stand-in of a loader's internal class): members it has
     * resolve, members it lacks block the mod, as they would fail with {@link NoSuchMethodError}.
     */
    @Test
    void membersMissingFromAPartialRuntimeClassBlock() throws IOException {
        ClassDesc partial = ClassDesc.of(PartialRuntime.class.getName());
        ModLoaderBridge bridge = new ModLoaderBridge() {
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
                return List.of(PartialRuntime.class.getName().replace('.', '/'));
            }

            @Override
            public List<String> providedPackages() {
                return runtimePackages();
            }
        };
        Path known = mod("known", code -> code.invokestatic(partial, "known", MethodTypeDesc.of(CD_String)));
        Path unknown = mod("unknown", code -> code.invokestatic(partial, "unknown", MethodTypeDesc.of(CD_String)));

        assertEquals(List.of(), verify(known, GameSide.CLIENT, List.of(), List.of(), bridge));
        List<CompatibilityFinding> findings = verify(unknown, GameSide.CLIENT, List.of(), List.of(), bridge);
        assertEquals(List.of("PLEXUS-COMPAT-111"), blockingCodes(findings));
        assertTrue(findings.toString().contains("PartialRuntime#unknown()Ljava/lang/String;"), findings::toString);
    }

    /** Stands in for a loader's internal class that Plexus Mod Loader provides only in part. */
    static final class PartialRuntime {
        private PartialRuntime() {}

        static String known() {
            return "known";
        }
    }

    /** LaunchWrapper was a library of the old launchers, not game classes; multi-version mods reference it. */
    @Test
    void launchWrapperIsALibraryNotAGameClass() throws IOException {
        Path mod =
                mod("multi_version", code -> code.ldc(ClassDesc.of("net.minecraft.launchwrapper.LaunchClassLoader")));

        List<CompatibilityFinding> findings = verify(mod, GameSide.CLIENT, List.of(), List.of());

        assertEquals(List.of(), blockingCodes(findings));
        assertTrue(findings.toString().contains("PLEXUS-COMPAT-113"), findings::toString);
    }

    @Test
    void theLoadersOwnRuntimeBlocksUnlessProvided() throws IOException {
        Path mod = mod("loader_user", code -> code.ldc(ClassDesc.of("net.fabricmc.loader.api.FabricLoader")));

        List<CompatibilityFinding> findings = verify(mod, GameSide.CLIENT, List.of(), List.of());

        assertEquals(List.of("PLEXUS-COMPAT-111"), blockingCodes(findings));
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
        assertEquals(List.of("PLEXUS-COMPAT-111"), blockingCodes(verify(mod, GameSide.CLIENT, List.of(), List.of())));
    }

    /**
     * Fabric API's client API ({@code net.fabricmc.fabric.api.client}) is in client-only modules, which a dedicated
     * server does not load, as under Fabric Loader. A mod that uses it only from client code runs there: owo-lib 0.12.6
     * was left out of the 1.20.4 Quilt corpus server with PLEXUS-COMPAT-111 for HudRenderCallback and
     * TooltipComponentCallback (corpusQuiltServer 1.20.4, 2026-11-09). On the client, and for the rest of Fabric API, a
     * missing class still blocks.
     */
    @Test
    void fabricApiClientClassesOnAServerOnlyNote() throws IOException {
        Path mod = mod("hud_user", code -> {
            code.ldc(ClassDesc.of("net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback"));
            code.ldc(ClassDesc.of("net.fabricmc.fabric.api.client.rendering.v1.TooltipComponentCallback"));
        });

        List<CompatibilityFinding> server = verify(mod, GameSide.DEDICATED_SERVER, List.of(), List.of());

        assertEquals(List.of(), blockingCodes(server), server::toString);
        assertTrue(server.toString().contains("PLEXUS-COMPAT-113"), server::toString);
        assertEquals(List.of("PLEXUS-COMPAT-111"), blockingCodes(verify(mod, GameSide.CLIENT, List.of(), List.of())));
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
        assertEquals(List.of("PLEXUS-COMPAT-112"), blockingCodes(client), "this fake game has no client classes");
    }

    /**
     * Minecraft 26.3 renamed Blaze3D to {@code com.mojang.renderpearl}, which only the client jar has. Before that was a
     * client package here, nine Fabric mods of the 26.3 corpus (AppleSkin, Cloth Config, GeckoLib, YACL, ...) were
     * left out on the server with PLEXUS-COMPAT-112, and 18 more with them (corpusFabric 26.3, 2026-10-27).
     */
    @Test
    void renderPearlIsAClientPackage() throws IOException {
        Path mod = mod("renderpearl", code -> code.ldc(ClassDesc.of("com.mojang.renderpearl.api.buffers.GpuBuffer")));

        List<CompatibilityFinding> server = verify(mod, GameSide.DEDICATED_SERVER, List.of(), List.of());

        assertEquals(List.of(), blockingCodes(server), server::toString);
    }

    @Test
    void aMissingEntrypointClassBlocks() throws IOException {
        Path mod = mod("typo", code -> {});

        assertEquals(
                List.of("PLEXUS-COMPAT-119"),
                blockingCodes(verify(mod, GameSide.CLIENT, List.of(), List.of("com.example.typo.Entyr"))));
    }

    /**
     * Additional Entity Attributes 1.7.4 (nested in Apoli 2.9.2) and Simply Starminer 0.1.21 name the entrypoint {@code
     * preLaunch: com.llamalad7.mixinextras.MixinExtrasBootstrap::init}. The game class loader takes MixinExtras from
     * Plexus Mod Loader's built-in copy, which has that method, and never defines the mod's nested copy. They were left
     * out with PLEXUS-COMPAT-119, and Apoli with PLEXUS-COMPAT-146 for using the first (corpusQuilt 1.20.1, 2026-12-10).
     */
    @Test
    void anEntrypointInASharedLibraryOfThePlatformIsFound() throws IOException {
        Path mod = mod("bootstrapped", code -> {});
        String entrypoint = "com.llamalad7.mixinextras.MixinExtrasBootstrap::init";

        List<CompatibilityFinding> findings =
                verifyWithPlatformLibrary(mod, List.of("com.llamalad7.mixinextras."), entrypoint);

        assertEquals(List.of(), blockingCodes(findings), findings::toString);
    }

    @Test
    void anEntrypointOnThePlatformOutsideSharedLibrariesStillBlocks() throws IOException {
        Path mod = mod("platform_entry", code -> {});

        List<CompatibilityFinding> findings = verifyWithPlatformLibrary(
                mod, List.of("org.spongepowered."), "com.llamalad7.mixinextras.MixinExtrasBootstrap::init");

        assertEquals(List.of("PLEXUS-COMPAT-119"), blockingCodes(findings), findings::toString);
    }

    @Test
    void anEntrypointInASharedPackageThePlatformLacksStillBlocks() throws IOException {
        Path mod = mod("absent_entry", code -> {});

        List<CompatibilityFinding> findings = verifyWithPlatformLibrary(
                mod, List.of("com.llamalad7.mixinextras."), "com.llamalad7.mixinextras.Missing::init");

        assertEquals(List.of("PLEXUS-COMPAT-119"), blockingCodes(findings), findings::toString);
    }

    /** Verifies {@code mod} on a platform class loader that also holds {@code MixinExtrasBootstrap} with {@code init}. */
    private List<CompatibilityFinding> verifyWithPlatformLibrary(Path mod, List<String> shared, String entrypoint)
            throws IOException {
        ClassDesc bootstrap = ClassDesc.of("com.llamalad7.mixinextras.MixinExtrasBootstrap");
        Path library = jar(
                "mixinextras.jar",
                Map.of(
                        "com/llamalad7/mixinextras/MixinExtrasBootstrap",
                        ClassFile.of()
                                .build(
                                        bootstrap,
                                        cb -> cb.withMethodBody(
                                                "init",
                                                MethodTypeDesc.of(CD_void),
                                                ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC,
                                                CodeBuilder::return_))));
        try (URLClassLoader platform = new URLClassLoader(
                        new URL[] {library.toUri().toURL()}, getClass().getClassLoader());
                ModLinkVerifier verifier = new ModLinkVerifier(List.of(gameJar), platform, GameSide.CLIENT)) {
            verifier.sharedLibraryPackages(shared);
            return verifier.verify(mod, List.of(), FABRIC_LIKE, List.of(entrypoint));
        }
    }

    /**
     * On a 1.20.1 server, mods translated with the server's mappings keep the client classes' obfuscated names ({@code
     * enn} for {@code Minecraft}); on 26.x they are in client packages. Game, JDK and mod classes are not client classes.
     */
    @Test
    void otherSideClassesAreTheGamesClientClassesOnAServer() {
        try (ModLinkVerifier server =
                        new ModLinkVerifier(List.of(gameJar), getClass().getClassLoader(), GameSide.DEDICATED_SERVER);
                ModLinkVerifier client =
                        new ModLinkVerifier(List.of(gameJar), getClass().getClassLoader(), GameSide.CLIENT)) {
            assertTrue(server.otherSideClass("net/minecraft/client/Minecraft"));
            assertTrue(server.otherSideClass("enn"));
            assertEquals(false, server.otherSideClass("net/minecraft/world/Base"));
            assertEquals(false, server.otherSideClass("java/lang/String"));
            assertEquals(false, server.otherSideClass("com/example/mod/Screen"));
            assertEquals(false, client.otherSideClass("net/minecraft/client/Minecraft"));
            assertEquals(false, client.otherSideClass("enn"));
        }
    }

    @Test
    void jdkClassesThisRuntimeLacksBlock() throws IOException {
        Path mod = mod("future_java", code -> code.ldc(ClassDesc.of("java.lang.FutureFeature")));

        assertEquals(List.of("PLEXUS-COMPAT-118"), blockingCodes(verify(mod, GameSide.CLIENT, List.of(), List.of())));
    }

    private static BridgedAccessWidening widening(String owner, Kind kind, String name, String descriptor, int line) {
        return new BridgedAccessWidening(
                "mod.accesswidener:" + line, owner, kind, name, descriptor, Set.of(Access.ACCESSIBLE));
    }

    private List<CompatibilityFinding> verifyWidenings(GameSide side, List<BridgedAccessWidening> widenings)
            throws IOException {
        Path mod = mod("widening_user", code -> {});
        try (ModLinkVerifier verifier =
                new ModLinkVerifier(List.of(gameJar), getClass().getClassLoader(), side)) {
            return verifier.verify(mod, List.of(), FABRIC_LIKE, List.of(), widenings);
        }
    }

    @Test
    void accessWideningsOfMembersTheGameDeclaresPass() throws IOException {
        assertEquals(
                List.of(),
                verifyWidenings(
                        GameSide.CLIENT,
                        List.of(
                                widening("net/minecraft/world/Base", Kind.CLASS, "", "", 2),
                                widening("net/minecraft/world/Base", Kind.FIELD, "count", "I", 3),
                                widening("net/minecraft/world/Base", Kind.METHOD, "tick", "()V", 4))));
    }

    /**
     * The planner widens only members a class declares itself, so an inherited one does not count. Targets the game
     * lacks are only noted (PLEXUS-COMPAT-137), as Fabric Loader applies such lines to nothing; a class outside the game
     * jar still blocks (PLEXUS-COMPAT-128).
     */
    @Test
    void accessWideningTargetsThisGameLacksAreNotedWithTheirLines() throws IOException {
        List<CompatibilityFinding> findings = verifyWidenings(
                GameSide.CLIENT,
                List.of(
                        widening("net/minecraft/world/Gone", Kind.CLASS, "", "", 2),
                        widening("net/minecraft/world/Base", Kind.FIELD, "count", "J", 3),
                        widening("net/minecraft/world/Child", Kind.METHOD, "tick", "()V", 4),
                        widening("java/lang/String", Kind.FIELD, "value", "[B", 5)));

        assertEquals(List.of("PLEXUS-COMPAT-128"), blockingCodes(findings));
        assertTrue(findings.stream()
                .anyMatch(finding -> finding.code().equals("PLEXUS-COMPAT-137") && !finding.blocking()));
        String all = findings.toString();
        assertTrue(all.contains("class net/minecraft/world/Gone (mod.accesswidener:2)"), all);
        assertTrue(all.contains("field net/minecraft/world/Base.count:J (mod.accesswidener:3)"), all);
        assertTrue(all.contains("method net/minecraft/world/Child.tick()V (mod.accesswidener:4)"), all);
        assertTrue(all.contains("outside the game jar"), all);
        assertTrue(all.contains("field java/lang/String.value:[B (mod.accesswidener:5)"), all);
    }

    @Test
    void accessWideningsOfClientClassesOnlyNoteOnAServer() throws IOException {
        List<BridgedAccessWidening> widenings =
                List.of(widening("net/minecraft/client/Minecraft", Kind.FIELD, "instance", "I", 2));

        List<CompatibilityFinding> server = verifyWidenings(GameSide.DEDICATED_SERVER, widenings);

        assertEquals(List.of(), blockingCodes(server));
        assertEquals("PLEXUS-COMPAT-130", server.getFirst().code());
        List<CompatibilityFinding> client = verifyWidenings(GameSide.CLIENT, widenings);
        assertEquals(List.of(), blockingCodes(client));
        assertEquals("PLEXUS-COMPAT-137", client.getFirst().code());
    }

    /**
     * A mod calls a default method that an injected interface adds to a game class, through the game class, as
     * Loom-compiled code does (ADR-0020): it resolves. An injection whose interface no jar has blocks
     * (PLEXUS-COMPAT-135); one into a class the game lacks is only noted (PLEXUS-COMPAT-137).
     */
    @Test
    void injectedInterfacesCountAsSupertypes() throws IOException {
        ClassDesc api = ClassDesc.of("com.example.injector.Api");
        byte[] apiClass = ClassFile.of().build(api, cb -> {
            cb.withFlags(ClassFile.ACC_PUBLIC | ClassFile.ACC_INTERFACE | ClassFile.ACC_ABSTRACT);
            cb.withMethodBody("greet", MethodTypeDesc.of(CD_String), ClassFile.ACC_PUBLIC, code -> {
                code.ldc("hi");
                code.areturn();
            });
        });
        Path injector = jar("injector.jar", Map.of("com/example/injector/Api", apiClass));
        Path caller = mod("caller", code -> {
            code.aconst_null();
            code.invokevirtual(CHILD, "greet", MethodTypeDesc.of(CD_String));
            code.pop();
        });
        BridgedInterfaceInjection injection =
                new BridgedInterfaceInjection("injector.ct:2", "net/minecraft/world/Base", "com/example/injector/Api");

        try (ModLinkVerifier verifier =
                new ModLinkVerifier(List.of(gameJar), getClass().getClassLoader(), GameSide.CLIENT)) {
            assertEquals(
                    List.of("PLEXUS-COMPAT-112"),
                    blockingCodes(verifier.verify(caller, List.of(injector), FABRIC_LIKE, List.of())),
                    "without the injection the call does not resolve");
        }
        try (ModLinkVerifier verifier =
                new ModLinkVerifier(List.of(gameJar), getClass().getClassLoader(), GameSide.CLIENT)) {
            verifier.injectInterfaces(List.of(injection));
            assertEquals(List.of(), blockingCodes(verifier.verify(caller, List.of(injector), FABRIC_LIKE, List.of())));
            assertEquals(
                    List.of(),
                    verifier.verify(injector, List.of(caller), FABRIC_LIKE, List.of(), List.of(), List.of(injection)));
            List<CompatibilityFinding> broken = verifier.verify(
                    injector,
                    List.of(),
                    FABRIC_LIKE,
                    List.of(),
                    List.of(),
                    List.of(
                            new BridgedInterfaceInjection(
                                    "injector.ct:3", "net/minecraft/world/Base", "com/example/Missing"),
                            new BridgedInterfaceInjection(
                                    "injector.ct:4", "net/minecraft/world/Gone", "com/example/injector/Api")));
            assertEquals(List.of("PLEXUS-COMPAT-135"), blockingCodes(broken));
            assertTrue(
                    broken.stream().anyMatch(finding -> finding.code().equals("PLEXUS-COMPAT-137")), broken.toString());
        }
    }

    private static final ClassDesc CONFIG_TYPE = ClassDesc.of("net.neoforged.fml.config.ModConfig$Type");

    /** {@code ModConfig$Type} with one static field of its own type per name, as an enum's constants are. */
    private static byte[] configType(String... constants) {
        return ClassFile.of().build(CONFIG_TYPE, cb -> {
            for (String constant : constants) {
                cb.withField(constant, CONFIG_TYPE, ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC | ClassFile.ACC_FINAL);
            }
        });
    }

    /**
     * Forge Config API Port's Fabric build carries its own copy of FML's config classes (FML 11's {@code ModConfig$Type}
     * with {@code SERVER}). Next to NeoForge, FML's module owns {@code net.neoforged.fml.config}, so the game class loader
     * defines FML's class of that name, never the mod's: on FML 12, whose {@code ModConfig$Type} has {@code SYNCED}
     * instead, the mod failed in game with {@code NoSuchFieldError} ({@code corpusFabricOnNeoForge}, 26.3). A reference
     * to a bundled class of a package the host's loader owns is checked against the host's class and blocks; the bundled
     * copies themselves are never defined, so their own references are not checked.
     */
    @Test
    void bundledCopiesOfTheHostLoadersClassesAreCheckedAgainstTheHostsClasses() throws IOException {
        Map<String, byte[]> classes = new LinkedHashMap<>();
        classes.put(
                "com/example/port/Entry",
                ClassFile.of(ClassFile.StackMapsOption.DROP_STACK_MAPS)
                        .build(
                                ClassDesc.of("com.example.port.Entry"),
                                cb -> cb.withMethodBody(
                                        "run",
                                        MethodTypeDesc.of(CD_void),
                                        ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC,
                                        code -> {
                                            code.getstatic(CONFIG_TYPE, "SERVER", CONFIG_TYPE);
                                            code.getstatic(CONFIG_TYPE, "CLIENT", CONFIG_TYPE);
                                            code.ldc(ClassDesc.of("net.neoforged.fml.config.ConfigTracker"));
                                            code.return_();
                                        })));
        classes.put("net/neoforged/fml/config/ModConfig$Type", configType("COMMON", "CLIENT", "SERVER", "STARTUP"));
        // A bundled class that refers to a member only the bundled copy has: it is never defined from the mod's jar.
        classes.put(
                "net/neoforged/fml/config/ModConfigs",
                ClassFile.of(ClassFile.StackMapsOption.DROP_STACK_MAPS)
                        .build(
                                ClassDesc.of("net.neoforged.fml.config.ModConfigs"),
                                cb -> cb.withMethodBody(
                                        "common",
                                        MethodTypeDesc.of(CD_void),
                                        ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC,
                                        code -> {
                                            code.getstatic(CONFIG_TYPE, "COMMON", CONFIG_TYPE);
                                            code.return_();
                                        })));
        classes.put(
                "net/neoforged/fml/config/ConfigTracker",
                ClassFile.of().build(ClassDesc.of("net.neoforged.fml.config.ConfigTracker"), cb -> {}));
        Path mod = jar("config_port.jar", classes);
        Path fml12 = jar(
                "loader-12.jar",
                Map.of(
                        "net/neoforged/fml/config/ModConfig$Type",
                        configType("LOCAL", "CLIENT", "SYNCED", "STARTUP"),
                        "net/neoforged/fml/config/ModConfigs",
                        ClassFile.of().build(ClassDesc.of("net.neoforged.fml.config.ModConfigs"), cb -> {})));
        Path fml11 = jar(
                "loader-11.jar",
                Map.of(
                        "net/neoforged/fml/config/ModConfig$Type",
                        configType("COMMON", "CLIENT", "SERVER", "STARTUP"),
                        "net/neoforged/fml/config/ConfigTracker",
                        ClassFile.of().build(ClassDesc.of("net.neoforged.fml.config.ConfigTracker"), cb -> {})));

        // Without a host, the mod's own copies are the classes it runs with.
        assertEquals(List.of(), blockingCodes(verify(mod, GameSide.DEDICATED_SERVER, List.of(), List.of())));

        try (ModLinkVerifier verifier =
                new ModLinkVerifier(List.of(gameJar), getClass().getClassLoader(), GameSide.DEDICATED_SERVER)) {
            verifier.hostLoaderJars(List.of(fml12));
            List<CompatibilityFinding> findings = verifier.verify(mod, List.of(), FABRIC_LIKE, List.of());

            assertEquals(List.of("PLEXUS-COMPAT-141", "PLEXUS-COMPAT-141"), blockingCodes(findings));
            String all = findings.toString();
            assertTrue(all.contains("net.neoforged.fml.config.ModConfig$Type.SERVER"), all);
            assertTrue(all.contains("net.neoforged.fml.config.ConfigTracker"), all);
            assertTrue(!all.contains("CLIENT") && !all.contains("COMMON"), all);
        }
        // A host whose classes have what the mod uses (FML 11) lets it load.
        try (ModLinkVerifier verifier =
                new ModLinkVerifier(List.of(gameJar), getClass().getClassLoader(), GameSide.DEDICATED_SERVER)) {
            verifier.hostLoaderJars(List.of(fml11));
            assertEquals(List.of(), verifier.verify(mod, List.of(), FABRIC_LIKE, List.of()));
        }
    }
}
