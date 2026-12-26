package dev.plexusmodloader.runtime.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.compat.bridge.ForeignMixinRetarget;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationElement;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.ClassBuilder;
import java.lang.classfile.ClassFile;
import java.lang.classfile.attribute.RuntimeInvisibleAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeInvisibleParameterAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Forge on NeoForge: whether a Forge mod's mixins name only what NeoForge's game has. */
class ForgeOnNeoForgeMixinsTest {

    private static final String SERVER = "net/minecraft/server/Server";
    private static final ClassDesc SERVER_DESC = ClassDesc.ofInternalName(SERVER);
    private static final ClassDesc CALLBACK_INFO =
            ClassDesc.ofInternalName("org/spongepowered/asm/mixin/injection/callback/CallbackInfo");
    private static final String MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;";
    private static final String INJECT = "Lorg/spongepowered/asm/mixin/injection/Inject;";
    private static final String AT = "Lorg/spongepowered/asm/mixin/injection/At;";
    private static final String INVOKER = "Lorg/spongepowered/asm/mixin/gen/Invoker;";
    private static final String ACCESSOR = "Lorg/spongepowered/asm/mixin/gen/Accessor;";
    private static final String SHADOW = "Lorg/spongepowered/asm/mixin/Shadow;";

    @TempDir
    Path directory;

    /** As Chunky's: an injection at a call in a method, an invoker, an accessor and a shadow, all in the game. */
    @Test
    void mixinsThatNameWhatTheGameHasFit() throws IOException {
        Path jar = modJar(
                config("\"mixins\": [\"ServerMixin\", \"ServerAccess\"]"),
                Map.of(
                        "example/mixin/ServerMixin",
                                injectMixin("tick", "Lnet/minecraft/server/Server;tickConnection()V"),
                        "example/mixin/ServerAccess", accessMixin("invokeSave", "getTicks")));
        assertEquals(List.of(), ForgeOnNeoForgeMixins.unfit(jar, GameSide.DEDICATED_SERVER, game()));
    }

    /** A target method only MinecraftForge's patch has, and a call only it makes, are named with the mixin. */
    @Test
    void aMethodOrCallTheGameLacksIsNamed() throws IOException {
        Path jar = modJar(
                config("\"mixins\": [\"ServerMixin\", \"OtherMixin\"]"),
                Map.of(
                        "example/mixin/ServerMixin",
                                injectMixin("forgeTick", "Lnet/minecraft/server/Server;tickConnection()V"),
                        "example/mixin/OtherMixin", injectMixin("tick", "Lnet/minecraft/server/Server;forgeHook()V")));
        assertEquals(
                List.of(
                        "example.mixins.json ServerMixin: @Inject method forgeTick is not in net.minecraft.server.Server",
                        "example.mixins.json OtherMixin: @Inject at INVOKE Lnet/minecraft/server/Server;forgeHook()V is"
                                + " not in net.minecraft.server.Server#tick"),
                ForgeOnNeoForgeMixins.unfit(jar, GameSide.DEDICATED_SERVER, game()));
    }

    /**
     * A Forge class the game lacks, such as Forge's {@code ForgeLayerInstance} in a mixin no {@code CALL_SITE} rule moved,
     * is named; the scope check relies on this for that class (ADR-0051 133).
     */
    @Test
    void aTargetClassTheGameLacksIsNamed() throws IOException {
        Path jar = modJar(
                config("\"mixins\": [\"ServerMixin\"]"),
                Map.of("example/mixin/ServerMixin", mixin("net/minecraftforge/Patched", type -> {})));
        assertEquals(
                List.of("example.mixins.json ServerMixin: target net.minecraftforge.Patched is not in the game"),
                ForgeOnNeoForgeMixins.unfit(jar, GameSide.DEDICATED_SERVER, game()));
    }

    /**
     * ADR-0051 92: NeoForge's Mixin only warns about a missing target class in a configuration that is not required, so a
     * mixin for another mod's class fits there. The game's own classes and any class in a required configuration are
     * still named.
     */
    @Test
    void aMixinForAnotherModsClassFitsOnlyInAConfigurationThatIsNotRequired() throws IOException {
        Map<String, byte[]> mixins = Map.of(
                "example/mixin/OtherModMixin", mixin("org/othermod/Renderer", type -> {}),
                "example/mixin/GameMixin", mixin("net/minecraft/server/Gone", type -> {}));
        Path optional =
                modJar("{\"package\": \"example.mixin\", \"mixins\": [\"OtherModMixin\", \"GameMixin\"]}", mixins);
        assertEquals(
                List.of("example.mixins.json GameMixin: target net.minecraft.server.Gone is not in the game"),
                ForgeOnNeoForgeMixins.unfit(optional, GameSide.DEDICATED_SERVER, game()));
        Path required = modJar(config("\"mixins\": [\"OtherModMixin\"]"), mixins);
        assertEquals(
                List.of("example.mixins.json OtherModMixin: target org.othermod.Renderer is not in the game"),
                ForgeOnNeoForgeMixins.unfit(required, GameSide.DEDICATED_SERVER, game()));
    }

    /**
     * ADR-0051 92: Mixin fails for a method selector that matches nothing only when the injector's {@code require} is
     * above 0, so with the configuration's {@code defaultRequire} at 0 or below such an injector fits.
     */
    @Test
    void aMethodTheGameLacksFitsWhenNothingIsRequired() throws IOException {
        Path jar = modJar(
                config("\"injectors\": {\"defaultRequire\": -1}, \"mixins\": [\"ServerMixin\"]"),
                Map.of(
                        "example/mixin/ServerMixin",
                        injectMixin("otherModsTick", "Lnet/minecraft/server/Server;tickConnection()V")));
        assertEquals(List.of(), ForgeOnNeoForgeMixins.unfit(jar, GameSide.DEDICATED_SERVER, game()));
    }

    /**
     * An invoker named {@code "<init>"} calls a constructor whatever its own name (ADR-0051 94): it is looked up as
     * {@code <init>} returning {@code void}. {@code Server} has no constructor here, so it is named that way.
     */
    @Test
    void anInvokerOfInitCallsAConstructor() throws IOException {
        byte[] invoker = mixin(
                SERVER,
                type -> type.withMethod(
                        "build",
                        MethodTypeDesc.of(SERVER_DESC),
                        ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC,
                        method -> method.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                                ClassDesc.ofDescriptor(INVOKER), AnnotationElement.ofString("value", "<init>"))))));
        Path jar = modJar(config("\"mixins\": [\"ServerAccess\"]"), Map.of("example/mixin/ServerAccess", invoker));
        assertEquals(
                List.of("example.mixins.json ServerAccess: @Invoker <init>()V is not in net.minecraft.server.Server"),
                ForgeOnNeoForgeMixins.unfit(jar, GameSide.DEDICATED_SERVER, game()));
    }

    /** An accessor, invoker or shadow of a member the game lacks is named. */
    @Test
    void anAccessedMemberTheGameLacksIsNamed() throws IOException {
        Path jar = modJar(
                config("\"mixins\": [\"ServerAccess\"]"),
                Map.of("example/mixin/ServerAccess", accessMixin("invokeForgeSave", "getForgeTicks")));
        assertEquals(
                List.of(
                        "example.mixins.json ServerAccess: @Invoker forgeSave()V is not in net.minecraft.server.Server",
                        "example.mixins.json ServerAccess: @Accessor forgeTicks (I) is not in"
                                + " net.minecraft.server.Server"),
                ForgeOnNeoForgeMixins.unfit(jar, GameSide.DEDICATED_SERVER, game()));
    }

    /** Client mixins are checked on the client only; the dedicated server never applies them. */
    @Test
    void theOtherSidesMixinsAreNotChecked() throws IOException {
        Path jar = modJar(
                config("\"client\": [\"ServerMixin\"]"),
                Map.of(
                        "example/mixin/ServerMixin",
                        injectMixin("forgeTick", "Lnet/minecraft/server/Server;tickConnection()V")));
        assertEquals(List.of(), ForgeOnNeoForgeMixins.unfit(jar, GameSide.DEDICATED_SERVER, game()));
        assertEquals(
                1, ForgeOnNeoForgeMixins.unfit(jar, GameSide.CLIENT, game()).size());
    }

    /** What the check does not read leaves the mod out: a reference map, MixinExtras. */
    @Test
    void whatTheCheckDoesNotReadIsNamed() throws IOException {
        Path jar = modJar(
                config("\"refmap\": \"example.refmap.json\", \"mixins\": [\"Extras\"]"),
                Map.of(
                        "example.refmap.json",
                        "{\"mappings\": {}}".getBytes(StandardCharsets.UTF_8),
                        "example/mixin/Extras",
                        mixin(
                                SERVER,
                                type -> type.withMethod(
                                        "wrap",
                                        MethodTypeDesc.of(ConstantDescs.CD_void),
                                        ClassFile.ACC_PRIVATE,
                                        method -> method.with(
                                                        RuntimeInvisibleAnnotationsAttribute.of(
                                                                Annotation.of(
                                                                        ClassDesc.ofDescriptor(
                                                                                "Lcom/llamalad7/mixinextras/injector/ModifyReceiver;"))))
                                                .withCode(code -> code.return_())))));
        assertEquals(
                List.of(
                        "example.mixins.json: refmap example.refmap.json is not checked",
                        "example.mixins.json Extras: @ModifyReceiver (MixinExtras) is not checked"),
                ForgeOnNeoForgeMixins.unfit(jar, GameSide.DEDICATED_SERVER, game()));
    }

    /**
     * ADR-0051 68, as EuphoriaPatcher's: a configuration with a plugin is not checked, since NeoForge's Mixin runs the
     * plugin at launch and it may turn off the mixin that does not fit; the skip is reported apart from the problems.
     */
    @Test
    void aConfigurationWithAPluginIsSkipped() throws IOException {
        Path jar = modJar(
                config("\"plugin\": \"example.Plugin\", \"mixins\": [\"ServerMixin\"]"),
                Map.of(
                        "example/mixin/ServerMixin",
                        injectMixin("forgeTick", "Lnet/minecraft/server/Server;tickConnection()V")));
        List<String> skipped = new java.util.ArrayList<>();
        assertEquals(
                List.of(),
                ForgeOnNeoForgeMixins.unfit(
                        jar, GameSide.DEDICATED_SERVER, game(), name -> Optional.empty(), List.of(), skipped::add));
        assertEquals(
                List.of("example.mixins.json: plugin example.Plugin decides at launch which mixins apply; the"
                        + " configuration is not checked"),
                skipped);
    }

    /**
     * ADR-0051 95, as supermartijn642corelib's {@code GameDataMixin}: in a configuration with a plugin, an injection
     * into Forge's own {@code GameData.postRegisterEvents}, which Forge on NeoForge never runs, is named, and since
     * ADR-0051 106 so is one into any other method of {@code GameData}; other mixins of that configuration into loader
     * library classes are left to the plugin.
     */
    @Test
    void anInjectionIntoForgesOwnRegistrationIsNamedEvenWithAPlugin() throws IOException {
        String gameData = "net/minecraftforge/registries/GameData";
        Path jar = modJar(
                config("\"plugin\": \"example.Plugin\", \"mixins\": [\"GameDataMixin\", \"OtherMixin\"],"
                        + " \"client\": [\"DatagenMixin\"]"),
                Map.of(
                        "example/mixin/GameDataMixin",
                        libraryInjectMixin(gameData, "postRegisterEvents()V"),
                        "example/mixin/OtherMixin",
                        libraryInjectMixin(gameData, "getRegistrationOrder()Ljava/util/Set;"),
                        "example/mixin/DatagenMixin",
                        libraryInjectMixin("net/minecraftforge/data/loading/DatagenModLoader", "begin()V")));
        List<String> problems = List.of(
                "example.mixins.json GameDataMixin: net.minecraftforge.registries.GameData.postRegisterEvents()V"
                        + " is Forge's own and does not run on NeoForge, so the mixin would never apply",
                "example.mixins.json OtherMixin: net.minecraftforge.registries.GameData.getRegistrationOrder()"
                        + "Ljava/util/Set; is Forge's own and does not run on NeoForge, so the mixin would never apply");
        assertEquals(
                problems,
                ForgeOnNeoForgeMixins.unfit(
                        jar, GameSide.CLIENT, game(), name -> Optional.empty(), List.of(), line -> {}));
        assertEquals(
                problems,
                ForgeOnNeoForgeMixins.unfit(
                        jar, GameSide.DEDICATED_SERVER, game(), name -> Optional.empty(), List.of(), line -> {}));
    }

    /**
     * ADR-0051 142: the scope check lets a mixin of {@code ForgeLayerInstance} through because this check names it when no
     * {@code CALL_SITE} rule moved it, so a plugin in its configuration does not hide it.
     */
    @Test
    void aCallSiteTargetNoRuleMovedIsNamedEvenWithAPlugin() throws IOException {
        String layer = "net/minecraftforge/client/gui/overlay/ForgeLayerInstance";
        assertTrue(ForgeOnNeoForgeScope.CALL_SITE_MIXIN_TARGETS.contains(layer));
        Path jar = modJar(
                config("\"plugin\": \"example.Plugin\", \"client\": [\"LayerMixin\"]"),
                Map.of("example/mixin/LayerMixin", libraryInjectMixin(layer, "render()V")));
        assertEquals(
                List.of(
                        "example.mixins.json LayerMixin: target net.minecraftforge.client.gui.overlay.ForgeLayerInstance"
                                + " is in the loader libraries, which FML's Mixin does not transform"),
                ForgeOnNeoForgeMixins.unfit(
                        jar, GameSide.CLIENT, game(), name -> Optional.empty(), List.of(), line -> {}));
    }

    /**
     * ADR-0051 106: in a configuration with a plugin, a mixin into {@code GameData.postRegisterEvents} that the rule
     * {@code STAND_IN} moves to a stand-in among the loader libraries is not named; without the stand-in it still is.
     */
    @Test
    void aMixinMovedToAStandInAmongTheLibrariesIsNotNamed() throws IOException {
        String gameData = "net/minecraftforge/registries/GameData";
        String standIn = "example/standin/ForgeGameData";
        String holders = "Lnet/minecraftforge/registries/ObjectHolderRegistry;applyObjectHolders("
                + "Lnet/minecraft/resources/Identifier;)V";
        MethodTypeDesc marker = MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_Object);
        byte[] standInClass = ClassFile.of()
                .build(
                        ClassDesc.ofInternalName(standIn),
                        type -> type.withMethodBody(
                                        "postRegisterEvents",
                                        MethodTypeDesc.of(ConstantDescs.CD_void),
                                        ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC,
                                        code -> {
                                            code.aconst_null();
                                            code.invokestatic(
                                                    ClassDesc.ofInternalName(standIn), "objectHoldersApplied", marker);
                                            code.return_();
                                        })
                                .withMethodBody(
                                        "objectHoldersApplied",
                                        marker,
                                        ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC,
                                        code -> code.return_()));
        List<ForeignMixinRetarget> rules = List.of(new ForeignMixinRetarget(
                gameData,
                "postRegisterEvents",
                holders,
                "L" + standIn + ";objectHoldersApplied(Ljava/lang/Object;)V",
                ForeignMixinRetarget.Kind.STAND_IN));
        Path jar = modJar(
                config("\"plugin\": \"example.Plugin\", \"mixins\": [\"GameDataMixin\"]"),
                Map.of("example/mixin/GameDataMixin", libraryInjectMixin(gameData, "postRegisterEvents()V")));
        assertEquals(
                List.of(),
                ForgeOnNeoForgeMixins.unfit(
                        jar,
                        GameSide.CLIENT,
                        game(),
                        name -> name.equals(standIn) ? Optional.of(standInClass) : Optional.empty(),
                        rules,
                        line -> {}));
        assertEquals(
                List.of(
                        "example.mixins.json GameDataMixin: net.minecraftforge.registries.GameData.postRegisterEvents()V"
                                + " is Forge's own and does not run on NeoForge, so the mixin would never apply"),
                ForgeOnNeoForgeMixins.unfit(jar, GameSide.CLIENT, game(), name -> Optional.empty(), rules, line -> {}));
    }

    /** A mixin of {@code target} with one {@code @Inject} into {@code method}, at the head. */
    private static byte[] libraryInjectMixin(String target, String method) {
        return mixin(
                target,
                type -> type.withMethod(
                        "onCall",
                        MethodTypeDesc.of(ConstantDescs.CD_void, CALLBACK_INFO),
                        ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC,
                        builder -> builder.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                                        ClassDesc.ofDescriptor(INJECT),
                                        AnnotationElement.of(
                                                "method", AnnotationValue.ofArray(AnnotationValue.ofString(method))),
                                        AnnotationElement.of(
                                                "at",
                                                AnnotationValue.ofArray(AnnotationValue.ofAnnotation(Annotation.of(
                                                        ClassDesc.ofDescriptor(AT),
                                                        AnnotationElement.ofString("value", "HEAD"))))))))
                                .withCode(code -> code.return_())));
    }

    /** ADR-0051 68: beside a configuration with a plugin, a configuration without one is still checked. */
    @Test
    void aPlainConfigurationBesideAPluginOneIsChecked() throws IOException {
        Path jar = directory.resolve("two-configs.jar");
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().putValue("MixinConfigs", "plugin.mixins.json,plain.mixins.json");
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put(
                "plugin.mixins.json",
                config("\"plugin\": \"example.Plugin\", \"mixins\": [\"PluginMixin\"]")
                        .getBytes(StandardCharsets.UTF_8));
        entries.put("plain.mixins.json", config("\"mixins\": [\"PlainMixin\"]").getBytes(StandardCharsets.UTF_8));
        entries.put(
                "example/mixin/PluginMixin.class",
                injectMixin("forgeTick", "Lnet/minecraft/server/Server;tickConnection()V"));
        entries.put(
                "example/mixin/PlainMixin.class",
                injectMixin("forgeTick", "Lnet/minecraft/server/Server;tickConnection()V"));
        try (OutputStream out = Files.newOutputStream(jar);
                JarOutputStream output = new JarOutputStream(out, manifest)) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                output.putNextEntry(new JarEntry(entry.getKey()));
                output.write(entry.getValue());
                output.closeEntry();
            }
        }
        assertEquals(
                List.of("plain.mixins.json PlainMixin: @Inject method forgeTick is not in net.minecraft.server.Server"),
                ForgeOnNeoForgeMixins.unfit(jar, GameSide.DEDICATED_SERVER, game()));
    }

    /**
     * A reference map the jar lacks is none (Mixin uses the names as written, as 26.x Forge builds name one they do not
     * ship), and a mixin of the mod's own class is checked against the mod's jar.
     */
    @Test
    void anAbsentRefmapAndAMixinOfTheModsOwnClassFit() throws IOException {
        Path jar = modJar(
                config("\"refmap\": \"absent.refmap.json\", \"mixins\": [\"OwnMixin\"]"),
                Map.of(
                        "example/mixin/OwnMixin",
                        mixin("example/Own", type -> {}),
                        "example/Own",
                        ClassFile.of().build(ClassDesc.of("example.Own"), type -> {})));
        assertEquals(List.of(), ForgeOnNeoForgeMixins.unfit(jar, GameSide.DEDICATED_SERVER, game()));
    }

    /**
     * A class of the loader libraries (Forge's API jars) is not a target: FML's Mixin, in the game layer, never transforms
     * it, so the mixin would not apply.
     */
    @Test
    void aTargetInTheLoaderLibrariesIsNamed() throws IOException {
        String library = "net/minecraftforge/registries/ForgeRegistry";
        byte[] libraryClass = ClassFile.of().build(ClassDesc.ofInternalName(library), type -> {});
        Path jar = modJar(
                config("\"mixins\": [\"LibraryMixin\"]"),
                Map.of("example/mixin/LibraryMixin", mixin(library, type -> {})));
        assertEquals(
                List.of("example.mixins.json LibraryMixin: target net.minecraftforge.registries.ForgeRegistry is in"
                        + " the loader libraries, which FML's Mixin does not transform"),
                ForgeOnNeoForgeMixins.unfit(
                        jar,
                        GameSide.DEDICATED_SERVER,
                        game(),
                        name -> name.equals(library) ? Optional.of(libraryClass) : Optional.empty()));
    }

    /**
     * ADR-0051 140: a target in the adapters' stand-in package is among the loader libraries, but FML's processors
     * reach it, so the mixin is checked against the stand-in: a method it has fits and one it lacks is named.
     */
    @Test
    void aTargetInTheStandInPackageIsCheckedAgainstTheStandIn() throws IOException {
        String standIn = "dev/plexusmodloader/compat/forge/adapter/standin/ExampleStandIn";
        byte[] standInClass = ClassFile.of()
                .build(
                        ClassDesc.ofInternalName(standIn),
                        type -> type.withMethodBody(
                                "added",
                                MethodTypeDesc.of(ConstantDescs.CD_void),
                                ClassFile.ACC_STATIC,
                                code -> code.return_()));
        Function<String, Optional<byte[]>> libraries =
                name -> name.equals(standIn) ? Optional.of(standInClass) : Optional.empty();
        Path fits = modJar(
                config("\"mixins\": [\"StandInMixin\"]"),
                Map.of("example/mixin/StandInMixin", libraryInjectMixin(standIn, "added()V")));
        assertEquals(List.of(), ForgeOnNeoForgeMixins.unfit(fits, GameSide.DEDICATED_SERVER, game(), libraries));
        Path lacks = modJar(
                config("\"mixins\": [\"StandInMixin\"]"),
                Map.of("example/mixin/StandInMixin", libraryInjectMixin(standIn, "removed()V")));
        List<String> problems = ForgeOnNeoForgeMixins.unfit(lacks, GameSide.DEDICATED_SERVER, game(), libraries);
        assertEquals(1, problems.size(), problems.toString());
        assertTrue(problems.getFirst().contains("removed"), problems.toString());
        assertFalse(problems.getFirst().contains("loader libraries"), problems.toString());
    }

    /**
     * ADR-0051 110, as fusion's forge.DatagenModLoaderMixin: Forge's DatagenModLoader runs only in a data run, which
     * Forge on NeoForge never starts, so a mixin into it loses the game nothing.
     */
    @Test
    void aTargetOnlyDataRunsUseIsNoReason() throws IOException {
        String library = "net/minecraftforge/data/loading/DatagenModLoader";
        byte[] libraryClass = ClassFile.of().build(ClassDesc.ofInternalName(library), type -> {});
        Path jar = modJar(
                config("\"mixins\": [\"LibraryMixin\"]"),
                Map.of("example/mixin/LibraryMixin", libraryInjectMixin(library, "begin()V")));
        assertEquals(
                List.of(),
                ForgeOnNeoForgeMixins.unfit(
                        jar,
                        GameSide.DEDICATED_SERVER,
                        game(),
                        name -> name.equals(library) ? Optional.of(libraryClass) : Optional.empty()));
    }

    /**
     * ADR-0051 26: a {@code @ModifyConstant} of a typed constant fits when the method has it and the handler takes and
     * returns its type (alone or with the method's leading parameters).
     */
    @Test
    void aModifyConstantOfAConstantTheMethodHasFits() throws IOException {
        Path jar = modJar(
                config("\"mixins\": [\"Mixin\"]"),
                Map.of(
                        "example/mixin/Mixin",
                        constantMixin(
                                MethodTypeDesc.of(
                                        ConstantDescs.CD_float, ConstantDescs.CD_float, ConstantDescs.CD_float),
                                AnnotationElement.of("floatValue", AnnotationValue.ofFloat(16.0f)))));
        assertEquals(List.of(), ForgeOnNeoForgeMixins.unfit(jar, GameSide.DEDICATED_SERVER, game()));
    }

    /** A constant the method does not load, or a handler of another type, leaves the mod out with what is wrong. */
    @Test
    void aModifyConstantThatDoesNotFitIsNamed() throws IOException {
        Path absent = modJar(
                config("\"mixins\": [\"Mixin\"]"),
                Map.of(
                        "example/mixin/Mixin",
                        constantMixin(
                                MethodTypeDesc.of(ConstantDescs.CD_float, ConstantDescs.CD_float),
                                AnnotationElement.of("floatValue", AnnotationValue.ofFloat(8.0f)))));
        assertEquals(
                List.of(
                        "example.mixins.json Mixin: @ModifyConstant constant 8.0 is not in net.minecraft.server.Server#range",
                        "example.mixins.json Mixin: @ModifyConstant finds 0 constant(s) in net.minecraft.server.Server,"
                                + " fewer than require 1"),
                ForgeOnNeoForgeMixins.unfit(absent, GameSide.DEDICATED_SERVER, game()));
        Path wrongType = modJar(
                config("\"mixins\": [\"Mixin\"]"),
                Map.of(
                        "example/mixin/Mixin",
                        constantMixin(
                                MethodTypeDesc.of(ConstantDescs.CD_int, ConstantDescs.CD_int),
                                AnnotationElement.of("floatValue", AnnotationValue.ofFloat(16.0f)))));
        List<String> problems = ForgeOnNeoForgeMixins.unfit(wrongType, GameSide.DEDICATED_SERVER, game());
        assertTrue(
                problems.contains("example.mixins.json Mixin: @ModifyConstant handler (I)I does not take and return F"
                        + " for net.minecraft.server.Server#range"),
                problems::toString);
    }

    /** What the check does not read of a constant (here {@code ordinal}) and a {@code require} above what is found. */
    @Test
    void aModifyConstantTheCheckDoesNotReadOrThatFindsTooFewIsNamed() throws IOException {
        Path ordinal = modJar(
                config("\"mixins\": [\"Mixin\"]"),
                Map.of(
                        "example/mixin/Mixin",
                        constantMixin(
                                MethodTypeDesc.of(ConstantDescs.CD_float, ConstantDescs.CD_float),
                                AnnotationElement.of("floatValue", AnnotationValue.ofFloat(16.0f)),
                                AnnotationElement.of("ordinal", AnnotationValue.ofInt(1)))));
        assertEquals(
                List.of("example.mixins.json Mixin: @ModifyConstant @Constant [floatValue, ordinal] is not checked"),
                ForgeOnNeoForgeMixins.unfit(ordinal, GameSide.DEDICATED_SERVER, game()));
        byte[] requireThree = ClassFile.of().build(ClassDesc.of("example.mixin.Mixin"), type -> {
            type.withFlags(ClassFile.ACC_PUBLIC | ClassFile.ACC_ABSTRACT);
            type.with(mixinAnnotation(SERVER));
            type.withMethod(
                    "modify",
                    MethodTypeDesc.of(ConstantDescs.CD_float, ConstantDescs.CD_float),
                    ClassFile.ACC_PRIVATE,
                    method -> method.with(RuntimeInvisibleAnnotationsAttribute.of(modifyConstant(
                                    AnnotationElement.of("require", AnnotationValue.ofInt(3)),
                                    AnnotationElement.of("floatValue", AnnotationValue.ofFloat(16.0f)))))
                            .withCode(code -> {
                                code.fload(1);
                                code.freturn();
                            }));
        });
        assertEquals(
                List.of("example.mixins.json Mixin: @ModifyConstant finds 2 constant(s) in net.minecraft.server.Server,"
                        + " fewer than require 3"),
                ForgeOnNeoForgeMixins.unfit(
                        modJar(config("\"mixins\": [\"Mixin\"]"), Map.of("example/mixin/Mixin", requireThree)),
                        GameSide.DEDICATED_SERVER,
                        game()));
    }

    /**
     * Mixin's limits are read: the configuration's {@code defaultRequire} (above what is found), {@code allow} (below
     * it), and a static handler for an instance method.
     */
    @Test
    void aModifyConstantOutsideMixinsLimitsIsNamed() throws IOException {
        byte[] plain = constantMixin(
                MethodTypeDesc.of(ConstantDescs.CD_float, ConstantDescs.CD_float),
                AnnotationElement.of("floatValue", AnnotationValue.ofFloat(16.0f)));
        assertEquals(
                List.of("example.mixins.json Mixin: @ModifyConstant finds 2 constant(s) in net.minecraft.server.Server,"
                        + " fewer than require 3"),
                ForgeOnNeoForgeMixins.unfit(
                        modJar(
                                config("\"injectors\": {\"defaultRequire\": 3}, \"mixins\": [\"Mixin\"]"),
                                Map.of("example/mixin/Mixin", plain)),
                        GameSide.DEDICATED_SERVER,
                        game()));
        byte[] allowOne = ClassFile.of().build(ClassDesc.of("example.mixin.Mixin"), type -> {
            type.withFlags(ClassFile.ACC_PUBLIC | ClassFile.ACC_ABSTRACT);
            type.with(mixinAnnotation(SERVER));
            type.withMethod(
                    "modify",
                    MethodTypeDesc.of(ConstantDescs.CD_float, ConstantDescs.CD_float),
                    ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC,
                    method -> method.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                                    ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/ModifyConstant;"),
                                    AnnotationElement.of(
                                            "method", AnnotationValue.ofArray(AnnotationValue.ofString("range"))),
                                    AnnotationElement.of("allow", AnnotationValue.ofInt(1)),
                                    AnnotationElement.of(
                                            "constant",
                                            AnnotationValue.ofArray(AnnotationValue.ofAnnotation(Annotation.of(
                                                    ClassDesc.ofDescriptor(
                                                            "Lorg/spongepowered/asm/mixin/injection/Constant;"),
                                                    AnnotationElement.of(
                                                            "floatValue", AnnotationValue.ofFloat(16.0f)))))))))
                            .withCode(code -> {
                                code.fload(0);
                                code.freturn();
                            }));
        });
        assertEquals(
                List.of(
                        "example.mixins.json Mixin: @ModifyConstant handler is static, unlike"
                                + " net.minecraft.server.Server#range",
                        "example.mixins.json Mixin: @ModifyConstant finds 2 constant(s) in net.minecraft.server.Server,"
                                + " more than allow 1"),
                ForgeOnNeoForgeMixins.unfit(
                        modJar(config("\"mixins\": [\"Mixin\"]"), Map.of("example/mixin/Mixin", allowOne)),
                        GameSide.DEDICATED_SERVER,
                        game()));
    }

    /** The local selectors of {@code @ModifyVariable} and a {@code @ModifyConstant} without a constant are not read. */
    @Test
    void modifyVariableAndModifyConstantAreNamed() throws IOException {
        Path jar = modJar(config("\"mixins\": [\"Modify\"]"), Map.of("example/mixin/Modify", mixin(SERVER, type -> {
            for (String injector : List.of("ModifyVariable", "ModifyConstant")) {
                type.withMethod(
                        "modify" + injector,
                        MethodTypeDesc.of(ConstantDescs.CD_int, ConstantDescs.CD_int),
                        ClassFile.ACC_PRIVATE,
                        method -> method.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                                        ClassDesc.ofDescriptor(
                                                "Lorg/spongepowered/asm/mixin/injection/" + injector + ";"),
                                        AnnotationElement.of(
                                                "method", AnnotationValue.ofArray(AnnotationValue.ofString("tick"))))))
                                .withCode(code -> {
                                    code.iload(1);
                                    code.ireturn();
                                }));
            }
        })));
        assertEquals(
                List.of(
                        "example.mixins.json Modify: @ModifyVariable without an @At is not checked",
                        "example.mixins.json Modify: @ModifyConstant without a @Constant is not checked"),
                ForgeOnNeoForgeMixins.unfit(jar, GameSide.DEDICATED_SERVER, game()));
    }

    @Test
    void aMissingConfigurationIsNamed() throws IOException {
        Path jar = modJar(null, Map.of());
        assertEquals(
                List.of("example.mixins.json is not in the jar"),
                ForgeOnNeoForgeMixins.unfit(jar, GameSide.DEDICATED_SERVER, game()));
    }

    @Test
    void aJarWithoutMixinConfigsFits() throws IOException {
        Path jar = directory.resolve("plain.jar");
        try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(jar))) {
            output.putNextEntry(new JarEntry("example/Mod.class"));
            output.write(ClassFile.of().build(ClassDesc.of("example.Mod"), type -> {}));
            output.closeEntry();
        }
        assertEquals(List.of(), ForgeOnNeoForgeMixins.unfit(jar, GameSide.DEDICATED_SERVER, game()));
    }

    /**
     * ADR-0051 36, as Iceberg's PlayerAdvancementsMixin: an @Inject at TAIL that captures the first local after the
     * method's parameters, by the local variable table of NeoForge's patched method.
     */
    @Test
    void capturedLocalsThatMatchTheTableFit() throws IOException {
        Path jar = modJar(
                config("\"mixins\": [\"Locals\"]"),
                Map.of("example/mixin/Locals", localsMixin(ConstantDescs.CD_boolean, "TAIL", "CAPTURE_FAILEXCEPTION")));
        assertEquals(List.of(), ForgeOnNeoForgeMixins.unfit(jar, GameSide.DEDICATED_SERVER, localsGame(true)));
    }

    @Test
    void capturedLocalsThatDoNotMatchAreNamed() throws IOException {
        Path jar = modJar(
                config("\"mixins\": [\"Locals\"]"),
                Map.of("example/mixin/Locals", localsMixin(ConstantDescs.CD_int, "RETURN", "CAPTURE_FAILHARD")));
        assertEquals(
                List.of(
                        "example.mixins.json Locals: @Inject captures [I] at RETURN of net.minecraft.server.Server#award,"
                                + " where the locals are [Z]"),
                ForgeOnNeoForgeMixins.unfit(jar, GameSide.DEDICATED_SERVER, localsGame(true)));
    }

    /** As SuperMartijn642's Core Lib: a capture at a call, before it and after it. */
    @Test
    void capturedLocalsAtACallAreChecked() throws IOException {
        Path before = modJar(
                config("\"mixins\": [\"Locals\"]"),
                Map.of("example/mixin/Locals", localsMixin(ConstantDescs.CD_boolean, "INVOKE", "CAPTURE_FAILHARD")));
        assertEquals(List.of(), ForgeOnNeoForgeMixins.unfit(before, GameSide.DEDICATED_SERVER, localsGame(true)));
        Path after = modJar(
                config("\"mixins\": [\"Locals\"]"),
                Map.of("example/mixin/Locals", localsMixin(ConstantDescs.CD_int, "INVOKE:AFTER", "CAPTURE_FAILHARD")));
        assertEquals(
                List.of("example.mixins.json Locals: @Inject captures [I] at INVOKE Ljava/lang/String;length()I (after)"
                        + " of net.minecraft.server.Server#award, where the locals are [Z]"),
                ForgeOnNeoForgeMixins.unfit(after, GameSide.DEDICATED_SERVER, localsGame(true)));
    }

    /** ADR-0051 162: a capture at a JUMP is compared at the branch Mixin finds by opcode and ordinal. */
    @Test
    void capturedLocalsAtAJumpAreComparedAtThatBranch() throws IOException {
        int ifeq = 153;
        int ifnull = 198;
        assertEquals(List.of(), jumpCapture(ConstantDescs.CD_boolean, ifeq));
        assertEquals(1, jumpCapture(ConstantDescs.CD_int, ifeq).size());
        assertEquals(
                List.of("example.mixins.json Locals: @Inject captures locals at a JUMP that"
                        + " net.minecraft.server.Server#award does not have"),
                jumpCapture(ConstantDescs.CD_boolean, ifnull));
    }

    private List<String> jumpCapture(ClassDesc local, int opcode) throws IOException {
        Path mod = modJar(
                config("\"mixins\": [\"Locals\"]"),
                Map.of("example/mixin/Locals", localsMixin(local, "JUMP:" + opcode, "CAPTURE_FAILSOFT")));
        return ForgeOnNeoForgeMixins.unfit(mod, GameSide.DEDICATED_SERVER, localsGame(true));
    }

    /**
     * A capture at INVOKE_STRING, PRINT, and a method without a local variable table are not read (ADR-0051 110: one at
     * INVOKE_ASSIGN is).
     */
    @Test
    void capturedLocalsTheCheckDoesNotReadAreNamed() throws IOException {
        Path assigned = modJar(
                config("\"mixins\": [\"Locals\"]"),
                Map.of(
                        "example/mixin/Locals",
                        localsMixin(ConstantDescs.CD_boolean, "INVOKE_ASSIGN", "CAPTURE_FAILHARD")));
        assertEquals(List.of(), ForgeOnNeoForgeMixins.unfit(assigned, GameSide.DEDICATED_SERVER, localsGame(true)));
        Path atCall = modJar(
                config("\"mixins\": [\"Locals\"]"),
                Map.of(
                        "example/mixin/Locals",
                        localsMixin(ConstantDescs.CD_boolean, "INVOKE_STRING", "CAPTURE_FAILHARD")));
        assertEquals(
                List.of("example.mixins.json Locals: @Inject captured locals are not checked"),
                ForgeOnNeoForgeMixins.unfit(atCall, GameSide.DEDICATED_SERVER, localsGame(true)));
        Path print = modJar(
                config("\"mixins\": [\"Locals\"]"),
                Map.of("example/mixin/Locals", localsMixin(ConstantDescs.CD_boolean, "TAIL", "PRINT")));
        assertEquals(
                List.of("example.mixins.json Locals: @Inject captured locals are not checked"),
                ForgeOnNeoForgeMixins.unfit(print, GameSide.DEDICATED_SERVER, localsGame(true)));
        Path noTable = modJar(
                config("\"mixins\": [\"Locals\"]"),
                Map.of("example/mixin/Locals", localsMixin(ConstantDescs.CD_boolean, "TAIL", "CAPTURE_FAILHARD")));
        assertEquals(
                List.of("example.mixins.json Locals: @Inject captured locals in net.minecraft.server.Server#award,"
                        + " which has no local variable table, are not checked"),
                ForgeOnNeoForgeMixins.unfit(noTable, GameSide.DEDICATED_SERVER, localsGame(false)));
    }

    /** ADR-0051 56, as Sound Physics Remastered's SoundSystemMixin before 26.3: a capture at a field access. */
    @Test
    void capturedLocalsAtAFieldAreChecked() throws IOException {
        Path jar = modJar(
                config("\"mixins\": [\"Locals\"]"),
                Map.of("example/mixin/Locals", localsMixin(ConstantDescs.CD_boolean, "FIELD", "CAPTURE_FAILHARD")));
        assertEquals(List.of(), ForgeOnNeoForgeMixins.unfit(jar, GameSide.DEDICATED_SERVER, localsGame(true)));
    }

    /**
     * ADR-0051 56, as Ping-Wheel's GuiMixin: an @Inject whose handler takes a local with MixinExtras' @Local, found as
     * Mixin's LocalVariableDiscriminator finds it: by name, or as the only local of its type.
     */
    @Test
    void aLocalSugarThatFindsItsLocalFits() throws IOException {
        for (String point : List.of("INVOKE", "INVOKE:AFTER", "FIELD")) {
            Path byName = modJar(
                    config("\"mixins\": [\"Locals\"]"),
                    Map.of("example/mixin/Locals", sugarMixin(ConstantDescs.CD_boolean, point, name("result"))));
            assertEquals(List.of(), ForgeOnNeoForgeMixins.unfit(byName, GameSide.DEDICATED_SERVER, localsGame(true)));
            Path implicit = modJar(
                    config("\"mixins\": [\"Locals\"]"),
                    Map.of("example/mixin/Locals", sugarMixin(ConstantDescs.CD_boolean, point)));
            assertEquals(List.of(), ForgeOnNeoForgeMixins.unfit(implicit, GameSide.DEDICATED_SERVER, localsGame(true)));
        }
        Path argument = modJar(
                config("\"mixins\": [\"Locals\"]"),
                Map.of("example/mixin/Locals", sugarMixin(ConstantDescs.CD_String, "HEAD", name("criterion"))));
        assertEquals(List.of(), ForgeOnNeoForgeMixins.unfit(argument, GameSide.DEDICATED_SERVER, localsGame(true)));
    }

    @Test
    void aLocalSugarThatFindsNoLocalIsNamed() throws IOException {
        Path byName = modJar(
                config("\"mixins\": [\"Locals\"]"),
                Map.of("example/mixin/Locals", sugarMixin(ConstantDescs.CD_boolean, "INVOKE", name("missing"))));
        assertEquals(
                List.of("example.mixins.json Locals: @Local Z (name [missing]) finds no local at INVOKE"
                        + " Ljava/lang/String;length()I of net.minecraft.server.Server#award, where the locals are"
                        + " [this:Lnet/minecraft/server/Server;, criterion:Ljava/lang/String;, result:Z], nor at any"
                        + " other point"),
                ForgeOnNeoForgeMixins.unfit(byName, GameSide.DEDICATED_SERVER, localsGame(true)));
        Path implicit = modJar(
                config("\"mixins\": [\"Locals\"]"),
                Map.of("example/mixin/Locals", sugarMixin(ConstantDescs.CD_boolean, "HEAD")));
        assertEquals(
                List.of(
                        "example.mixins.json Locals: @Local Z (implicit) finds 0 locals of its type at HEAD of"
                                + " net.minecraft.server.Server#award, where the locals are"
                                + " [this:Lnet/minecraft/server/Server;, criterion:Ljava/lang/String;], nor at any other point"),
                ForgeOnNeoForgeMixins.unfit(implicit, GameSide.DEDICATED_SERVER, localsGame(true)));
    }

    /**
     * ADR-0051 119, as Physics Mod's MixinGlCommandEncoder: MixinExtras drops each point where a @Local finds no local
     * and injects at the others, so a @Local that finds its local at one of two calls fits.
     */
    @Test
    void aLocalSugarThatFindsItsLocalAtOnePointOfTwoFits() throws IOException {
        Path byName = modJar(
                config("\"mixins\": [\"Locals\"]"),
                Map.of("example/mixin/Locals", sugarMixin(ConstantDescs.CD_boolean, "INVOKE", name("result"))));
        assertEquals(List.of(), ForgeOnNeoForgeMixins.unfit(byName, GameSide.DEDICATED_SERVER, twoCallsGame()));
        Path implicit = modJar(
                config("\"mixins\": [\"Locals\"]"),
                Map.of("example/mixin/Locals", sugarMixin(ConstantDescs.CD_boolean, "INVOKE")));
        assertEquals(List.of(), ForgeOnNeoForgeMixins.unfit(implicit, GameSide.DEDICATED_SERVER, twoCallsGame()));
        Path missing = modJar(
                config("\"mixins\": [\"Locals\"]"),
                Map.of("example/mixin/Locals", sugarMixin(ConstantDescs.CD_boolean, "INVOKE", name("missing"))));
        assertEquals(
                1,
                ForgeOnNeoForgeMixins.unfit(missing, GameSide.DEDICATED_SERVER, twoCallsGame())
                        .size());
    }

    /** {@code Server.award} calling {@code String.length()} before {@code result} is stored and again after. */
    private static java.util.function.Function<String, Optional<byte[]>> twoCallsGame() {
        byte[] server = ClassFile.of()
                .build(
                        SERVER_DESC,
                        type -> type.withMethodBody(
                                "award",
                                MethodTypeDesc.of(ConstantDescs.CD_boolean, ConstantDescs.CD_String),
                                ClassFile.ACC_PUBLIC,
                                code -> {
                                    java.lang.classfile.Label start = code.newLabel();
                                    java.lang.classfile.Label stored = code.newLabel();
                                    java.lang.classfile.Label end = code.newLabel();
                                    MethodTypeDesc length = MethodTypeDesc.of(ConstantDescs.CD_int);
                                    code.labelBinding(start);
                                    code.aload(1);
                                    code.invokevirtual(ConstantDescs.CD_String, "length", length);
                                    code.pop();
                                    code.iconst_0();
                                    code.istore(2);
                                    code.labelBinding(stored);
                                    code.aload(1);
                                    code.invokevirtual(ConstantDescs.CD_String, "length", length);
                                    code.pop();
                                    code.iload(2);
                                    code.ireturn();
                                    code.labelBinding(end);
                                    code.localVariable(0, "this", SERVER_DESC, start, end);
                                    code.localVariable(1, "criterion", ConstantDescs.CD_String, start, end);
                                    code.localVariable(2, "result", ConstantDescs.CD_boolean, stored, end);
                                }));
        return name -> name.equals(SERVER) ? Optional.of(server) : Optional.empty();
    }

    /** ADR-0051 56, as Sound Physics Remastered's SourceMixin: a @ModifyVariable of an argument at HEAD. */
    @Test
    void aModifyVariableOfAnArgumentIsChecked() throws IOException {
        // ADR-0051 96, as Physics Mod's MixinGuiRenderer: a static handler may modify an instance method's argument.
        Path staticHandler = modJar(
                config("\"mixins\": [\"Locals\"]"),
                Map.of(
                        "example/mixin/Locals",
                        modifyVariableMixin(ConstantDescs.CD_String, ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC)));
        assertEquals(
                List.of(), ForgeOnNeoForgeMixins.unfit(staticHandler, GameSide.DEDICATED_SERVER, localsGame(true)));
        Path fits = modJar(
                config("\"mixins\": [\"Locals\"]"),
                Map.of("example/mixin/Locals", modifyVariableMixin(ConstantDescs.CD_String)));
        assertEquals(List.of(), ForgeOnNeoForgeMixins.unfit(fits, GameSide.DEDICATED_SERVER, localsGame(true)));
        Path unfit = modJar(
                config("\"mixins\": [\"Locals\"]"),
                Map.of("example/mixin/Locals", modifyVariableMixin(ConstantDescs.CD_int)));
        assertEquals(
                List.of("example.mixins.json Locals: @ModifyVariable I (ordinal 0, argsOnly) finds no local at HEAD of"
                        + " net.minecraft.server.Server#award, where the locals are"
                        + " [this:Lnet/minecraft/server/Server;, criterion:Ljava/lang/String;]"),
                ForgeOnNeoForgeMixins.unfit(unfit, GameSide.DEDICATED_SERVER, localsGame(true)));
    }

    /**
     * ADR-0051 131, as Physics Mod's MixinLivingEntityRenderer: a @ModifyVariable at STORE counts each store of its
     * type whose slot the selector finds right after it.
     */
    @Test
    void aModifyVariableAtStoreFindsTheStoredLocal() throws IOException {
        Path fits = modJar(
                config("\"mixins\": [\"Locals\"]"),
                Map.of("example/mixin/Locals", storeMixin(ConstantDescs.CD_boolean, -1)));
        assertEquals(List.of(), ForgeOnNeoForgeMixins.unfit(fits, GameSide.DEDICATED_SERVER, twoCallsGame()));
        Path first = modJar(
                config("\"mixins\": [\"Locals\"]"),
                Map.of("example/mixin/Locals", storeMixin(ConstantDescs.CD_boolean, 0)));
        assertEquals(List.of(), ForgeOnNeoForgeMixins.unfit(first, GameSide.DEDICATED_SERVER, twoCallsGame()));
        Path second = modJar(
                config("\"mixins\": [\"Locals\"]"),
                Map.of("example/mixin/Locals", storeMixin(ConstantDescs.CD_boolean, 1)));
        assertEquals(
                List.of("example.mixins.json Locals: @ModifyVariable Z (ordinal 0) at STORE 1 finds 1 store(s) in"
                        + " net.minecraft.server.Server#award"),
                ForgeOnNeoForgeMixins.unfit(second, GameSide.DEDICATED_SERVER, twoCallsGame()));
        Path text = modJar(
                config("\"mixins\": [\"Locals\"]"),
                Map.of("example/mixin/Locals", storeMixin(ConstantDescs.CD_String, -1)));
        assertEquals(
                List.of("example.mixins.json Locals: @ModifyVariable Ljava/lang/String; (ordinal 0) at STORE finds 0"
                        + " store(s) in net.minecraft.server.Server#award"),
                ForgeOnNeoForgeMixins.unfit(text, GameSide.DEDICATED_SERVER, twoCallsGame()));
    }

    /**
     * ADR-0051 132: a method name without a descriptor or quantifier picks only the first method of that name, as
     * Physics Mod's "submit" picks LivingEntityRenderer's own method before the compiler's bridge.
     */
    @Test
    void aMethodNameSelectsOnlyTheFirstMethodOfThatName() throws IOException {
        Path store = modJar(
                config("\"mixins\": [\"Locals\"]"),
                Map.of("example/mixin/Locals", storeMixin(ConstantDescs.CD_boolean, -1)));
        assertEquals(List.of(), ForgeOnNeoForgeMixins.unfit(store, GameSide.DEDICATED_SERVER, overloadsGame(true)));
        assertEquals(
                List.of("example.mixins.json Locals: @ModifyVariable Z (ordinal 0) at STORE finds 0 store(s) in"
                        + " net.minecraft.server.Server#award"),
                ForgeOnNeoForgeMixins.unfit(store, GameSide.DEDICATED_SERVER, overloadsGame(false)));
    }

    /**
     * ADR-0051 169: {@code award*} names every method called award, whichever comes first; the ones that store nothing
     * of the type get no injection. With no store in any of them, or no such method, the mixin does not fit.
     */
    @Test
    void aStarAfterTheMethodNameSelectsEveryMethodOfThatName() throws IOException {
        Path store = modJar(
                config("\"mixins\": [\"Locals\"]"),
                Map.of("example/mixin/Locals", storeMixin(ConstantDescs.CD_boolean, -1, "award*")));
        assertEquals(List.of(), ForgeOnNeoForgeMixins.unfit(store, GameSide.DEDICATED_SERVER, overloadsGame(true)));
        assertEquals(List.of(), ForgeOnNeoForgeMixins.unfit(store, GameSide.DEDICATED_SERVER, overloadsGame(false)));
        Path text = modJar(
                config("\"mixins\": [\"Locals\"]"),
                Map.of("example/mixin/Locals", storeMixin(ConstantDescs.CD_String, -1, "award*")));
        assertEquals(
                List.of("example.mixins.json Locals: @ModifyVariable Ljava/lang/String; (ordinal 0) at STORE finds no"
                        + " store in net.minecraft.server.Server#award*"),
                ForgeOnNeoForgeMixins.unfit(text, GameSide.DEDICATED_SERVER, overloadsGame(true)));
        Path prefix = modJar(
                config("\"mixins\": [\"Locals\"], \"injectors\": {\"defaultRequire\": 1}"),
                Map.of("example/mixin/Locals", storeMixin(ConstantDescs.CD_boolean, -1, "awa*")));
        assertEquals(
                List.of("example.mixins.json Locals: @ModifyVariable method awa* is not in"
                        + " net.minecraft.server.Server"),
                ForgeOnNeoForgeMixins.unfit(prefix, GameSide.DEDICATED_SERVER, overloadsGame(true)));
    }

    /**
     * {@code Server} with {@code award(String)} storing a boolean local and {@code award(int)} storing none, the one
     * storing first when {@code storeFirst}.
     */
    private static java.util.function.Function<String, Optional<byte[]>> overloadsGame(boolean storeFirst) {
        java.util.function.Consumer<java.lang.classfile.ClassBuilder> stores = type -> type.withMethodBody(
                "award",
                MethodTypeDesc.of(ConstantDescs.CD_boolean, ConstantDescs.CD_String),
                ClassFile.ACC_PUBLIC,
                code -> {
                    java.lang.classfile.Label start = code.newLabel();
                    java.lang.classfile.Label stored = code.newLabel();
                    java.lang.classfile.Label end = code.newLabel();
                    code.labelBinding(start);
                    code.iconst_1();
                    code.istore(2);
                    code.labelBinding(stored);
                    code.iload(2);
                    code.ireturn();
                    code.labelBinding(end);
                    code.localVariable(0, "this", SERVER_DESC, start, end);
                    code.localVariable(1, "criterion", ConstantDescs.CD_String, start, end);
                    code.localVariable(2, "result", ConstantDescs.CD_boolean, stored, end);
                });
        java.util.function.Consumer<java.lang.classfile.ClassBuilder> plain = type -> type.withMethodBody(
                "award",
                MethodTypeDesc.of(ConstantDescs.CD_boolean, ConstantDescs.CD_int),
                ClassFile.ACC_PUBLIC,
                code -> {
                    java.lang.classfile.Label start = code.newLabel();
                    java.lang.classfile.Label end = code.newLabel();
                    code.labelBinding(start);
                    code.iconst_0();
                    code.ireturn();
                    code.labelBinding(end);
                    code.localVariable(0, "this", SERVER_DESC, start, end);
                    code.localVariable(1, "points", ConstantDescs.CD_int, start, end);
                });
        byte[] server = ClassFile.of().build(SERVER_DESC, type -> {
            (storeFirst ? stores : plain).accept(type);
            (storeFirst ? plain : stores).accept(type);
        });
        return name -> name.equals(SERVER) ? Optional.of(server) : Optional.empty();
    }

    /** {@code @ModifyVariable(method = "award", at = @At(value = "STORE", ordinal = at), ordinal = 0)} of {@code type}. */
    private static byte[] storeMixin(ClassDesc type, int at) {
        return storeMixin(type, at, "award");
    }

    private static byte[] storeMixin(ClassDesc type, int at, String method) {
        List<AnnotationElement> point = new java.util.ArrayList<>();
        point.add(AnnotationElement.ofString("value", "STORE"));
        if (at >= 0) {
            point.add(AnnotationElement.ofInt("ordinal", at));
        }
        return modifyVariableMixin(type, point, method);
    }

    /**
     * ADR-0051 M4, as Shoulder Surfing's CameraMixin: a @ModifyVariable at TAIL moved back by instructions finds its
     * local there; a move over a label is not read, as Mixin counts labels too.
     */
    @Test
    void aModifyVariableShiftedFromTheReturnIsChecked() throws IOException {
        Path fits = modJar(
                config("\"mixins\": [\"Locals\"]"),
                Map.of("example/mixin/Locals", shiftedMixin(ConstantDescs.CD_boolean, -2)));
        assertEquals(List.of(), ForgeOnNeoForgeMixins.unfit(fits, GameSide.DEDICATED_SERVER, twoCallsGame()));
        Path overALabel = modJar(
                config("\"mixins\": [\"Locals\"]"),
                Map.of("example/mixin/Locals", shiftedMixin(ConstantDescs.CD_boolean, -5)));
        assertEquals(
                List.of("example.mixins.json Locals: @ModifyVariable at TAIL shifted by -5 in"
                        + " net.minecraft.server.Server#award is not checked"),
                ForgeOnNeoForgeMixins.unfit(overALabel, GameSide.DEDICATED_SERVER, twoCallsGame()));
        Path tooFar = modJar(
                config("\"mixins\": [\"Locals\"]"),
                Map.of("example/mixin/Locals", shiftedMixin(ConstantDescs.CD_boolean, 6)));
        assertEquals(
                1,
                ForgeOnNeoForgeMixins.unfit(tooFar, GameSide.DEDICATED_SERVER, twoCallsGame())
                        .size());
    }

    private static byte[] shiftedMixin(ClassDesc type, int by) {
        return modifyVariableMixin(
                type,
                List.of(
                        AnnotationElement.ofString("value", "TAIL"),
                        AnnotationElement.of(
                                "shift",
                                AnnotationValue.ofEnum(
                                        ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/At$Shift;"),
                                        "BY")),
                        AnnotationElement.ofInt("by", by)),
                "award");
    }

    /** {@code @ModifyVariable(method = method, at = @At(point), ordinal = 0)} of {@code type}. */
    private static byte[] modifyVariableMixin(ClassDesc type, List<AnnotationElement> point, String method) {
        return mixin(
                SERVER,
                members -> members.withMethod(
                        "modify",
                        MethodTypeDesc.of(type, type),
                        ClassFile.ACC_PRIVATE,
                        builder -> builder.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                                        ClassDesc.ofDescriptor(
                                                "Lorg/spongepowered/asm/mixin/injection/ModifyVariable;"),
                                        AnnotationElement.of(
                                                "method", AnnotationValue.ofArray(AnnotationValue.ofString(method))),
                                        AnnotationElement.of(
                                                "at",
                                                AnnotationValue.ofAnnotation(
                                                        Annotation.of(ClassDesc.ofDescriptor(AT), point))),
                                        AnnotationElement.ofInt("ordinal", 0))))
                                .withCode(code -> {
                                    if (type.equals(ConstantDescs.CD_boolean)) {
                                        code.iload(1);
                                        code.ireturn();
                                    } else {
                                        code.aload(1);
                                        code.areturn();
                                    }
                                })));
    }

    /** A @Local with an element the check does not read, or on a @Redirect, is still named. */
    @Test
    void localSugarTheCheckDoesNotReadIsNamed() throws IOException {
        Path print = modJar(
                config("\"mixins\": [\"Locals\"]"),
                Map.of(
                        "example/mixin/Locals",
                        sugarMixin(
                                ConstantDescs.CD_boolean,
                                "INVOKE",
                                AnnotationElement.of("print", AnnotationValue.ofBoolean(true)))));
        assertEquals(
                List.of("example.mixins.json Locals: @Local (MixinExtras) is not checked"),
                ForgeOnNeoForgeMixins.unfit(print, GameSide.DEDICATED_SERVER, localsGame(true)));
    }

    private static final String SCORE = "Lnet/minecraft/server/Server;score(Ljava/lang/String;)I";
    private static final String PARSE = "Ljava/lang/Integer;parseInt(Ljava/lang/String;)I";
    private static final String RESOLVER = "/^lambda\\$createResolver\\$.*/";
    private static final ClassDesc OPERATION =
            ClassDesc.ofDescriptor("Lcom/llamalad7/mixinextras/injector/wrapoperation/Operation;");

    /**
     * ADR-0051 59, as TerraBlender's MixinMultiNoiseBiomeSource on 26.3: a @WrapOperation of a call in a lambda named by
     * a pattern, whose handler takes the receiver, the argument, the Operation and two int arguments of the lambda with
     * @Local(argsOnly); and one of a static call in a static lambda.
     */
    @Test
    void aWrapOperationThatFitsTheCallFits() throws IOException {
        Path instance = modJar(
                config("\"mixins\": [\"Wrap\"]"),
                Map.of("example/mixin/Wrap", wrapMixin(RESOLVER, SCORE, false, 0, 1)));
        assertEquals(List.of(), ForgeOnNeoForgeMixins.unfit(instance, GameSide.DEDICATED_SERVER, wrapGame()));
        Path staticCall = modJar(
                config("\"mixins\": [\"Wrap\"]"),
                Map.of("example/mixin/Wrap", wrapMixin("/^lambda\\$static\\$/", PARSE, true)));
        assertEquals(List.of(), ForgeOnNeoForgeMixins.unfit(staticCall, GameSide.DEDICATED_SERVER, wrapGame()));
    }

    @Test
    void aWrapOperationThatDoesNotFitIsNamed() throws IOException {
        String prefix = "example.mixins.json Wrap: @WrapOperation ";
        assertEquals(
                List.of(
                        prefix + "method /^lambda\\$missing\\$/ is not in net.minecraft.server.Server",
                        prefix + "at INVOKE " + SCORE
                                + " finds 0 instruction(s) in net.minecraft.server.Server, fewer than require 1"),
                wrapUnfit(wrapMixin("/^lambda\\$missing\\$/", SCORE, false, 0)));
        assertEquals(
                List.of(prefix + "at INVOKE " + PARSE
                        + " finds 0 instruction(s) in net.minecraft.server.Server, fewer than require 1"),
                wrapUnfit(wrapMixin(RESOLVER, PARSE, false)));
        assertEquals(
                List.of("example.mixins.json Wrap: @Local I (ordinal 2, argsOnly) finds no local at INVOKE " + SCORE
                        + " of net.minecraft.server.Server#lambda$createResolver$0, where the locals are"
                        + " [?:Lnet/minecraft/server/Server;, ?:Ljava/lang/String;, ?:I, ?:I], nor at any other"
                        + " point"),
                wrapUnfit(wrapMixin(RESOLVER, SCORE, false, 2)));
        assertEquals(
                List.of(prefix + "handler is not static, unlike net.minecraft.server.Server#lambda$static$0"),
                wrapUnfit(wrapMixin("/^lambda\\$static\\$/", PARSE, false)));
        assertEquals(
                List.of(prefix
                        + "handler (Ljava/lang/String;Lcom/llamalad7/mixinextras/injector/wrapoperation/Operation;)I"
                        + " does not take [Lnet/minecraft/server/Server;, Ljava/lang/String;,"
                        + " Lcom/llamalad7/mixinextras/injector/wrapoperation/Operation;] (then leading arguments of"
                        + " the method) and return I for"
                        + " net.minecraft.server.Server#lambda$createResolver$0"),
                wrapUnfit(wrapMixin(RESOLVER, SCORE, true)));
        assertEquals(
                List.of(prefix + "at INVOKE " + SCORE
                        + " finds 0 instruction(s) in net.minecraft.server.Server, fewer than require 1"),
                wrapUnfit(wrapMixin(RESOLVER, SCORE, false, AnnotationElement.ofInt("ordinal", 1))));
    }

    /**
     * ADR-0051 91, as GeckoLib's client mixins: a @WrapWithCondition of a void call, whose handler takes the receiver
     * and the arguments and returns boolean; a @WrapMethod, whose handler takes the method's parameters and an Operation;
     * a @WrapOperation of a constructor call (NEW), whose handler takes the arguments and an Operation.
     */
    @Test
    void wrapWithConditionWrapMethodAndAWrappedConstructorAreChecked() throws IOException {
        String condition = "Lcom/llamalad7/mixinextras/injector/v2/WrapWithCondition;";
        String wrapMethod = "Lcom/llamalad7/mixinextras/injector/wrapmethod/WrapMethod;";
        String tickConnection = "Lnet/minecraft/server/Server;tickConnection()V";
        assertEquals(
                List.of(),
                extrasUnfit(
                        game(),
                        condition,
                        "tick",
                        at("INVOKE", tickConnection),
                        MethodTypeDesc.of(ConstantDescs.CD_boolean, SERVER_DESC)));
        assertEquals(
                List.of("example.mixins.json Extras: @WrapWithCondition handler (Lnet/minecraft/server/Server;)V does"
                        + " not take [Lnet/minecraft/server/Server;] (then leading arguments of the method) and return Z"
                        + " for net.minecraft.server.Server#tick"),
                extrasUnfit(
                        game(),
                        condition,
                        "tick",
                        at("INVOKE", tickConnection),
                        MethodTypeDesc.of(ConstantDescs.CD_void, SERVER_DESC)));
        assertEquals(
                List.of("example.mixins.json Extras: @WrapWithCondition at INVOKE " + tickConnection
                        + " finds 0 instruction(s) in net.minecraft.server.Server, fewer than require 1"),
                extrasUnfit(
                        game(),
                        condition,
                        "save",
                        at("INVOKE", tickConnection),
                        MethodTypeDesc.of(ConstantDescs.CD_boolean, SERVER_DESC)));
        assertEquals(
                List.of(),
                extrasUnfit(
                        game(),
                        wrapMethod,
                        "range(F)F",
                        null,
                        MethodTypeDesc.of(ConstantDescs.CD_float, ConstantDescs.CD_float, OPERATION)));
        assertEquals(
                List.of("example.mixins.json Extras: @WrapMethod handler"
                        + " (Lcom/llamalad7/mixinextras/injector/wrapoperation/Operation;)F does not take [F,"
                        + " Lcom/llamalad7/mixinextras/injector/wrapoperation/Operation;] and return F for"
                        + " net.minecraft.server.Server#range"),
                extrasUnfit(
                        game(), wrapMethod, "range(F)F", null, MethodTypeDesc.of(ConstantDescs.CD_float, OPERATION)));
        assertEquals(
                List.of(
                        "example.mixins.json Extras: @WrapMethod method missing is not in net.minecraft.server.Server",
                        "example.mixins.json Extras: @WrapMethod finds 0 method(s) in net.minecraft.server.Server,"
                                + " fewer than require 1"),
                extrasUnfit(
                        game(), wrapMethod, "missing()V", null, MethodTypeDesc.of(ConstantDescs.CD_void, OPERATION)));
        ClassDesc builder = ClassDesc.of("java.lang.StringBuilder");
        byte[] maker = ClassFile.of()
                .build(
                        SERVER_DESC,
                        type -> type.withMethodBody(
                                "make", MethodTypeDesc.of(ConstantDescs.CD_Object), ClassFile.ACC_PUBLIC, code -> {
                                    code.new_(builder);
                                    code.dup();
                                    code.ldc("x");
                                    code.invokespecial(
                                            builder,
                                            "<init>",
                                            MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_String));
                                    code.areturn();
                                }));
        java.util.function.Function<String, Optional<byte[]>> makerGame =
                name -> name.equals(SERVER) ? Optional.of(maker) : Optional.empty();
        String wrapOperation = "Lcom/llamalad7/mixinextras/injector/wrapoperation/WrapOperation;";
        assertEquals(
                List.of(),
                extrasUnfit(
                        makerGame,
                        wrapOperation,
                        "make",
                        at("NEW", "(Ljava/lang/String;)Ljava/lang/StringBuilder;"),
                        MethodTypeDesc.of(builder, ConstantDescs.CD_String, OPERATION)));
        assertEquals(
                List.of("example.mixins.json Extras: @WrapOperation at NEW (I)Ljava/lang/StringBuilder; finds 0"
                        + " instruction(s) in net.minecraft.server.Server, fewer than require 1"),
                extrasUnfit(
                        makerGame,
                        wrapOperation,
                        "make",
                        at("NEW", "(I)Ljava/lang/StringBuilder;"),
                        MethodTypeDesc.of(builder, ConstantDescs.CD_int, OPERATION)));
    }

    private static Annotation at(String point, String target) {
        return Annotation.of(
                ClassDesc.ofDescriptor(AT),
                AnnotationElement.ofString("value", point),
                AnnotationElement.ofString("target", target));
    }

    /** The problems of a mixin of {@code Server} with one MixinExtras {@code injector} on a handler {@code wrap}. */
    private List<String> extrasUnfit(
            java.util.function.Function<String, Optional<byte[]>> game,
            String injector,
            String method,
            Annotation at,
            MethodTypeDesc handler)
            throws IOException {
        List<AnnotationElement> elements = new java.util.ArrayList<>();
        elements.add(AnnotationElement.of("method", AnnotationValue.ofArray(AnnotationValue.ofString(method))));
        if (at != null) {
            elements.add(AnnotationElement.of("at", AnnotationValue.ofArray(AnnotationValue.ofAnnotation(at))));
        }
        Path jar = modJar(
                config("\"mixins\": [\"Extras\"]"),
                Map.of(
                        "example/mixin/Extras",
                        mixin(
                                SERVER,
                                type -> type.withMethod(
                                        "wrap",
                                        handler,
                                        ClassFile.ACC_PRIVATE,
                                        builder -> builder.with(RuntimeInvisibleAnnotationsAttribute.of(
                                                        Annotation.of(ClassDesc.ofDescriptor(injector), elements)))
                                                .withCode(code -> {
                                                    code.aconst_null();
                                                    code.athrow();
                                                })))));
        return ForgeOnNeoForgeMixins.unfit(jar, GameSide.DEDICATED_SERVER, game);
    }

    /** What the @WrapOperation check does not read: other elements, several patterns, a call without its owner. */
    @Test
    void aWrapOperationTheCheckDoesNotReadIsNamed() throws IOException {
        String prefix = "example.mixins.json Wrap: @WrapOperation ";
        assertEquals(
                List.of(prefix + "expect is not checked"),
                wrapUnfit(wrapMixin(RESOLVER, SCORE, false, List.of(AnnotationElement.ofInt("expect", 2)), List.of())));
        // A keyed pattern is read as a plain name, as for the other injectors, and no method has it.
        assertEquals(
                List.of(
                        prefix + "method name=/^lambda/ is not in net.minecraft.server.Server",
                        prefix + "at INVOKE " + SCORE
                                + " finds 0 instruction(s) in net.minecraft.server.Server, fewer than require 1"),
                wrapUnfit(wrapMixin("name=/^lambda/", SCORE, false)));
        assertEquals(
                List.of(prefix + "method /^lambda/desc=/I/ is not checked"),
                wrapUnfit(wrapMixin("/^lambda/desc=/I/", SCORE, false)));
        assertEquals(
                List.of(prefix + "at INVOKE score is not checked"), wrapUnfit(wrapMixin(RESOLVER, "score", false)));
        byte[] withoutAt = mixin(
                SERVER,
                type -> type.withMethod(
                        "wrap",
                        MethodTypeDesc.of(ConstantDescs.CD_void),
                        ClassFile.ACC_PRIVATE,
                        method -> method.with(
                                        RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(ClassDesc.ofDescriptor(
                                                "Lcom/llamalad7/mixinextras/injector/wrapoperation/WrapOperation;"))))
                                .withCode(code -> code.return_())));
        assertEquals(List.of(prefix + "without one @At is not checked"), wrapUnfit(withoutAt));
    }

    private List<String> wrapUnfit(byte[] mixin) throws IOException {
        Path jar = modJar(config("\"mixins\": [\"Wrap\"]"), Map.of("example/mixin/Wrap", mixin));
        return ForgeOnNeoForgeMixins.unfit(jar, GameSide.DEDICATED_SERVER, wrapGame());
    }

    /**
     * The game: {@code Server} with {@code score(String)I}, an instance lambda {@code lambda$createResolver$0(String, int,
     * int)I} calling it once, and a static lambda {@code lambda$static$0(String)I} calling {@code Integer.parseInt}; no
     * local variable tables.
     */
    private static java.util.function.Function<String, Optional<byte[]>> wrapGame() {
        MethodTypeDesc score = MethodTypeDesc.of(ConstantDescs.CD_int, ConstantDescs.CD_String);
        byte[] server = ClassFile.of().build(SERVER_DESC, type -> {
            type.withMethodBody("score", score, ClassFile.ACC_PUBLIC, code -> {
                code.iconst_0();
                code.ireturn();
            });
            type.withMethodBody(
                    "lambda$createResolver$0",
                    MethodTypeDesc.of(
                            ConstantDescs.CD_int, ConstantDescs.CD_String, ConstantDescs.CD_int, ConstantDescs.CD_int),
                    ClassFile.ACC_PRIVATE | ClassFile.ACC_SYNTHETIC,
                    code -> {
                        code.aload(0);
                        code.aload(1);
                        code.invokevirtual(SERVER_DESC, "score", score);
                        code.ireturn();
                    });
            type.withMethodBody(
                    "lambda$static$0",
                    score,
                    ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC | ClassFile.ACC_SYNTHETIC,
                    code -> {
                        code.aload(0);
                        code.invokestatic(ClassDesc.of("java.lang.Integer"), "parseInt", score);
                        code.ireturn();
                    });
            type.withField("ticks", ConstantDescs.CD_int, ClassFile.ACC_PRIVATE);
            type.withMethodBody("read", MethodTypeDesc.of(ConstantDescs.CD_int), ClassFile.ACC_PUBLIC, code -> {
                code.aload(0);
                code.getfield(SERVER_DESC, "ticks", ConstantDescs.CD_int);
                code.ireturn();
            });
            // A write of the field, then a read.
            type.withMethodBody("write", MethodTypeDesc.of(ConstantDescs.CD_void), ClassFile.ACC_PUBLIC, code -> {
                code.aload(0);
                code.iconst_1();
                code.putfield(SERVER_DESC, "ticks", ConstantDescs.CD_int);
                code.aload(0);
                code.getfield(SERVER_DESC, "ticks", ConstantDescs.CD_int);
                code.pop();
                code.return_();
            });
        });
        return name -> name.equals(SERVER) ? Optional.of(server) : Optional.empty();
    }

    private static final String TICKS = "Lnet/minecraft/server/Server;ticks:I";

    /**
     * ADR-0051 59, as TerraBlender's MixinChunkGeneratorBiomeSource on 26.3: a @ModifyExpressionValue of a field read,
     * and of a call's value; its handler takes and returns the value's type.
     */
    @Test
    void aModifyExpressionValueOfAValueFits() throws IOException {
        assertEquals(List.of(), wrapUnfit(expressionMixin("read", "FIELD", TICKS, ConstantDescs.CD_int)));
        assertEquals(List.of(), wrapUnfit(expressionMixin(RESOLVER, "INVOKE", SCORE, ConstantDescs.CD_int)));
        // The second access of the field in write is its read.
        assertEquals(
                List.of(),
                wrapUnfit(expressionMixin(
                        "write", "FIELD", TICKS, ConstantDescs.CD_int, AnnotationElement.ofInt("ordinal", 1))));
    }

    @Test
    void aModifyExpressionValueThatDoesNotFitIsNamed() throws IOException {
        String prefix = "example.mixins.json Wrap: @ModifyExpressionValue ";
        // MixinExtras refuses an instruction without a value: here the write of the field.
        assertEquals(
                List.of(prefix + "at FIELD " + TICKS + " selects an instruction without a value in"
                        + " net.minecraft.server.Server#write"),
                wrapUnfit(expressionMixin("write", "FIELD", TICKS, ConstantDescs.CD_int)));
        assertEquals(
                List.of(prefix + "handler (J)J does not take [I] (then leading arguments of the method) and return I"
                        + " for net.minecraft.server.Server#read"),
                wrapUnfit(expressionMixin("read", "FIELD", TICKS, ConstantDescs.CD_long)));
        assertEquals(
                List.of(prefix + "at FIELD " + TICKS
                        + " finds 0 instruction(s) in net.minecraft.server.Server, fewer than require 1"),
                wrapUnfit(expressionMixin(RESOLVER, "FIELD", TICKS, ConstantDescs.CD_int)));
        assertEquals(
                // ADR-0051 110: read now; read() makes no new Server.
                List.of(prefix + "at NEW Lnet/minecraft/server/Server; finds 0 instruction(s) in"
                        + " net.minecraft.server.Server, fewer than require 1"),
                wrapUnfit(expressionMixin("read", "NEW", "Lnet/minecraft/server/Server;", SERVER_DESC)));
        // A handler that takes arguments the method does not lead with.
        assertEquals(
                List.of(prefix + "handler (II)I does not take [I] (then leading arguments of the method) and return I"
                        + " for net.minecraft.server.Server#lambda$createResolver$0"),
                wrapUnfit(expressionMixin(
                        RESOLVER, "INVOKE", SCORE, ConstantDescs.CD_int, List.of(ConstantDescs.CD_int))));
    }

    /**
     * ADR-0051 59, as GlitchCore's MixinBlockTransformer: require and allow count the injections into the target class
     * over every method the selectors name, and a handler may take the method's leading arguments after the value.
     */
    @Test
    void anExpressionInjectorsCountAndCapturedArgumentsAreChecked() throws IOException {
        String prefix = "example.mixins.json Wrap: @ModifyExpressionValue ";
        // read has the field read, write has it at ordinal 1 only; allow 2 and require 2 hold over both.
        byte[] both = expressionMixin(
                List.of("read", "write"),
                "FIELD",
                TICKS,
                ConstantDescs.CD_int,
                List.of(),
                List.of(AnnotationElement.ofInt("require", 2), AnnotationElement.ofInt("allow", 2)),
                AnnotationElement.ofInt("ordinal", 1));
        // ordinal 1 is not in read: one injection, into write.
        assertEquals(
                List.of(prefix + "at FIELD " + TICKS + " finds 1 instruction(s) in net.minecraft.server.Server,"
                        + " fewer than require 2"),
                wrapUnfit(both));
        byte[] allowNone = expressionMixin(
                List.of("read"),
                "FIELD",
                TICKS,
                ConstantDescs.CD_int,
                List.of(),
                List.of(AnnotationElement.ofInt("allow", 0)));
        assertEquals(
                List.of(prefix + "at FIELD " + TICKS + " finds 1 instruction(s) in net.minecraft.server.Server,"
                        + " more than allow 0"),
                wrapUnfit(allowNone));
        byte[] requireNone = expressionMixin(
                List.of("read", RESOLVER),
                "FIELD",
                TICKS,
                ConstantDescs.CD_int,
                List.of(),
                List.of(AnnotationElement.ofInt("allow", 1)));
        assertEquals(List.of(), wrapUnfit(requireNone));
        // The lambda's leading argument, a String, after the value.
        assertEquals(
                List.of(),
                wrapUnfit(expressionMixin(
                        RESOLVER, "INVOKE", SCORE, ConstantDescs.CD_int, List.of(ConstantDescs.CD_String))));
    }

    /**
     * {@code @ModifyExpressionValue(method = method, at = @At(value = point, target = member, ...))} with a non-static
     * handler {@code (type)type}.
     */
    private static byte[] expressionMixin(
            String method, String point, String member, ClassDesc type, AnnotationElement... atElements) {
        return expressionMixin(List.of(method), point, member, type, List.of(), List.of(), atElements);
    }

    private static byte[] expressionMixin(
            String method, String point, String member, ClassDesc type, List<ClassDesc> captured) {
        return expressionMixin(List.of(method), point, member, type, captured, List.of());
    }

    /**
     * {@code @ModifyExpressionValue(method = methods, at = @At(value = point, target = member, atElements...),
     * injectorElements...)} with a non-static handler {@code (type, captured...)type}.
     */
    private static byte[] expressionMixin(
            List<String> methods,
            String point,
            String member,
            ClassDesc type,
            List<ClassDesc> captured,
            List<AnnotationElement> injectorElements,
            AnnotationElement... atElements) {
        List<ClassDesc> parameters = new java.util.ArrayList<>(List.of(type));
        parameters.addAll(captured);
        List<AnnotationElement> injector = new java.util.ArrayList<>();
        injector.add(AnnotationElement.of(
                "method",
                AnnotationValue.ofArray(
                        methods.stream().map(AnnotationValue::ofString).toArray(AnnotationValue[]::new))));
        List<AnnotationElement> at = new java.util.ArrayList<>();
        at.add(AnnotationElement.ofString("value", point));
        at.add(AnnotationElement.ofString("target", member));
        at.addAll(List.of(atElements));
        injector.add(AnnotationElement.of(
                "at",
                AnnotationValue.ofArray(AnnotationValue.ofAnnotation(Annotation.of(ClassDesc.ofDescriptor(AT), at)))));
        injector.addAll(injectorElements);
        return mixin(
                SERVER,
                members -> members.withMethod(
                        "modify",
                        MethodTypeDesc.of(type, parameters),
                        ClassFile.ACC_PRIVATE,
                        builder -> builder.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                                        ClassDesc.ofDescriptor(
                                                "Lcom/llamalad7/mixinextras/injector/ModifyExpressionValue;"),
                                        injector)))
                                .withCode(code -> {
                                    if (type.equals(ConstantDescs.CD_int)) {
                                        code.iload(1);
                                        code.ireturn();
                                    } else if (type.equals(ConstantDescs.CD_long)) {
                                        code.lload(1);
                                        code.lreturn();
                                    } else {
                                        code.aload(1);
                                        code.areturn();
                                    }
                                })));
    }

    private static byte[] wrapMixin(String method, String call, boolean staticHandler, int... argumentOrdinals) {
        return wrapMixin(method, call, staticHandler, List.of(), List.of(), argumentOrdinals);
    }

    private static byte[] wrapMixin(String method, String call, boolean staticHandler, AnnotationElement atElement) {
        return wrapMixin(method, call, staticHandler, List.of(), List.of(atElement));
    }

    /**
     * {@code @WrapOperation(method = method, at = @At(value = "INVOKE", target = call))} with a handler {@code ([Server,]
     * String, Operation, @Local(argsOnly = true, ordinal = o) int...)I}: without the receiver when {@code
     * staticHandler}.
     */
    private static byte[] wrapMixin(
            String method,
            String call,
            boolean staticHandler,
            List<AnnotationElement> injectorElements,
            List<AnnotationElement> atElements,
            int... argumentOrdinals) {
        List<ClassDesc> parameters = new java.util.ArrayList<>();
        List<List<Annotation>> annotations = new java.util.ArrayList<>();
        if (!staticHandler) {
            parameters.add(SERVER_DESC);
            annotations.add(List.of());
        }
        parameters.add(ConstantDescs.CD_String);
        parameters.add(OPERATION);
        annotations.add(List.of());
        annotations.add(List.of());
        for (int ordinal : argumentOrdinals) {
            parameters.add(ConstantDescs.CD_int);
            annotations.add(List.of(Annotation.of(
                    ClassDesc.ofDescriptor("Lcom/llamalad7/mixinextras/sugar/Local;"),
                    AnnotationElement.ofBoolean("argsOnly", true),
                    AnnotationElement.ofInt("ordinal", ordinal))));
        }
        List<AnnotationElement> at = new java.util.ArrayList<>();
        at.add(AnnotationElement.ofString("value", "INVOKE"));
        at.add(AnnotationElement.ofString("target", call));
        at.addAll(atElements);
        List<AnnotationElement> injector = new java.util.ArrayList<>();
        injector.add(AnnotationElement.of("method", AnnotationValue.ofArray(AnnotationValue.ofString(method))));
        injector.add(AnnotationElement.of(
                "at",
                AnnotationValue.ofArray(AnnotationValue.ofAnnotation(Annotation.of(ClassDesc.ofDescriptor(AT), at)))));
        injector.addAll(injectorElements);
        return mixin(
                SERVER,
                type -> type.withMethod(
                        "wrap",
                        MethodTypeDesc.of(ConstantDescs.CD_int, parameters),
                        ClassFile.ACC_PRIVATE | (staticHandler ? ClassFile.ACC_STATIC : 0),
                        builder -> builder.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                                        ClassDesc.ofDescriptor(
                                                "Lcom/llamalad7/mixinextras/injector/wrapoperation/WrapOperation;"),
                                        injector)))
                                .with(RuntimeInvisibleParameterAnnotationsAttribute.of(annotations))
                                .withCode(code -> {
                                    code.iconst_0();
                                    code.ireturn();
                                })));
    }

    /**
     * The game: {@code Server.award(String)Z} storing a boolean {@code result} in slot 2, calling {@code
     * String.length()} and returning it, as {@code PlayerAdvancements.award} does; with or without its local variable
     * table.
     */
    private static java.util.function.Function<String, Optional<byte[]>> localsGame(boolean table) {
        byte[] server = ClassFile.of()
                .build(
                        SERVER_DESC,
                        type -> type.withMethodBody(
                                "award",
                                MethodTypeDesc.of(ConstantDescs.CD_boolean, ConstantDescs.CD_String),
                                ClassFile.ACC_PUBLIC,
                                code -> {
                                    java.lang.classfile.Label start = code.newLabel();
                                    java.lang.classfile.Label stored = code.newLabel();
                                    java.lang.classfile.Label end = code.newLabel();
                                    code.labelBinding(start);
                                    code.iconst_0();
                                    code.istore(2);
                                    code.labelBinding(stored);
                                    code.aload(0);
                                    code.getfield(SERVER_DESC, "ticks", ConstantDescs.CD_int);
                                    code.pop();
                                    code.aload(1);
                                    code.invokevirtual(
                                            ConstantDescs.CD_String, "length", MethodTypeDesc.of(ConstantDescs.CD_int));
                                    code.pop();
                                    java.lang.classfile.Label next = code.newLabel();
                                    code.iload(2);
                                    code.ifeq(next);
                                    code.labelBinding(next);
                                    code.iload(2);
                                    code.ireturn();
                                    code.labelBinding(end);
                                    if (table) {
                                        code.localVariable(0, "this", SERVER_DESC, start, end);
                                        code.localVariable(1, "criterion", ConstantDescs.CD_String, start, end);
                                        code.localVariable(2, "result", ConstantDescs.CD_boolean, stored, end);
                                    }
                                }));
        return name -> name.equals(SERVER) ? Optional.of(server) : Optional.empty();
    }

    /** {@code @Inject(method = "award", at = @At(point), locals = capture)} with a handler capturing {@code local}. */
    private static byte[] localsMixin(ClassDesc local, String point, String capture) {
        List<AnnotationElement> at = new java.util.ArrayList<>();
        String value = point.split(":")[0];
        at.add(AnnotationElement.ofString("value", value));
        if (value.startsWith("INVOKE")) {
            at.add(AnnotationElement.ofString("target", "Ljava/lang/String;length()I"));
        } else if (value.equals("FIELD")) {
            at.add(AnnotationElement.ofString("target", "Lnet/minecraft/server/Server;ticks:I"));
        }
        if (value.equals("JUMP")) {
            at.add(AnnotationElement.ofInt("opcode", Integer.parseInt(point.split(":")[1])));
            at.add(AnnotationElement.ofInt("ordinal", 0));
        }
        if (point.endsWith(":AFTER")) {
            at.add(AnnotationElement.of(
                    "shift",
                    AnnotationValue.ofEnum(
                            ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/At$Shift;"), "AFTER")));
        }
        ClassDesc returnable =
                ClassDesc.ofInternalName("org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable");
        return mixin(
                SERVER,
                type -> type.withMethod(
                        "onAward",
                        MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_String, returnable, local),
                        ClassFile.ACC_PRIVATE,
                        builder -> builder.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                                        ClassDesc.ofDescriptor(INJECT),
                                        AnnotationElement.of(
                                                "method", AnnotationValue.ofArray(AnnotationValue.ofString("award"))),
                                        AnnotationElement.of(
                                                "at",
                                                AnnotationValue.ofArray(AnnotationValue.ofAnnotation(
                                                        Annotation.of(ClassDesc.ofDescriptor(AT), at)))),
                                        AnnotationElement.of(
                                                "locals",
                                                AnnotationValue.ofEnum(
                                                        ClassDesc.ofDescriptor(
                                                                "Lorg/spongepowered/asm/mixin/injection/callback/LocalCapture;"),
                                                        capture)))))
                                .withCode(code -> code.return_())));
    }

    private static AnnotationElement name(String local) {
        return AnnotationElement.of("name", AnnotationValue.ofArray(AnnotationValue.ofString(local)));
    }

    /**
     * {@code @Inject(method = "award", at = @At(point))} with a handler {@code (String, CallbackInfoReturnable, @Local
     * local)}.
     */
    private static byte[] sugarMixin(ClassDesc local, String point, AnnotationElement... elements) {
        ClassDesc returnable =
                ClassDesc.ofInternalName("org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable");
        Annotation sugar = Annotation.of(ClassDesc.ofDescriptor("Lcom/llamalad7/mixinextras/sugar/Local;"), elements);
        return mixin(
                SERVER,
                type -> type.withMethod(
                        "onAward",
                        MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_String, returnable, local),
                        ClassFile.ACC_PRIVATE,
                        builder -> builder.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                                        ClassDesc.ofDescriptor(INJECT),
                                        AnnotationElement.of(
                                                "method", AnnotationValue.ofArray(AnnotationValue.ofString("award"))),
                                        AnnotationElement.of(
                                                "at",
                                                AnnotationValue.ofArray(AnnotationValue.ofAnnotation(at(point)))))))
                                .with(RuntimeInvisibleParameterAnnotationsAttribute.of(
                                        List.of(List.of(), List.of(), List.of(sugar))))
                                .withCode(code -> code.return_())));
    }

    /** {@code @ModifyVariable(method = "award", at = @At("HEAD"), ordinal = 0, argsOnly = true)} of {@code type}. */
    private static byte[] modifyVariableMixin(ClassDesc type) {
        return modifyVariableMixin(type, ClassFile.ACC_PRIVATE);
    }

    /** {@link #modifyVariableMixin(ClassDesc)} with the handler's access {@code flags}. */
    private static byte[] modifyVariableMixin(ClassDesc type, int flags) {
        int slot = (flags & ClassFile.ACC_STATIC) != 0 ? 0 : 1;
        return mixin(
                SERVER,
                members -> members.withMethod(
                        "modify",
                        MethodTypeDesc.of(type, type),
                        flags,
                        builder -> builder.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                                        ClassDesc.ofDescriptor(
                                                "Lorg/spongepowered/asm/mixin/injection/ModifyVariable;"),
                                        AnnotationElement.of(
                                                "method", AnnotationValue.ofArray(AnnotationValue.ofString("award"))),
                                        AnnotationElement.of("at", AnnotationValue.ofAnnotation(at("HEAD"))),
                                        AnnotationElement.ofInt("ordinal", 0),
                                        AnnotationElement.ofBoolean("argsOnly", true))))
                                .withCode(code -> {
                                    if (type.equals(ConstantDescs.CD_int)) {
                                        code.iload(slot);
                                        code.ireturn();
                                    } else {
                                        code.aload(slot);
                                        code.areturn();
                                    }
                                })));
    }

    /** {@code @At(point)}, with the call, field and shift {@link #localsMixin} uses. */
    private static Annotation at(String point) {
        List<AnnotationElement> at = new java.util.ArrayList<>();
        String value = point.split(":")[0];
        at.add(AnnotationElement.ofString("value", value));
        if (value.startsWith("INVOKE")) {
            at.add(AnnotationElement.ofString("target", "Ljava/lang/String;length()I"));
        } else if (value.equals("FIELD")) {
            at.add(AnnotationElement.ofString("target", "Lnet/minecraft/server/Server;ticks:I"));
        }
        if (point.endsWith(":AFTER")) {
            at.add(AnnotationElement.of(
                    "shift",
                    AnnotationValue.ofEnum(
                            ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/At$Shift;"), "AFTER")));
        }
        return Annotation.of(ClassDesc.ofDescriptor(AT), at);
    }

    /**
     * ADR-0051 67: an {@code @Inject} after a call the host's patch moved into a helper does not fit as written, and fits
     * once the host's rule retargets it to the helper's call, as the host's Mixin reads it.
     */
    @Test
    void injectionAfterAMovedCallFitsWithTheHostsRetarget() throws IOException {
        String moved = "Lnet/minecraft/server/Server;tickConnection()V";
        String helper = "Lnet/minecraft/server/Server;tickContents()V";
        Path jar = modJar(
                config("\"mixins\": [\"ServerMixin\"]"),
                Map.of("example/mixin/ServerMixin", injectAfterMixin("tick", moved)));
        java.util.function.Function<String, Optional<byte[]>> library = name -> Optional.empty();
        assertEquals(
                1,
                ForgeOnNeoForgeMixins.unfit(jar, GameSide.DEDICATED_SERVER, movedCallGame(), library)
                        .size());
        assertEquals(
                List.of(),
                ForgeOnNeoForgeMixins.unfit(
                        jar,
                        GameSide.DEDICATED_SERVER,
                        movedCallGame(),
                        library,
                        List.of(new ForeignMixinRetarget(SERVER, "tick", moved, helper))));
    }

    /** The host's game: {@code Server.tick()V} calls {@code tickContents()V}, which ends with {@code tickConnection()V}. */
    private static java.util.function.Function<String, Optional<byte[]>> movedCallGame() {
        MethodTypeDesc plain = MethodTypeDesc.of(ConstantDescs.CD_void);
        byte[] server = ClassFile.of().build(SERVER_DESC, type -> {
            type.withMethodBody("tick", plain, ClassFile.ACC_PUBLIC, code -> {
                code.aload(0);
                code.invokevirtual(SERVER_DESC, "tickContents", plain);
                code.return_();
            });
            type.withMethodBody("tickContents", plain, ClassFile.ACC_PUBLIC, code -> {
                code.aload(0);
                code.invokevirtual(SERVER_DESC, "tickConnection", plain);
                code.return_();
            });
            type.withMethodBody("tickConnection", plain, ClassFile.ACC_PUBLIC, code -> code.return_());
        });
        return name -> name.equals(SERVER) ? Optional.of(server) : Optional.empty();
    }

    /** A mixin of {@code Server} with an {@code @Inject} into {@code method} right after a call of {@code call}. */
    private static byte[] injectAfterMixin(String method, String call) {
        return mixin(
                SERVER,
                type -> type.withMethod(
                        "afterTick",
                        MethodTypeDesc.of(ConstantDescs.CD_void, CALLBACK_INFO),
                        ClassFile.ACC_PRIVATE,
                        builder -> builder.with(RuntimeVisibleAnnotationsAttribute.of(Annotation.of(
                                        ClassDesc.ofDescriptor(INJECT),
                                        AnnotationElement.of(
                                                "method", AnnotationValue.ofArray(AnnotationValue.ofString(method))),
                                        AnnotationElement.of(
                                                "at",
                                                AnnotationValue.ofArray(AnnotationValue.ofAnnotation(Annotation.of(
                                                        ClassDesc.ofDescriptor(AT),
                                                        AnnotationElement.ofString("value", "INVOKE"),
                                                        AnnotationElement.ofString("target", call),
                                                        AnnotationElement.of(
                                                                "shift",
                                                                AnnotationValue.ofEnum(
                                                                        ClassDesc.ofDescriptor(
                                                                                "Lorg/spongepowered/asm/mixin/injection/At$Shift;"),
                                                                        "AFTER")))))))))
                                .withCode(code -> code.return_())));
    }

    private static String config(String lists) {
        return "{\"required\": true, \"package\": \"example.mixin\", " + lists + "}";
    }

    /**
     * The game: {@code Server} with {@code tick()V} calling {@code tickConnection()V}, {@code save()V} and an int field
     * {@code ticks}.
     */
    private static java.util.function.Function<String, Optional<byte[]>> game() {
        byte[] server = ClassFile.of().build(SERVER_DESC, type -> {
            type.withField("ticks", ConstantDescs.CD_int, ClassFile.ACC_PRIVATE);
            type.withMethodBody("tick", MethodTypeDesc.of(ConstantDescs.CD_void), ClassFile.ACC_PUBLIC, code -> {
                code.aload(0);
                code.invokevirtual(SERVER_DESC, "tickConnection", MethodTypeDesc.of(ConstantDescs.CD_void));
                code.return_();
            });
            type.withMethodBody(
                    "tickConnection",
                    MethodTypeDesc.of(ConstantDescs.CD_void),
                    ClassFile.ACC_PUBLIC,
                    code -> code.return_());
            type.withMethodBody(
                    "save", MethodTypeDesc.of(ConstantDescs.CD_void), ClassFile.ACC_PRIVATE, code -> code.return_());
            // As Minecraft's SoundEvent.getRange: the constant 16.0f loaded twice.
            type.withMethodBody(
                    "range",
                    MethodTypeDesc.of(ConstantDescs.CD_float, ConstantDescs.CD_float),
                    ClassFile.ACC_PUBLIC,
                    code -> {
                        code.ldc(16.0f);
                        code.fload(1);
                        code.fmul();
                        code.ldc(16.0f);
                        code.fadd();
                        code.freturn();
                    });
        });
        return name -> name.equals(SERVER) ? Optional.of(server) : Optional.empty();
    }

    /** A mixin of {@code target} with an {@code @Inject} into {@code method} at an {@code INVOKE} of {@code call}. */
    private static byte[] injectMixin(String method, String call) {
        return mixin(
                SERVER,
                type -> type.withMethod(
                        "onTick",
                        MethodTypeDesc.of(ConstantDescs.CD_void, CALLBACK_INFO),
                        ClassFile.ACC_PRIVATE,
                        builder -> builder.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                                        ClassDesc.ofDescriptor(INJECT),
                                        AnnotationElement.of(
                                                "method", AnnotationValue.ofArray(AnnotationValue.ofString(method))),
                                        AnnotationElement.of(
                                                "at",
                                                AnnotationValue.ofArray(AnnotationValue.ofAnnotation(Annotation.of(
                                                        ClassDesc.ofDescriptor(AT),
                                                        AnnotationElement.ofString("value", "INVOKE"),
                                                        AnnotationElement.ofString("target", call))))))))
                                .withCode(code -> code.return_())));
    }

    /**
     * An interface mixin of {@code Server} with an invoker {@code invoker()V}, an accessor {@code accessor()I} and a
     * shadow {@code tick()V}.
     */
    private static byte[] accessMixin(String invoker, String accessor) {
        return ClassFile.of().build(ClassDesc.of("example.mixin.Access"), type -> {
            type.withFlags(ClassFile.ACC_PUBLIC | ClassFile.ACC_INTERFACE | ClassFile.ACC_ABSTRACT);
            type.with(mixinAnnotation(SERVER));
            type.withMethod(
                    invoker,
                    MethodTypeDesc.of(ConstantDescs.CD_void),
                    ClassFile.ACC_PUBLIC | ClassFile.ACC_ABSTRACT,
                    method -> method.with(
                            RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(ClassDesc.ofDescriptor(INVOKER)))));
            type.withMethod(
                    accessor,
                    MethodTypeDesc.of(ConstantDescs.CD_int),
                    ClassFile.ACC_PUBLIC | ClassFile.ACC_ABSTRACT,
                    method -> method.with(
                            RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(ClassDesc.ofDescriptor(ACCESSOR)))));
            type.withMethod(
                    "tick",
                    MethodTypeDesc.of(ConstantDescs.CD_void),
                    ClassFile.ACC_PUBLIC | ClassFile.ACC_ABSTRACT,
                    method -> method.with(
                            RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(ClassDesc.ofDescriptor(SHADOW)))));
        });
    }

    /** A mixin of {@code Server} with a {@code @ModifyConstant} of {@code range} with one {@code @Constant}. */
    private static byte[] constantMixin(MethodTypeDesc handler, AnnotationElement... constant) {
        return mixin(
                SERVER,
                type -> type.withMethod(
                        "modify",
                        handler,
                        ClassFile.ACC_PRIVATE,
                        method -> method.with(RuntimeInvisibleAnnotationsAttribute.of(modifyConstant(constant)))
                                .withCode(code -> {
                                    if (handler.returnType().equals(ConstantDescs.CD_int)) {
                                        code.iload(1);
                                        code.ireturn();
                                    } else {
                                        code.fload(1);
                                        code.freturn();
                                    }
                                })));
    }

    /**
     * {@code @ModifyConstant(method = "range", constant = @Constant(...))}; a {@code require} element among {@code
     * elements} goes to the injector, the others to the constant.
     */
    private static Annotation modifyConstant(AnnotationElement... elements) {
        List<AnnotationElement> injector = new java.util.ArrayList<>();
        injector.add(AnnotationElement.of("method", AnnotationValue.ofArray(AnnotationValue.ofString("range"))));
        List<AnnotationElement> constant = new java.util.ArrayList<>();
        for (AnnotationElement element : elements) {
            (element.name().equalsString("require") ? injector : constant).add(element);
        }
        injector.add(AnnotationElement.of(
                "constant",
                AnnotationValue.ofArray(AnnotationValue.ofAnnotation(Annotation.of(
                        ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/Constant;"), constant)))));
        return Annotation.of(
                ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/ModifyConstant;"), injector);
    }

    /**
     * ADR-0051 110, as fusion's LevelRendererMixin and ModelDiscoveryMixin: an @Inject at INVOKE_ASSIGN takes @Local
     * mutable references; the stored result is in scope after the store, not before the call.
     */
    @Test
    void localReferencesAtAnAssignedCallAreChecked() throws IOException {
        ClassDesc intRef = ClassDesc.ofDescriptor("Lcom/llamalad7/mixinextras/sugar/ref/LocalIntRef;");
        ClassDesc ref = ClassDesc.ofDescriptor("Lcom/llamalad7/mixinextras/sugar/ref/LocalRef;");
        assertEquals(List.of(), unfit110(injectWithSugar("INVOKE_ASSIGN", intRef, null, LOCAL_SUGAR)));
        assertEquals(List.of(), unfit110(injectWithSugar("INVOKE_ASSIGN:AFTER", intRef, null, LOCAL_SUGAR)));
        List<String> beforeTheCall = unfit110(injectWithSugar("INVOKE", intRef, null, LOCAL_SUGAR));
        assertEquals(1, beforeTheCall.size());
        assertTrue(beforeTheCall.getFirst().contains("@Local I (implicit) finds 0 locals of its type at INVOKE"));
        assertEquals(List.of(), unfit110(injectWithSugar("INVOKE_ASSIGN", ref, "Ljava/lang/String;", LOCAL_SUGAR)));
        List<String> wrongType = unfit110(injectWithSugar("INVOKE_ASSIGN", ref, "Ljava/lang/Integer;", LOCAL_SUGAR));
        assertEquals(1, wrongType.size());
        assertTrue(wrongType.getFirst().contains("@Local Ljava/lang/Integer; (implicit) finds 0 locals"));
        // @Share makes a local of the handlers' own; nothing in the method is read for it.
        assertEquals(List.of(), unfit110(injectWithSugar("INVOKE", ref, "Ljava/lang/Integer;", SHARE_SUGAR)));
    }

    /** ADR-0051 110, as fusion's EntityModelSetMixin and ModelBakeryMixin: MixinExtras' @ModifyReturnValue. */
    @Test
    void aModifyReturnValueIsChecked() throws IOException {
        String modify = "Lcom/llamalad7/mixinextras/injector/ModifyReturnValue;";
        MethodTypeDesc intHandler = MethodTypeDesc.of(ConstantDescs.CD_int, ConstantDescs.CD_int);
        MethodTypeDesc withArgument =
                MethodTypeDesc.of(ConstantDescs.CD_int, ConstantDescs.CD_int, ConstantDescs.CD_String);
        assertEquals(List.of(), unfit110(handler110(modify, "count", at("RETURN"), intHandler, null, null)));
        assertEquals(List.of(), unfit110(handler110(modify, "count", at("TAIL"), withArgument, null, null)));
        assertEquals(
                List.of("example.mixins.json Locals: @ModifyReturnValue handler (J)J does not take and return I (then"
                        + " leading arguments of the method) for net.minecraft.server.Server#count"),
                unfit110(handler110(
                        modify,
                        "count",
                        at("RETURN"),
                        MethodTypeDesc.of(ConstantDescs.CD_long, ConstantDescs.CD_long),
                        null,
                        null)));
        List<String> noValue = unfit110(handler110(modify, "reset", at("RETURN"), intHandler, null, null));
        assertTrue(noValue.getFirst().contains("selects net.minecraft.server.Server#reset, which returns no value"));
    }

    /** ADR-0051 110, as fusion's LevelExtractorMixin: a @ModifyExpressionValue of a new object, with a @Share. */
    @Test
    void aModifyExpressionValueOfANewObjectIsChecked() throws IOException {
        String modify = "Lcom/llamalad7/mixinextras/injector/ModifyExpressionValue;";
        ClassDesc builder = ClassDesc.of("java.lang.StringBuilder");
        ClassDesc ref = ClassDesc.ofDescriptor("Lcom/llamalad7/mixinextras/sugar/ref/LocalRef;");
        Annotation newBuilder = Annotation.of(
                ClassDesc.ofDescriptor(AT),
                AnnotationElement.ofString("value", "NEW"),
                AnnotationElement.ofString("target", "Ljava/lang/StringBuilder;"));
        assertEquals(
                List.of(),
                unfit110(handler110(
                        modify, "build", newBuilder, MethodTypeDesc.of(builder, builder, ref), SHARE_SUGAR, null)));
        List<String> wrongHandler = unfit110(handler110(
                modify,
                "build",
                newBuilder,
                MethodTypeDesc.of(ConstantDescs.CD_String, ConstantDescs.CD_String),
                null,
                null));
        assertTrue(wrongHandler.getFirst().contains("does not take [Ljava/lang/StringBuilder;]"));
        Annotation newThread = Annotation.of(
                ClassDesc.ofDescriptor(AT),
                AnnotationElement.ofString("value", "NEW"),
                AnnotationElement.ofString("target", "Ljava/lang/Thread;"));
        List<String> none = unfit110(handler110(
                modify,
                "build",
                newThread,
                MethodTypeDesc.of(ClassDesc.of("java.lang.Thread"), ClassDesc.of("java.lang.Thread")),
                null,
                null));
        assertTrue(none.getFirst().contains("finds 0 instruction(s)"));
    }

    /** ADR-0051 110, as fusion's PackMixin: a @ModifyArg's @Local is read at its call. */
    @Test
    void aModifyArgsLocalIsChecked() throws IOException {
        String modifyArg = "Lorg/spongepowered/asm/mixin/injection/ModifyArg;";
        Annotation parse = Annotation.of(
                ClassDesc.ofDescriptor(AT),
                AnnotationElement.ofString("value", "INVOKE"),
                AnnotationElement.ofString("target", PARSE));
        MethodTypeDesc handler =
                MethodTypeDesc.of(ConstantDescs.CD_String, ConstantDescs.CD_String, ConstantDescs.CD_String);
        assertEquals(List.of(), unfit110(handler110(modifyArg, "count", parse, handler, LOCAL_SUGAR, null)));
        List<String> missing = unfit110(handler110(
                modifyArg,
                "count",
                parse,
                MethodTypeDesc.of(ConstantDescs.CD_String, ConstantDescs.CD_String, ConstantDescs.CD_int),
                LOCAL_SUGAR,
                null));
        assertTrue(missing.getFirst().contains("@Local I (implicit) finds 0 locals"));
    }

    private static final String LOCAL_SUGAR = "Lcom/llamalad7/mixinextras/sugar/Local;";
    private static final String SHARE_SUGAR = "Lcom/llamalad7/mixinextras/sugar/Share;";

    private List<String> unfit110(byte[] mixin) throws IOException {
        Path jar = modJar(config("\"mixins\": [\"Locals\"]"), Map.of("example/mixin/Locals", mixin));
        return ForgeOnNeoForgeMixins.unfit(jar, GameSide.DEDICATED_SERVER, assignGame());
    }

    /**
     * {@code @Inject(method = "count", at = @At(point))} with a handler {@code (String, CallbackInfoReturnable,
     * @sugar reference)}; {@code referred}, when not null, is the reference's type argument in the generic signature.
     */
    private static byte[] injectWithSugar(String point, ClassDesc reference, String referred, String sugar) {
        ClassDesc returnable =
                ClassDesc.ofInternalName("org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable");
        MethodTypeDesc handler =
                MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_String, returnable, reference);
        String signature = referred == null
                ? null
                : "(Ljava/lang/String;" + returnable.descriptorString()
                        + reference.descriptorString().replace(";", "<" + referred + ">;") + ")V";
        Annotation at = at(point);
        return handler110(INJECT, "count", at, handler, sugar, signature);
    }

    /**
     * A mixin into {@code Server} whose one handler of type {@code handler} has the injector {@code injector} on {@code
     * method} at {@code at}, {@code sugar} (when not null) on its last parameter, and {@code signature} (when not
     * null).
     */
    private static byte[] handler110(
            String injector, String method, Annotation at, MethodTypeDesc handler, String sugar, String signature) {
        List<List<Annotation>> parameters = new java.util.ArrayList<>();
        for (int i = 0; i < handler.parameterCount(); i++) {
            parameters.add(
                    sugar != null && i == handler.parameterCount() - 1
                            ? List.of(Annotation.of(ClassDesc.ofDescriptor(sugar)))
                            : List.of());
        }
        return mixin(
                SERVER,
                type -> type.withMethod("handle", handler, ClassFile.ACC_PRIVATE, builder -> {
                    builder.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                            ClassDesc.ofDescriptor(injector),
                            AnnotationElement.of("method", AnnotationValue.ofArray(AnnotationValue.ofString(method))),
                            AnnotationElement.of("at", AnnotationValue.ofArray(AnnotationValue.ofAnnotation(at))))));
                    builder.with(RuntimeInvisibleParameterAnnotationsAttribute.of(parameters));
                    if (signature != null) {
                        builder.with(java.lang.classfile.attribute.SignatureAttribute.of(
                                java.lang.classfile.MethodSignature.parseFrom(signature)));
                    }
                    builder.withCode(code -> {
                        if (handler.returnType().equals(ConstantDescs.CD_void)) {
                            code.return_();
                        } else {
                            code.aconst_null();
                            code.athrow();
                        }
                    });
                }));
    }

    /**
     * {@code Server} with {@code count(String)I}: {@code Integer.parseInt(criterion)} (dropped), then {@code length =
     * criterion.length()} stored and returned; {@code build()Object}: a new {@code StringBuilder}; {@code reset()V}.
     */
    private static java.util.function.Function<String, Optional<byte[]>> assignGame() {
        byte[] server = ClassFile.of().build(SERVER_DESC, type -> {
            type.withMethodBody(
                    "count",
                    MethodTypeDesc.of(ConstantDescs.CD_int, ConstantDescs.CD_String),
                    ClassFile.ACC_PUBLIC,
                    code -> {
                        java.lang.classfile.Label start = code.newLabel();
                        java.lang.classfile.Label stored = code.newLabel();
                        java.lang.classfile.Label end = code.newLabel();
                        code.labelBinding(start);
                        code.aload(1);
                        code.invokestatic(
                                ConstantDescs.CD_Integer,
                                "parseInt",
                                MethodTypeDesc.of(ConstantDescs.CD_int, ConstantDescs.CD_String));
                        code.pop();
                        code.aload(1);
                        code.invokevirtual(ConstantDescs.CD_String, "length", MethodTypeDesc.of(ConstantDescs.CD_int));
                        code.istore(2);
                        code.labelBinding(stored);
                        code.iload(2);
                        code.ireturn();
                        code.labelBinding(end);
                        code.localVariable(0, "this", SERVER_DESC, start, end);
                        code.localVariable(1, "criterion", ConstantDescs.CD_String, start, end);
                        code.localVariable(2, "length", ConstantDescs.CD_int, stored, end);
                    });
            type.withMethodBody("build", MethodTypeDesc.of(ConstantDescs.CD_Object), ClassFile.ACC_PUBLIC, code -> {
                ClassDesc builder = ClassDesc.of("java.lang.StringBuilder");
                code.new_(builder);
                code.dup();
                code.invokespecial(builder, "<init>", MethodTypeDesc.of(ConstantDescs.CD_void));
                code.areturn();
            });
            type.withMethodBody(
                    "reset", MethodTypeDesc.of(ConstantDescs.CD_void), ClassFile.ACC_PUBLIC, code -> code.return_());
        });
        return name -> name.equals(SERVER) ? Optional.of(server) : Optional.empty();
    }

    private static byte[] mixin(String target, Consumer<ClassBuilder> members) {
        return ClassFile.of().build(ClassDesc.of("example.mixin.Mixin"), type -> {
            type.withFlags(ClassFile.ACC_PUBLIC | ClassFile.ACC_ABSTRACT);
            type.with(mixinAnnotation(target));
            members.accept(type);
        });
    }

    private static RuntimeInvisibleAnnotationsAttribute mixinAnnotation(String target) {
        return RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                ClassDesc.ofDescriptor(MIXIN),
                AnnotationElement.of(
                        "value", AnnotationValue.ofArray(AnnotationValue.ofClass(ClassDesc.ofInternalName(target))))));
    }

    /** A mod jar whose manifest names {@code example.mixins.json} ({@code config}, absent when null) with classes. */
    private Path modJar(String config, Map<String, byte[]> classes) throws IOException {
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().putValue("MixinConfigs", "example.mixins.json");
        Path jar = directory.resolve("mod.jar");
        Map<String, byte[]> entries = new LinkedHashMap<>();
        if (config != null) {
            entries.put("example.mixins.json", config.getBytes(StandardCharsets.UTF_8));
        }
        classes.forEach((name, bytes) -> entries.put(name.endsWith(".json") ? name : name + ".class", bytes));
        try (OutputStream out = Files.newOutputStream(jar);
                JarOutputStream output = new JarOutputStream(out, manifest)) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                output.putNextEntry(new JarEntry(entry.getKey()));
                output.write(entry.getValue());
                output.closeEntry();
            }
        }
        return jar;
    }
}
