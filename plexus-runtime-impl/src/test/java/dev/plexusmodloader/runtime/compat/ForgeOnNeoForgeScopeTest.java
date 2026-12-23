package dev.plexusmodloader.runtime.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationElement;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.ClassFile;
import java.lang.classfile.CodeBuilder;
import java.lang.classfile.attribute.RuntimeInvisibleAnnotationsAttribute;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Forge on NeoForge, F-N2 and F-N3: which Forge mods use only the Forge API NeoForge's host runs. */
class ForgeOnNeoForgeScopeTest {

    private static final ClassDesc CONTEXT =
            ClassDesc.ofInternalName("net/minecraftforge/fml/javafmlmod/FMLJavaModLoadingContext");
    private static final ClassDesc SETUP =
            ClassDesc.ofInternalName("net/minecraftforge/fml/event/lifecycle/FMLCommonSetupEvent");
    private static final ClassDesc BUS_GROUP = ClassDesc.ofInternalName("net/minecraftforge/eventbus/api/bus/BusGroup");
    private static final ClassDesc EVENT_BUS = ClassDesc.ofInternalName("net/minecraftforge/eventbus/api/bus/EventBus");
    private static final ClassDesc MOD_LIST = ClassDesc.ofInternalName("net/minecraftforge/fml/ModList");
    private static final ClassDesc MOD_CONTAINER = ClassDesc.ofInternalName("net/minecraftforge/fml/ModContainer");
    private static final ClassDesc MOD_LOADING_CONTEXT =
            ClassDesc.ofInternalName("net/minecraftforge/fml/ModLoadingContext");
    private static final ClassDesc MOD_INFO = ClassDesc.ofInternalName("net/minecraftforge/forgespi/language/IModInfo");
    private static final ClassDesc ARTIFACT_VERSION =
            ClassDesc.ofInternalName("org/apache/maven/artifact/versioning/ArtifactVersion");
    private static final ClassDesc OPTIONAL = ClassDesc.of("java.util.Optional");
    private static final ClassDesc DEFERRED_REGISTER =
            ClassDesc.ofInternalName("net/minecraftforge/registries/DeferredRegister");
    private static final ClassDesc REGISTRY_OBJECT =
            ClassDesc.ofInternalName("net/minecraftforge/registries/RegistryObject");
    private static final ClassDesc KEYS =
            ClassDesc.ofInternalName("net/minecraftforge/registries/ForgeRegistries$Keys");
    private static final ClassDesc RESOURCE_KEY = ClassDesc.ofInternalName("net/minecraft/resources/ResourceKey");
    private static final ClassDesc FORGE_REGISTRIES =
            ClassDesc.ofInternalName("net/minecraftforge/registries/ForgeRegistries");
    private static final ClassDesc FORGE_REGISTRY =
            ClassDesc.ofInternalName("net/minecraftforge/registries/IForgeRegistry");
    private static final ClassDesc IDENTIFIER = ClassDesc.ofInternalName("net/minecraft/resources/Identifier");
    private static final ClassDesc STRING = ConstantDescs.CD_String;
    private static final ClassDesc MINECRAFT_FORGE =
            ClassDesc.ofInternalName("net/minecraftforge/common/MinecraftForge");
    private static final ClassDesc MIGRATION_HELPER =
            ClassDesc.ofInternalName("net/minecraftforge/common/EventBusMigrationHelper");
    private static final ClassDesc FML_PATHS = ClassDesc.ofInternalName("net/minecraftforge/fml/loading/FMLPaths");
    private static final ClassDesc PATH = ClassDesc.of("java.nio.file.Path");
    private static final ClassDesc DIST = ClassDesc.ofInternalName("net/minecraftforge/api/distmarker/Dist");
    private static final ClassDesc FML_ENVIRONMENT =
            ClassDesc.ofInternalName("net/minecraftforge/fml/loading/FMLEnvironment");
    private static final ClassDesc FML_LOADER = ClassDesc.ofInternalName("net/minecraftforge/fml/loading/FMLLoader");
    private static final ClassDesc SUPPLIER = ClassDesc.of("java.util.function.Supplier");

    @TempDir
    Path directory;

    /** As test-mods/forge-on-neoforge-hello: the context's mod bus group and the setup event's bus. */
    @Test
    void aModUsingOnlyTheContextTheSetupEventAndTheEventBusRuns() throws IOException {
        Path jar = jar("hello.jar", Map.of(), null, code -> {
            code.aload(1);
            code.invokevirtual(CONTEXT, "getModBusGroup", MethodTypeDesc.of(BUS_GROUP));
            code.invokestatic(SETUP, "getBus", MethodTypeDesc.of(EVENT_BUS, BUS_GROUP));
            code.pop();
        });
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(jar));
    }

    /** As most corpus Forge mods: a display test registered on the mod's context, which Forge's container keeps. */
    @Test
    void aDisplayTestOnTheContextRuns() throws IOException {
        ClassDesc displayTest = ClassDesc.ofInternalName("net/minecraftforge/fml/IExtensionPoint$DisplayTest");
        ClassDesc supplier = ClassDesc.of("java.util.function.Supplier");
        Path jar = jar("display.jar", Map.of(), null, code -> {
            code.aload(1);
            code.ldc(displayTest);
            code.aconst_null();
            code.invokevirtual(
                    CONTEXT,
                    "registerExtensionPoint",
                    MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_Class, supplier));
            code.aload(1);
            code.getstatic(displayTest, "IGNORE_ALL_VERSION", supplier);
            code.invokevirtual(CONTEXT, "registerDisplayTest", MethodTypeDesc.of(ConstantDescs.CD_void, supplier));
            code.new_(displayTest);
            code.dup();
            code.aconst_null();
            code.aconst_null();
            code.invokespecial(
                    displayTest,
                    ConstantDescs.INIT_NAME,
                    MethodTypeDesc.of(ConstantDescs.CD_void, supplier, ClassDesc.of("java.util.function.BiPredicate")));
            code.pop();
        });
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * The context's other members need Forge's loading context state; its mod container (ADR-0051 36) is Forge's own
     * {@code FMLModContainer}, which the host constructed. {@code get()} reads the context of the container the host
     * makes active, as Forge's loading does (ADR-0051 101).
     */
    @Test
    void theContextsOtherMembersAreNamed() throws IOException {
        Path jar = jar("context.jar", Map.of(), null, code -> {
            code.invokestatic(CONTEXT, "get", MethodTypeDesc.of(CONTEXT));
            code.pop();
            code.aload(1);
            code.invokevirtual(CONTEXT, "getActiveNamespace", MethodTypeDesc.of(STRING));
            code.pop();
            code.aload(1);
            code.invokevirtual(CONTEXT, "getContainer", MethodTypeDesc.of(ConstantDescs.CD_Object));
            code.pop();
        });
        assertEquals(
                List.of("net/minecraftforge/fml/javafmlmod/FMLJavaModLoadingContext.getActiveNamespace"),
                ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * ADR-0051 36, as Iceberg's constructor: the mod's own FMLModContainer, with what a ModContainer may use, and Forge's
     * log markers; FMLModContainer's other members are named.
     */
    @Test
    void theModsOwnContainerAndForgesLogMarkersAreNotNamed() throws IOException {
        ClassDesc container = ClassDesc.ofInternalName("net/minecraftforge/fml/javafmlmod/FMLModContainer");
        ClassDesc logging = ClassDesc.ofInternalName("net/minecraftforge/fml/Logging");
        ClassDesc marker = ClassDesc.of("org.apache.logging.log4j.Marker");
        Path jar = jar("container.jar", Map.of(), null, code -> {
            code.aload(1);
            code.invokevirtual(CONTEXT, "getContainer", MethodTypeDesc.of(container));
            code.invokevirtual(container, "getModBusGroup", MethodTypeDesc.of(BUS_GROUP));
            code.pop();
            code.aconst_null();
            code.aconst_null();
            code.invokevirtual(
                    container,
                    "dispatchConfigEvent",
                    MethodTypeDesc.of(
                            ConstantDescs.CD_void,
                            ClassDesc.ofInternalName("net/minecraftforge/fml/config/IConfigEvent")));
            code.getstatic(logging, "CORE", marker);
            code.pop();
        });
        assertEquals(
                List.of("net/minecraftforge/fml/javafmlmod/FMLModContainer.dispatchConfigEvent"),
                ForgeOnNeoForgeScope.unsupported(jar));
    }

    @Test
    void anotherForgeClassIsNamed() throws IOException {
        ClassDesc discoverer = ClassDesc.ofInternalName("net/minecraftforge/fml/loading/moddiscovery/ModDiscoverer");
        Path jar = jar("loading.jar", Map.of(), null, code -> {
            code.ldc(discoverer);
            code.pop();
        });
        assertEquals(
                List.of("net/minecraftforge/fml/loading/moddiscovery/ModDiscoverer"),
                ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * ADR-0051 60, as SpectreLib's config and network setup: Forge's folder of default config files and each side's
     * channel version test; not the rest of Forge's FMLConfig, which only Forge's launch loads.
     */
    @Test
    void theDefaultConfigFolderAndEachSidesVersionTestAreNotNamedButOtherSettingsAre() throws IOException {
        ClassDesc config = ClassDesc.ofInternalName("net/minecraftforge/fml/loading/FMLConfig");
        ClassDesc value = ClassDesc.ofInternalName("net/minecraftforge/fml/loading/FMLConfig$ConfigValue");
        ClassDesc builder = ClassDesc.ofInternalName("net/minecraftforge/network/ChannelBuilder");
        ClassDesc test = ClassDesc.ofInternalName("net/minecraftforge/network/Channel$VersionTest");
        MethodTypeDesc versions = MethodTypeDesc.of(builder, test);
        Path jar = jar("spectre.jar", Map.of(), null, code -> {
            code.invokestatic(config, "defaultConfigPath", MethodTypeDesc.of(ConstantDescs.CD_String));
            code.pop();
            code.aconst_null();
            code.aconst_null();
            code.invokevirtual(builder, "clientAcceptedVersions", versions);
            code.aconst_null();
            code.invokevirtual(builder, "serverAcceptedVersions", versions);
            code.pop();
            code.aconst_null();
            code.invokestatic(config, "getConfigValue", MethodTypeDesc.of(ConstantDescs.CD_String, value));
            code.pop();
        });
        assertEquals(
                List.of(
                        "net/minecraftforge/fml/loading/FMLConfig$ConfigValue",
                        "net/minecraftforge/fml/loading/FMLConfig.getConfigValue"),
                ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * ADR-0051 134, as JourneyMap's operator check: the side of the current thread, which the host's patch of Forge's
     * {@code EffectiveSide.get()} answers; not a new instance of the class.
     */
    @Test
    void theEffectiveSideIsNotNamedButANewInstanceIs() throws IOException {
        ClassDesc side = ClassDesc.ofInternalName("net/minecraftforge/fml/util/thread/EffectiveSide");
        ClassDesc logical = ClassDesc.ofInternalName("net/minecraftforge/fml/LogicalSide");
        Path jar = jar("side.jar", Map.of(), null, code -> {
            code.invokestatic(side, "get", MethodTypeDesc.of(logical));
            code.pop();
            code.new_(side);
            code.dup();
            code.invokespecial(side, "<init>", MethodTypeDesc.of(ConstantDescs.CD_void));
            code.pop();
        });
        assertEquals(
                List.of("net/minecraftforge/fml/util/thread/EffectiveSide.<init>"),
                ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * ADR-0051 41, as spark's platform information: the Forge and Minecraft versions; not the update check's status and
     * target, which read the forge mod's file in Forge's ModList.
     */
    @Test
    void forgesVersionsAreNotNamedButItsUpdateCheckIs() throws IOException {
        ClassDesc forge = ClassDesc.ofInternalName("net/minecraftforge/versions/forge/ForgeVersion");
        ClassDesc mcp = ClassDesc.ofInternalName("net/minecraftforge/versions/mcp/MCPVersion");
        MethodTypeDesc text = MethodTypeDesc.of(ConstantDescs.CD_String);
        Path jar = jar("versions.jar", Map.of(), null, code -> {
            code.invokestatic(forge, "getVersion", text);
            code.pop();
            code.invokestatic(mcp, "getMCVersion", text);
            code.pop();
            code.invokestatic(forge, "getTarget", text);
            code.pop();
        });
        assertEquals(
                List.of("net/minecraftforge/versions/forge/ForgeVersion.getTarget"),
                ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * ADR-0051 35, as Forge Config API Port: the config files of Forge's own tracker, which the host runs, and unloading
     * the SERVER ones; loading configs stays the host's.
     */
    @Test
    void theConfigTrackersFilesAndUnloadingAreNotNamed() throws IOException {
        ClassDesc tracker = ClassDesc.ofInternalName("net/minecraftforge/fml/config/ConfigTracker");
        ClassDesc type = ClassDesc.ofInternalName("net/minecraftforge/fml/config/ModConfig$Type");
        ClassDesc path = ClassDesc.of("java.nio.file.Path");
        Path jar = jar("tracker.jar", Map.of(), null, code -> {
            code.invokestatic(
                    tracker, "fileMap", MethodTypeDesc.of(ClassDesc.of("java.util.concurrent.ConcurrentHashMap")));
            code.pop();
            code.aconst_null();
            code.aconst_null();
            code.invokestatic(tracker, "unloadConfigs", MethodTypeDesc.of(ConstantDescs.CD_void, type, path));
            code.aconst_null();
            code.aconst_null();
            code.invokestatic(tracker, "loadConfigs", MethodTypeDesc.of(ConstantDescs.CD_void, type, path));
        });
        assertEquals(
                List.of("net/minecraftforge/fml/config/ConfigTracker.loadConfigs"),
                ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * As test-mods/forge-on-neoforge-config (F-N6): a config screen factory registered as an extension point of the mod's
     * context and through {@code MinecraftForge.registerConfigScreen}, which NeoForge's mod list gets from the host.
     */
    @Test
    void aConfigScreenRuns() throws IOException {
        ClassDesc factory =
                ClassDesc.ofInternalName("net/minecraftforge/client/ConfigScreenHandler$ConfigScreenFactory");
        ClassDesc function = ClassDesc.of("java.util.function.Function");
        Path jar = jar("screen.jar", Map.of(), null, code -> {
            code.aload(1);
            code.ldc(factory);
            code.aconst_null();
            code.invokevirtual(
                    CONTEXT,
                    "registerExtensionPoint",
                    MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_Class, SUPPLIER));
            code.new_(factory);
            code.dup();
            code.aconst_null();
            code.invokespecial(factory, "<init>", MethodTypeDesc.of(ConstantDescs.CD_void, function));
            code.pop();
            code.aconst_null();
            code.invokestatic(
                    MINECRAFT_FORGE, "registerConfigScreen", MethodTypeDesc.of(ConstantDescs.CD_void, function));
        });
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * As test-mods/forge-on-neoforge-config (F-N6): a config spec built and registered on the mod's context and its
     * container, read in production, and its loading event; a server's configs sent to a client are not.
     */
    @Test
    void aModWithAForgeConfigRuns() throws IOException {
        ClassDesc spec = ClassDesc.ofInternalName("net/minecraftforge/common/ForgeConfigSpec");
        ClassDesc builder = ClassDesc.ofInternalName("net/minecraftforge/common/ForgeConfigSpec$Builder");
        ClassDesc intValue = ClassDesc.ofInternalName("net/minecraftforge/common/ForgeConfigSpec$IntValue");
        ClassDesc type = ClassDesc.ofInternalName("net/minecraftforge/fml/config/ModConfig$Type");
        ClassDesc modConfig = ClassDesc.ofInternalName("net/minecraftforge/fml/config/ModConfig");
        ClassDesc configSpec = ClassDesc.ofInternalName("net/minecraftforge/fml/config/IConfigSpec");
        ClassDesc loading = ClassDesc.ofInternalName("net/minecraftforge/fml/event/config/ModConfigEvent$Loading");
        Path jar = jar("config.jar", Map.of(), null, code -> {
            code.new_(builder);
            code.dup();
            code.invokespecial(builder, "<init>", MethodTypeDesc.of(ConstantDescs.CD_void));
            code.dup();
            code.ldc("value");
            code.iconst_1();
            code.iconst_0();
            code.bipush(10);
            code.invokevirtual(
                    builder,
                    "defineInRange",
                    MethodTypeDesc.of(
                            intValue, STRING, ConstantDescs.CD_int, ConstantDescs.CD_int, ConstantDescs.CD_int));
            code.invokevirtual(intValue, "get", MethodTypeDesc.of(ConstantDescs.CD_Object));
            code.pop();
            code.invokevirtual(builder, "build", MethodTypeDesc.of(spec));
            code.astore(2);
            code.aload(1);
            code.getstatic(type, "COMMON", type);
            code.aload(2);
            code.invokevirtual(CONTEXT, "registerConfig", MethodTypeDesc.of(ConstantDescs.CD_void, type, configSpec));
            code.aconst_null();
            code.invokestatic(loading, "getBus", MethodTypeDesc.of(EVENT_BUS, BUS_GROUP));
            code.pop();
            code.aconst_null();
            code.aconst_null();
            code.invokevirtual(MOD_CONTAINER, "addConfig", MethodTypeDesc.of(ConstantDescs.CD_void, modConfig));
            code.aconst_null();
            code.aconst_null();
            code.invokevirtual(
                    modConfig, "acceptSyncedConfig", MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_Object));
        });
        assertEquals(
                List.of("net/minecraftforge/fml/config/ModConfig.acceptSyncedConfig"),
                ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * As most corpus Forge mods that read Forge's mod list (Xaero's maps, Ping Wheel, Carry On): whether a mod is loaded,
     * a mod's container and its ID, name and version, and the container the mod's code runs for, which the host sets up
     * for the Forge mods it runs.
     */
    @Test
    void readingForgesModListAndLoadingContextRuns() throws IOException {
        Path jar = jar("modlist.jar", Map.of(), null, code -> {
            code.ldc("x");
            code.invokestatic(MOD_LIST, "isLoaded", MethodTypeDesc.of(ConstantDescs.CD_boolean, STRING));
            code.pop();
            code.ldc("x");
            code.invokestatic(MOD_LIST, "getModContainerById", MethodTypeDesc.of(OPTIONAL, STRING));
            code.pop();
            code.invokestatic(MOD_LIST, "size", MethodTypeDesc.of(ConstantDescs.CD_int));
            code.pop();
            code.aconst_null();
            code.invokevirtual(MOD_CONTAINER, "getModInfo", MethodTypeDesc.of(MOD_INFO));
            code.dup();
            code.invokeinterface(MOD_INFO, "getVersion", MethodTypeDesc.of(ARTIFACT_VERSION));
            code.pop();
            code.dup();
            code.invokeinterface(MOD_INFO, "getDisplayName", MethodTypeDesc.of(STRING));
            code.pop();
            code.invokeinterface(MOD_INFO, "getModId", MethodTypeDesc.of(STRING));
            code.pop();
            code.invokestatic(MOD_LOADING_CONTEXT, "get", MethodTypeDesc.of(MOD_LOADING_CONTEXT));
            code.dup();
            code.invokevirtual(MOD_LOADING_CONTEXT, "getActiveNamespace", MethodTypeDesc.of(STRING));
            code.pop();
            code.invokevirtual(MOD_LOADING_CONTEXT, "getContainer", MethodTypeDesc.of(MOD_CONTAINER));
            code.invokevirtual(MOD_CONTAINER, "getModId", MethodTypeDesc.of(STRING));
            code.pop();
        });
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * ADR-0051 38, as Iceberg, Simple Voice Chat and Physics Mod: Forge's own records of the Forge mods' files run, through
     * Forge's {@code ModList} and loading mod list, with a mod's file, dependencies and scan data. Named: what Forge's
     * launch sets and the host does not (the jar's signature data, its language providers, its module name, the loading
     * errors), and config registration on the loading context (F-N6). The mod infos of the containers ({@code getMods},
     * ADR-0051 24) run.
     */
    @Test
    void forgesModFilesRunAndWhatTheirLaunchSetsIsNamed() throws IOException {
        ClassDesc modFileInfo = ClassDesc.ofInternalName("net/minecraftforge/forgespi/language/IModFileInfo");
        ClassDesc modFile = ClassDesc.ofInternalName("net/minecraftforge/forgespi/locating/IModFile");
        ClassDesc loadingModList = ClassDesc.ofInternalName("net/minecraftforge/fml/loading/LoadingModList");
        ClassDesc forgeModFileInfo =
                ClassDesc.ofInternalName("net/minecraftforge/fml/loading/moddiscovery/ModFileInfo");
        ClassDesc scanData = ClassDesc.ofInternalName("net/minecraftforge/forgespi/language/ModFileScanData");
        ClassDesc annotation =
                ClassDesc.ofInternalName("net/minecraftforge/forgespi/language/ModFileScanData$AnnotationData");
        ClassDesc version = ClassDesc.ofInternalName("net/minecraftforge/forgespi/language/IModInfo$ModVersion");
        Path jar = jar("modfiles.jar", Map.of(), null, code -> {
            code.invokestatic(MOD_LIST, "getMods", MethodTypeDesc.of(ConstantDescs.CD_List));
            code.pop();
            code.ldc("x");
            code.invokestatic(MOD_LIST, "getModFileById", MethodTypeDesc.of(modFileInfo, STRING));
            code.invokeinterface(modFileInfo, "versionString", MethodTypeDesc.of(STRING));
            code.pop();
            code.invokestatic(MOD_LIST, "getAllScanData", MethodTypeDesc.of(ConstantDescs.CD_List));
            code.pop();
            code.aconst_null();
            code.invokevirtual(scanData, "getAnnotations", MethodTypeDesc.of(ConstantDescs.CD_Set));
            code.pop();
            code.aconst_null();
            code.invokevirtual(annotation, "memberName", MethodTypeDesc.of(STRING));
            code.pop();
            code.ldc("x");
            code.invokestatic(loadingModList, "getModFileById", MethodTypeDesc.of(forgeModFileInfo, STRING), true);
            code.pop();
            code.aconst_null();
            code.invokeinterface(MOD_INFO, "getOwningFile", MethodTypeDesc.of(modFileInfo));
            code.invokeinterface(modFileInfo, "getFile", MethodTypeDesc.of(modFile));
            code.ldc("x");
            code.invokeinterface(
                    modFile, "findResource", MethodTypeDesc.of(ClassDesc.of("java.nio.file.Path"), STRING));
            code.pop();
            code.aconst_null();
            code.invokeinterface(MOD_INFO, "getDependencies", MethodTypeDesc.of(ConstantDescs.CD_List));
            code.pop();
            code.aconst_null();
            code.invokeinterface(version, "isMandatory", MethodTypeDesc.of(ConstantDescs.CD_boolean));
            code.pop();
            code.aconst_null();
            code.invokeinterface(modFileInfo, "getCodeSigningFingerprint", MethodTypeDesc.of(ConstantDescs.CD_Object));
            code.pop();
            code.aconst_null();
            code.invokeinterface(modFileInfo, "moduleName", MethodTypeDesc.of(STRING));
            code.pop();
            code.aconst_null();
            code.invokeinterface(modFile, "getLoaders", MethodTypeDesc.of(ConstantDescs.CD_List));
            code.pop();
            code.invokestatic(loadingModList, "getErrors", MethodTypeDesc.of(ConstantDescs.CD_List), true);
            code.pop();
            code.invokestatic(MOD_LOADING_CONTEXT, "get", MethodTypeDesc.of(MOD_LOADING_CONTEXT));
            code.invokevirtual(MOD_LOADING_CONTEXT, "extension", MethodTypeDesc.of(ConstantDescs.CD_Object));
            code.pop();
        });
        assertEquals(
                List.of(
                        "net/minecraftforge/fml/ModLoadingContext.extension",
                        "net/minecraftforge/fml/loading/LoadingModList.getErrors",
                        "net/minecraftforge/forgespi/language/IModFileInfo.getCodeSigningFingerprint",
                        "net/minecraftforge/forgespi/language/IModFileInfo.moduleName",
                        "net/minecraftforge/forgespi/locating/IModFile.getLoaders"),
                ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * {@code enqueueWork} on any lifecycle event, whichever class the call names: the host runs each stage's queue
     * through NeoForge's (F-N6).
     */
    @Test
    void enqueueWorkRunsOnEveryLifecycleEvent() throws IOException {
        ClassDesc clientSetup = ClassDesc.ofInternalName("net/minecraftforge/fml/event/lifecycle/FMLClientSetupEvent");
        MethodTypeDesc enqueue = MethodTypeDesc.of(
                ClassDesc.of("java.util.concurrent.CompletableFuture"), ClassDesc.of("java.lang.Runnable"));
        Path jar = jar("enqueue.jar", Map.of(), null, code -> {
            code.aconst_null();
            code.aconst_null();
            code.invokevirtual(SETUP, "enqueueWork", enqueue);
            code.pop();
            code.aconst_null();
            code.aconst_null();
            code.invokevirtual(clientSetup, "enqueueWork", enqueue);
            code.pop();
        });
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(jar));
    }

    /** As test-mods/forge-on-neoforge-events: a passed-on game event's own bus and its record accessors (F-N3). */
    @Test
    void aModListeningToAPassedOnGameEventRuns() throws IOException {
        ClassDesc tick = ClassDesc.ofInternalName("net/minecraftforge/event/TickEvent$LevelTickEvent$Pre");
        ClassDesc side = ClassDesc.ofInternalName("net/minecraftforge/fml/LogicalSide");
        Path jar = jar("events.jar", Map.of(), null, code -> {
            code.getstatic(tick, "BUS", EVENT_BUS);
            code.pop();
            code.aconst_null();
            code.checkcast(tick);
            code.invokevirtual(tick, "side", MethodTypeDesc.of(side));
            code.pop();
        });
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * As test-mods/forge-on-neoforge-events (F-N6): the construct event's bus and the client player network events' buses
     * and getters.
     */
    @Test
    void theConstructEventAndTheClientPlayerNetworkEventsRun() throws IOException {
        ClassDesc construct = ClassDesc.ofInternalName("net/minecraftforge/fml/event/lifecycle/FMLConstructModEvent");
        ClassDesc network = ClassDesc.ofInternalName("net/minecraftforge/client/event/ClientPlayerNetworkEvent");
        ClassDesc loggingIn =
                ClassDesc.ofInternalName("net/minecraftforge/client/event/ClientPlayerNetworkEvent$LoggingIn");
        ClassDesc clone = ClassDesc.ofInternalName("net/minecraftforge/client/event/ClientPlayerNetworkEvent$Clone");
        ClassDesc localPlayer = ClassDesc.ofInternalName("net/minecraft/client/player/LocalPlayer");
        Path jar = jar("construct-and-network.jar", Map.of(), null, code -> {
            code.aconst_null();
            code.invokestatic(construct, "getBus", MethodTypeDesc.of(EVENT_BUS, BUS_GROUP));
            code.pop();
            code.getstatic(loggingIn, "BUS", EVENT_BUS);
            code.pop();
            code.aconst_null();
            code.invokeinterface(network, "getPlayer", MethodTypeDesc.of(localPlayer));
            code.pop();
            code.aconst_null();
            code.invokevirtual(clone, "getNewPlayer", MethodTypeDesc.of(localPlayer));
            code.pop();
        });
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * As test-mods/forge-on-neoforge-content: a {@code DeferredRegister} made with a registry key (a vanilla one or one
     * of {@code ForgeRegistries.Keys}), its entries and its registration on the mod bus group (F-N4).
     */
    @Test
    void aModRegisteringWithARegistryKeyRuns() throws IOException {
        Path jar = jar("content.jar", Map.of(), null, code -> {
            code.getstatic(KEYS, "ITEMS", RESOURCE_KEY);
            code.ldc("example");
            code.invokestatic(DEFERRED_REGISTER, "create", MethodTypeDesc.of(DEFERRED_REGISTER, RESOURCE_KEY, STRING));
            code.dup();
            code.ldc("thing");
            code.aconst_null();
            code.invokevirtual(DEFERRED_REGISTER, "register", MethodTypeDesc.of(REGISTRY_OBJECT, STRING, SUPPLIER));
            code.invokevirtual(REGISTRY_OBJECT, "get", MethodTypeDesc.of(ConstantDescs.CD_Object));
            code.pop();
            code.aconst_null();
            code.invokevirtual(DEFERRED_REGISTER, "register", MethodTypeDesc.of(ConstantDescs.CD_void, BUS_GROUP));
        });
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * As test-mods/forge-on-neoforge-registries (F-N4): a {@code DeferredRegister} made with {@code
     * ForgeRegistries.BLOCKS}, and lookups in {@code ForgeRegistries.ITEMS}, which the host makes views of the game's
     * registries.
     */
    @Test
    void forgeRegistryLookupsRun() throws IOException {
        Path jar = jar("forge-registry-lookups.jar", Map.of(), null, code -> {
            code.getstatic(FORGE_REGISTRIES, "BLOCKS", FORGE_REGISTRY);
            code.ldc("example");
            code.invokestatic(
                    DEFERRED_REGISTER, "create", MethodTypeDesc.of(DEFERRED_REGISTER, FORGE_REGISTRY, STRING));
            code.pop();
            code.getstatic(FORGE_REGISTRIES, "ITEMS", FORGE_REGISTRY);
            code.dup();
            code.aconst_null();
            code.invokeinterface(FORGE_REGISTRY, "getKey", MethodTypeDesc.of(IDENTIFIER, ConstantDescs.CD_Object));
            code.invokeinterface(FORGE_REGISTRY, "getValue", MethodTypeDesc.of(ConstantDescs.CD_Object, IDENTIFIER));
            code.pop();
            code.getstatic(FORGE_REGISTRIES, "ENTITY_TYPES", FORGE_REGISTRY);
            code.invokeinterface(FORGE_REGISTRY, "getValues", MethodTypeDesc.of(ClassDesc.of("java.util.Collection")));
            code.pop();
        });
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * Of {@code ForgeRegistries}, the data pack registries ({@code BIOMES}, {@code PAINTING_VARIANTS}) and the fields of
     * Forge's own registries leave a mod out, as do the {@code IForgeRegistry} members the host's view does not answer, a
     * new registry and a key of a registry only Forge has.
     */
    @Test
    void renamedFluidClassesAndTheClientExtensionsAreAllowed() {
        // ADR-0051 72: renamed to NeoForge's as the mod loads; the link check reads the renamed class.
        assertTrue(ForgeOnNeoForgeScope.allowed("net/minecraftforge/fluids/FluidType"));
        assertTrue(ForgeOnNeoForgeScope.allowed("net/minecraftforge/fluids/FluidType$Properties"));
        assertTrue(ForgeOnNeoForgeScope.allowed("net/minecraftforge/fluids/FluidInteractionRegistry"));
        assertTrue(ForgeOnNeoForgeScope.allowed("net/minecraftforge/common/SoundActions"));
        // ADR-0051 88: NeoForge's has no texture getters; FluidExtensionsAdapter hands Forge's to NeoForge.
        assertTrue(
                ForgeOnNeoForgeScope.allowed("net/minecraftforge/client/extensions/common/IClientFluidTypeExtensions"));
        assertFalse(ForgeOnNeoForgeScope.allowed("net/minecraftforge/fluids/ForgeFlowingFluid"));
    }

    private static final ClassDesc ENTITY_TAGS = ClassDesc.ofInternalName("net/minecraftforge/common/Tags$EntityTypes");
    private static final ClassDesc TAG_KEY = ClassDesc.ofInternalName("net/minecraft/tags/TagKey");
    private static final ClassDesc FORGE_MOD = ClassDesc.ofInternalName("net/minecraftforge/common/ForgeMod");

    @Test
    void forgeOnlyRegistriesAndUnansweredMembersAreNamed() throws IOException {
        ClassDesc registryHolder =
                ClassDesc.ofInternalName("net/minecraftforge/registries/DeferredRegister$RegistryHolder");
        Path jar = jar("forge-registries.jar", Map.of(), null, code -> {
            code.getstatic(FORGE_REGISTRIES, "BIOMES", FORGE_REGISTRY);
            code.dup();
            code.invokeinterface(FORGE_REGISTRY, "tags", MethodTypeDesc.of(ConstantDescs.CD_Object));
            code.pop();
            code.pop();
            code.getstatic(FORGE_REGISTRIES, "PAINTING_VARIANTS", FORGE_REGISTRY);
            code.pop();
            code.getstatic(FORGE_REGISTRIES, "FLUID_TYPES", registryHolder);
            code.pop();
            code.aconst_null();
            code.aconst_null();
            code.invokevirtual(DEFERRED_REGISTER, "makeRegistry", MethodTypeDesc.of(ConstantDescs.CD_Object, SUPPLIER));
            code.pop();
            code.getstatic(KEYS, "FLUID_TYPES", RESOURCE_KEY);
            code.pop();
            code.getstatic(FORGE_MOD, "WATER_TYPE", REGISTRY_OBJECT);
            code.pop();
            code.getstatic(FORGE_MOD, "MILK_TYPE", REGISTRY_OBJECT);
            code.pop();
            // ADR-0051 164: one tag key of Forge's Tags is passed, the others are not.
            code.getstatic(ENTITY_TAGS, "TELEPORTING_NOT_SUPPORTED", TAG_KEY);
            code.pop();
            code.getstatic(ENTITY_TAGS, "BOSSES", TAG_KEY);
            code.pop();
        });
        assertEquals(
                List.of(
                        // ADR-0051 88: ForgeRegistries.FLUID_TYPES and ForgeMod's fluid types are read through
                        // FluidTypesAdapter; MILK_TYPE is not.
                        "net/minecraftforge/common/ForgeMod.MILK_TYPE",
                        "net/minecraftforge/common/Tags$EntityTypes.BOSSES",
                        "net/minecraftforge/registries/DeferredRegister.makeRegistry",
                        // ADR-0051 72: Keys.FLUID_TYPES is read as NeoForge's key, so it is not named.
                        "net/minecraftforge/registries/ForgeRegistries.BIOMES",
                        "net/minecraftforge/registries/ForgeRegistries.PAINTING_VARIANTS",
                        "net/minecraftforge/registries/IForgeRegistry.tags"),
                ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * ADR-0051 77: the registry event's Forge registry and adding to it run, and so does work queued on a loading stage
     * the host passes on, as Xaero's mods do; a stage the host does not run and the queue's own run are named.
     */
    @Test
    void registeringThroughTheEventsForgeRegistryAndQueuedStageWorkRun() throws IOException {
        ClassDesc registerEvent = ClassDesc.ofInternalName("net/minecraftforge/registries/RegisterEvent");
        ClassDesc stage = ClassDesc.ofInternalName("net/minecraftforge/fml/ModLoadingStage");
        ClassDesc queue = ClassDesc.ofInternalName("net/minecraftforge/fml/DeferredWorkQueue");
        ClassDesc container = ClassDesc.ofInternalName("net/minecraftforge/fml/ModContainer");
        Path runs = jar("stage-work.jar", Map.of(), null, code -> {
            code.aconst_null();
            code.invokevirtual(registerEvent, "getForgeRegistry", MethodTypeDesc.of(FORGE_REGISTRY));
            code.aconst_null();
            code.aconst_null();
            code.invokeinterface(
                    FORGE_REGISTRY,
                    "register",
                    MethodTypeDesc.of(ConstantDescs.CD_void, IDENTIFIER, ConstantDescs.CD_Object));
            code.getstatic(stage, "SIDED_SETUP", stage);
            code.invokevirtual(stage, "getDeferredWorkQueue", MethodTypeDesc.of(queue));
            code.aconst_null();
            code.aconst_null();
            code.invokevirtual(
                    queue,
                    "enqueueWork",
                    MethodTypeDesc.of(
                            ClassDesc.of("java.util.concurrent.CompletableFuture"),
                            container,
                            ClassDesc.of("java.lang.Runnable")));
            code.pop();
        });
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(runs));
        Path named = jar("other-stage.jar", Map.of(), null, code -> {
            code.getstatic(stage, "ENQUEUE_IMC", stage);
            code.invokevirtual(stage, "getDeferredWorkQueue", MethodTypeDesc.of(queue));
            code.invokevirtual(queue, "runTasks", MethodTypeDesc.of(ConstantDescs.CD_void));
        });
        assertEquals(
                List.of(
                        "net/minecraftforge/fml/DeferredWorkQueue.runTasks",
                        "net/minecraftforge/fml/ModLoadingStage.ENQUEUE_IMC"),
                ForgeOnNeoForgeScope.unsupported(named));
    }

    /**
     * ADR-0051 57: the new registry events' buses and {@code dataPackRegistry} run, as TerraBlender uses them; a new
     * Forge registry ({@code NewRegistryEvent.create}) and the 26.3 data pack registry builder stay named.
     */
    @Test
    void newRegistryEventsRunButForgeRegistriesAndTheBuilderAreNamed() throws IOException {
        ClassDesc newRegistry = ClassDesc.ofInternalName("net/minecraftforge/registries/NewRegistryEvent");
        ClassDesc dataPack =
                ClassDesc.ofInternalName("net/minecraftforge/registries/DataPackRegistryEvent$NewRegistry");
        ClassDesc eventBus = ClassDesc.ofInternalName("net/minecraftforge/eventbus/api/bus/EventBus");
        ClassDesc codec = ClassDesc.ofInternalName("com/mojang/serialization/Codec");
        Path runs = jar("new-registries.jar", Map.of(), null, code -> {
            code.getstatic(newRegistry, "BUS", eventBus);
            code.pop();
            code.getstatic(dataPack, "BUS", eventBus);
            code.pop();
            code.aconst_null();
            code.aconst_null();
            code.aconst_null();
            code.invokevirtual(
                    dataPack, "dataPackRegistry", MethodTypeDesc.of(ConstantDescs.CD_void, RESOURCE_KEY, codec));
        });
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(runs));
        Path named = jar("new-forge-registry.jar", Map.of(), null, code -> {
            code.aconst_null();
            code.aconst_null();
            code.invokevirtual(
                    newRegistry,
                    "create",
                    MethodTypeDesc.of(
                            SUPPLIER, ClassDesc.ofInternalName("net/minecraftforge/registries/RegistryBuilder")));
            code.pop();
            code.aconst_null();
            code.aconst_null();
            code.aconst_null();
            code.invokevirtual(dataPack, "builder", MethodTypeDesc.of(ConstantDescs.CD_Object, RESOURCE_KEY, codec));
            code.pop();
        });
        assertEquals(
                List.of(
                        "net/minecraftforge/registries/DataPackRegistryEvent$NewRegistry.builder",
                        "net/minecraftforge/registries/NewRegistryEvent.create",
                        "net/minecraftforge/registries/RegistryBuilder"),
                ForgeOnNeoForgeScope.unsupported(named));
    }

    /**
     * A mod's {@code @Mod.EventBusSubscriber} annotation and its bus constants run (F-N6), but asking a bus constant for
     * its group outside Forge's construction of the mod would reach {@code FMLJavaModLoadingContext.get()}.
     */
    @Test
    void anEventBusSubscribersBusGroupIsNamed() throws IOException {
        ClassDesc bus = ClassDesc.ofInternalName("net/minecraftforge/fml/common/Mod$EventBusSubscriber$Bus");
        Path jar = jar("subscriber-bus.jar", Map.of(), null, code -> {
            code.getstatic(bus, "MOD", bus);
            code.invokevirtual(bus, "bus", MethodTypeDesc.of(SUPPLIER));
            code.pop();
        });
        assertEquals(
                List.of("net/minecraftforge/fml/common/Mod$EventBusSubscriber$Bus.bus"),
                ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * The bus of {@code LevelEvent} would also get events that are not passed on, such as {@code Save}; every event of
     * {@code ServerLifecycleEvent} is passed on since F-N6 (about-to-start), so its bus runs.
     */
    @Test
    void theBusOfAnEventInterfaceWithEventsNotPassedOnIsNamed() throws IOException {
        ClassDesc level = ClassDesc.ofInternalName("net/minecraftforge/event/level/LevelEvent");
        ClassDesc load = ClassDesc.ofInternalName("net/minecraftforge/event/level/LevelEvent$Load");
        ClassDesc lifecycle = ClassDesc.ofInternalName("net/minecraftforge/event/server/ServerLifecycleEvent");
        Path jar = jar("level-bus.jar", Map.of(), null, code -> {
            code.getstatic(level, "BUS", EVENT_BUS);
            code.pop();
            code.getstatic(load, "BUS", EVENT_BUS);
            code.pop();
            code.getstatic(lifecycle, "BUS", EVENT_BUS);
            code.pop();
        });
        assertEquals(List.of("net/minecraftforge/event/level/LevelEvent.BUS"), ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * ADR-0051 61: the right click on a block is passed on, and its superclass's members run, but not that superclass's
     * bus, which would get the player interaction events that are not passed on.
     */
    @Test
    void theRightClickOnABlockRunsButTheBusOfAllPlayerInteractionsIsNamed() throws IOException {
        ClassDesc interact = ClassDesc.ofInternalName("net/minecraftforge/event/entity/player/PlayerInteractEvent");
        ClassDesc rightClick =
                ClassDesc.ofInternalName("net/minecraftforge/event/entity/player/PlayerInteractEvent$RightClickBlock");
        ClassDesc result = ClassDesc.ofInternalName("net/minecraft/world/InteractionResult");
        Path jar = jar("right-click.jar", Map.of(), null, code -> {
            code.getstatic(rightClick, "BUS", ClassDesc.of("net.minecraftforge.eventbus.api.bus.CancellableEventBus"));
            code.pop();
            code.aconst_null();
            code.aconst_null();
            code.invokevirtual(interact, "setCancellationResult", MethodTypeDesc.of(ConstantDescs.CD_void, result));
            code.getstatic(interact, "BUS", EVENT_BUS);
            code.pop();
        });
        assertEquals(
                List.of("net/minecraftforge/event/entity/player/PlayerInteractEvent.BUS"),
                ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * Forge's reload listener event is passed on, but its condition context comes from a member only MinecraftForge's
     * patches add: adding a listener runs, reading the condition context is named.
     */
    @Test
    void theConditionContextOfTheReloadListenerEventIsNamed() throws IOException {
        ClassDesc event = ClassDesc.ofInternalName("net/minecraftforge/event/AddReloadListenerEvent");
        ClassDesc listener = ClassDesc.ofInternalName("net/minecraft/server/packs/resources/PreparableReloadListener");
        ClassDesc context =
                ClassDesc.ofInternalName("net/minecraftforge/common/crafting/conditions/ICondition$IContext");
        Path adds = jar("reload-listener.jar", Map.of(), null, code -> {
            code.aconst_null();
            code.aconst_null();
            code.invokevirtual(event, "addListener", MethodTypeDesc.of(ConstantDescs.CD_void, listener));
        });
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(adds));
        Path reads = jar("reload-context.jar", Map.of(), null, code -> {
            code.aconst_null();
            code.invokevirtual(event, "getConditionContext", MethodTypeDesc.of(context));
            code.pop();
        });
        // ADR-0051 103: the context class itself is renamed to NeoForge's; the member stays named.
        assertEquals(
                List.of("net/minecraftforge/event/AddReloadListenerEvent.getConditionContext"),
                ForgeOnNeoForgeScope.unsupported(reads));
    }

    /**
     * ADR-0051 49: of Forge's client command handler only the local player's command source is used; its dispatcher,
     * which nothing fills under NeoForge, is named.
     */
    @Test
    void onlyTheSourceOfForgesClientCommandHandlerIsUsed() throws IOException {
        ClassDesc handler = ClassDesc.ofInternalName("net/minecraftforge/client/ClientCommandHandler");
        ClassDesc source = ClassDesc.ofInternalName("net/minecraftforge/client/ClientCommandSourceStack");
        ClassDesc dispatcher = ClassDesc.ofInternalName("com/mojang/brigadier/CommandDispatcher");
        Path sources = jar("client-command-source.jar", Map.of(), null, code -> {
            code.invokestatic(handler, "getSource", MethodTypeDesc.of(source));
            code.pop();
        });
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(sources));
        Path dispatches = jar("client-command-dispatcher.jar", Map.of(), null, code -> {
            code.invokestatic(handler, "getDispatcher", MethodTypeDesc.of(dispatcher));
            code.pop();
        });
        assertEquals(
                List.of("net/minecraftforge/client/ClientCommandHandler.getDispatcher"),
                ForgeOnNeoForgeScope.unsupported(dispatches));
    }

    /**
     * No class-transforming file is named. FML applies the access transformer and the Mixin configurations (the link
     * check decides whether they fit), and {@code META-INF/coremods.json} is not read by Forge 26.x at all, which removed
     * JS coremods in 61.0.8 (ADR-0051 69).
     */
    @Test
    void classTransformingFilesAreNotNamed() throws IOException {
        Path jar = jar(
                "transforms.jar",
                Map.of(
                        "META-INF/accesstransformer.cfg",
                        "public net.minecraft.world.level.Level",
                        "META-INF/coremods.json",
                        "{}"),
                mixinManifest(),
                code -> {});
        // FML's access transformers apply the jar's access transformer; the link check checks its lines.
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * ADR-0051 70, as CustomSkinLoader's and CrashAssistant's: Forge's launcher internals are named with the hint that
     * they are out of scope and the mod's NeoForge build should be used; another unsupported class is named plainly.
     */
    @Test
    void forgesLauncherInternalsAreNamedWithTheNeoForgeBuildHint() throws IOException {
        ClassDesc locator = ClassDesc.ofInternalName("net/minecraftforge/forgespi/locating/IModLocator");
        ClassDesc plugin = ClassDesc.ofInternalName("net/minecraftforge/fml/relauncher/IFMLLoadingPlugin$MCVersion");
        ClassDesc capability = ClassDesc.ofInternalName("net/minecraftforge/common/capabilities/CapabilityProvider");
        Path jar = jar("launcher.jar", Map.of(), null, code -> {
            code.ldc(locator);
            code.pop();
            code.ldc(plugin);
            code.pop();
            code.ldc(capability);
            code.pop();
        });
        assertEquals(
                List.of(
                        "net/minecraftforge/common/capabilities/CapabilityProvider",
                        "net/minecraftforge/fml/relauncher/IFMLLoadingPlugin$MCVersion"
                                + ForgeOnNeoForgeScope.LAUNCHER_INTERNALS_HINT,
                        "net/minecraftforge/forgespi/locating/IModLocator"
                                + ForgeOnNeoForgeScope.LAUNCHER_INTERNALS_HINT),
                ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * With Fabric or Quilt mods in the game, NeoForge's mods share their Mixin (ADR-0026 30), which Forge mods' Mixin
     * configurations have not been run with: such a mod is left out naming them.
     */
    @Test
    void mixinConfigsAreNamedWhenTheMixinIsShared() throws IOException {
        Path mixins = jar("mixins.jar", Map.of(), mixinManifest(), code -> {});
        Path plain = jar("plain.jar", Map.of(), null, code -> {});
        assertEquals(
                List.of(mixins, plain),
                ForgeOnNeoForgeScope.split(List.of(mixins, plain), "26.2", false)
                        .runnable());
        ForgeOnNeoForgeScope.Split shared = ForgeOnNeoForgeScope.split(List.of(mixins, plain), "26.2", true);
        assertEquals(List.of(plain), shared.runnable());
        assertEquals(
                List.of(new ForgeOnNeoForgeScope.Left(mixins, List.of(ForgeOnNeoForgeScope.SHARED_MIXIN))),
                shared.leftOut());
    }

    /** As Chunky: Forge's own event bus ({@code MinecraftForge.EVENT_BUS}) and Forge's paths ({@code FMLPaths}). */
    @Test
    void forgesEventBusAndPathsRun() throws IOException {
        Path jar = jar("bus.jar", Map.of(), null, code -> {
            code.getstatic(MINECRAFT_FORGE, "EVENT_BUS", MIGRATION_HELPER);
            code.aload(0);
            code.invokevirtual(
                    MIGRATION_HELPER,
                    "register",
                    MethodTypeDesc.of(ClassDesc.of("java.util.Collection"), ConstantDescs.CD_Object));
            code.pop();
            code.getstatic(FML_PATHS, "CONFIGDIR", FML_PATHS);
            code.invokevirtual(FML_PATHS, "get", MethodTypeDesc.of(PATH));
            code.pop();
        });
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * As BetterAdvancements, GeckoLib and Carry On (ADR-0051 64): a mod that fires its own event names the event bus's
     * event type in the erased descriptor of {@code EventBus.fire} and {@code post}; that alone does not leave it out.
     */
    @Test
    void firingAnOwnEventRuns() throws IOException {
        ClassDesc event = ClassDesc.ofInternalName("net/minecraftforge/eventbus/internal/Event");
        ClassDesc ownEvent = ClassDesc.ofInternalName("example/OwnEvent");
        Path jar = jar("fire.jar", Map.of(), null, code -> {
            code.getstatic(ownEvent, "BUS", EVENT_BUS);
            code.aconst_null();
            code.invokeinterface(EVENT_BUS, "fire", MethodTypeDesc.of(event, event));
            code.pop();
            code.getstatic(ownEvent, "BUS", EVENT_BUS);
            code.aload(0);
            code.checkcast(event);
            code.invokeinterface(EVENT_BUS, "post", MethodTypeDesc.of(ConstantDescs.CD_boolean, event));
            code.pop();
        });
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(jar));
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(jar, true));
    }

    /** Only the event type is allowed of the event bus's internal package: its implementations stay named. */
    @Test
    void theEventBusImplementationIsNamed() throws IOException {
        ClassDesc busGroupImpl = ClassDesc.ofInternalName("net/minecraftforge/eventbus/internal/BusGroupImpl");
        ClassDesc eventBusImpl = ClassDesc.ofInternalName("net/minecraftforge/eventbus/internal/AbstractEventBusImpl");
        Path jar = jar("internal.jar", Map.of(), null, code -> {
            code.aconst_null();
            code.checkcast(busGroupImpl);
            code.pop();
            code.aconst_null();
            code.checkcast(eventBusImpl);
            code.invokevirtual(eventBusImpl, "startup", MethodTypeDesc.of(ConstantDescs.CD_void));
        });
        assertEquals(
                List.of(
                        "net/minecraftforge/eventbus/internal/AbstractEventBusImpl",
                        "net/minecraftforge/eventbus/internal/BusGroupImpl"),
                ForgeOnNeoForgeScope.unsupported(jar));
    }

    /** Forge's startup and the setup of Forge's paths are the host's, not a mod's. */
    @Test
    void forgesStartupAndPathSetupAreNamed() throws IOException {
        Path jar = jar("setup.jar", Map.of(), null, code -> {
            code.invokestatic(MINECRAFT_FORGE, "initialize", MethodTypeDesc.of(ConstantDescs.CD_void));
            code.aconst_null();
            code.invokestatic(FML_PATHS, "loadAbsolutePaths", MethodTypeDesc.of(ConstantDescs.CD_void, PATH));
        });
        assertEquals(
                List.of(
                        "net/minecraftforge/common/MinecraftForge.initialize",
                        "net/minecraftforge/fml/loading/FMLPaths.loadAbsolutePaths"),
                ForgeOnNeoForgeScope.unsupported(jar));
    }

    /** As test-mods/forge-on-neoforge-environment and EuphoriaPatcher: the side and game directory, which the host sets. */
    @Test
    void forgesSideAndGamePathRun() throws IOException {
        Path jar = jar("side.jar", Map.of(), null, code -> {
            code.getstatic(FML_ENVIRONMENT, "dist", DIST);
            code.getstatic(DIST, "DEDICATED_SERVER", DIST);
            code.pop2();
            code.invokestatic(FML_LOADER, "getDist", MethodTypeDesc.of(DIST));
            code.invokevirtual(DIST, "isClient", MethodTypeDesc.of(ConstantDescs.CD_boolean));
            code.pop();
            code.invokestatic(FML_LOADER, "getGamePath", MethodTypeDesc.of(PATH));
            code.pop();
            // F-N6: the host sets production as a player's Forge launch does.
            code.getstatic(FML_ENVIRONMENT, "production", ConstantDescs.CD_boolean);
            code.pop();
            code.invokestatic(FML_LOADER, "isProduction", MethodTypeDesc.of(ConstantDescs.CD_boolean));
            code.pop();
        });
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * The rest of Forge's launch state stays unset, so its members are named; Forge's {@code OnlyIn} is not, since the
     * host runs Forge's dist cleaner (ADR-0051 37).
     */
    @Test
    void forgesOtherLaunchStateIsNamedAndOnlyInIsNot() throws IOException {
        ClassDesc onlyIn = ClassDesc.ofInternalName("net/minecraftforge/api/distmarker/OnlyIn");
        Path jar = jar("launch.jar", Map.of(), null, code -> {
            code.invokestatic(FML_LOADER, "getLoadingModList", MethodTypeDesc.of(ConstantDescs.CD_Object));
            code.pop();
            code.ldc(onlyIn);
            code.pop();
        });
        assertEquals(
                List.of("net/minecraftforge/fml/loading/FMLLoader.getLoadingModList"),
                ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * On a server the members of a class outside SERVER_CLASSES are limited as on a client: only a client event of
     * MEMBER_ONLY_CLASSES (RenderTooltipEvent, ADR-0051 66) is allowed there as a whole.
     */
    @Test
    void forgesOtherLaunchStateIsNamedOnAServerToo() throws IOException {
        Path jar = jar("launch.jar", Map.of(), null, code -> {
            code.invokestatic(FML_LOADER, "getLoadingModList", MethodTypeDesc.of(ConstantDescs.CD_Object));
            code.pop();
        });
        assertEquals(
                List.of("net/minecraftforge/fml/loading/FMLLoader.getLoadingModList"),
                ForgeOnNeoForgeScope.unsupported(jar, true));
    }

    private static Manifest mixinManifest() {
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().putValue("MixinConfigs", "example.mixins.json");
        return manifest;
    }

    @Test
    void splitKeepsTheOrderAndTheReasons() throws IOException {
        Path runs = jar("runs.jar", Map.of(), null, code -> {});
        ClassDesc loadingModList = ClassDesc.ofInternalName("net/minecraftforge/fml/loading/LoadingModList");
        Path left = jar("left.jar", Map.of(), null, code -> {
            code.invokestatic(loadingModList, "getErrors", MethodTypeDesc.of(ConstantDescs.CD_List), true);
            code.pop();
        });
        ForgeOnNeoForgeScope.Split split = ForgeOnNeoForgeScope.split(List.of(left, runs), "26.2", false);
        assertEquals(List.of(runs), split.runnable());
        assertEquals(
                List.of(new ForgeOnNeoForgeScope.Left(
                        left, List.of("net/minecraftforge/fml/loading/LoadingModList.getErrors"))),
                split.leftOut());
        ForgeOnNeoForgeScope.Split declined = split.without(List.of(runs), ForgeOnNeoForgeScope.DECLINED_BY_HOST);
        assertEquals(List.of(), declined.runnable());
        assertEquals(
                new ForgeOnNeoForgeScope.Left(runs, List.of(ForgeOnNeoForgeScope.DECLINED_BY_HOST)),
                declined.leftOut().getLast());
    }

    /** Jars the link check leaves out keep their own reasons; the others stay runnable. */
    @Test
    void splitWithoutKeepsEachJarsReasons() throws IOException {
        Path runs = jar("runs.jar", Map.of(), null, code -> {});
        Path unlinked = jar("unlinked.jar", Map.of(), null, code -> {});
        ForgeOnNeoForgeScope.Split split = ForgeOnNeoForgeScope.split(List.of(runs, unlinked), "26.2", false)
                .without(Map.of(unlinked, List.of("1 Minecraft method(s) or field(s) ...")));
        assertEquals(List.of(runs), split.runnable());
        assertEquals(
                List.of(new ForgeOnNeoForgeScope.Left(unlinked, List.of("1 Minecraft method(s) or field(s) ..."))),
                split.leftOut());
    }

    /** On a version F-N2 was not run on, every Forge mod is left out, naming the version. */
    @Test
    void onAnUnverifiedVersionEveryForgeModIsLeftOut() throws IOException {
        Path runs = jar("runs.jar", Map.of(), null, code -> {});
        ForgeOnNeoForgeScope.Split split = ForgeOnNeoForgeScope.split(List.of(runs), "1.21.11", false);
        assertEquals(List.of(), split.runnable());
        assertEquals(List.of(new ForgeOnNeoForgeScope.Left(runs, List.of("minecraft 1.21.11"))), split.leftOut());
    }

    /**
     * As test-mods/forge-on-neoforge-network (F-N6 networking, ADR-0051 22): a play-phase SimpleChannel built with
     * ChannelBuilder, its message builder, sends to PacketDistributor targets and the context of a received message.
     */
    @Test
    void aSimpleChannelOfThePlayPhaseRuns() throws IOException {
        ClassDesc builder = ClassDesc.ofInternalName("net/minecraftforge/network/ChannelBuilder");
        ClassDesc channel = ClassDesc.ofInternalName("net/minecraftforge/network/SimpleChannel");
        ClassDesc messages = ClassDesc.ofInternalName("net/minecraftforge/network/SimpleChannel$MessageBuilder");
        ClassDesc distributor = ClassDesc.ofInternalName("net/minecraftforge/network/PacketDistributor");
        ClassDesc target = ClassDesc.ofInternalName("net/minecraftforge/network/PacketDistributor$PacketTarget");
        ClassDesc context = ClassDesc.ofInternalName("net/minecraftforge/event/network/CustomPayloadEvent$Context");
        ClassDesc biConsumer = ClassDesc.of("java.util.function.BiConsumer");
        Path jar = jar("network.jar", Map.of(), null, code -> {
            code.ldc("example:main");
            code.invokestatic(builder, "named", MethodTypeDesc.of(builder, STRING));
            code.iconst_1();
            code.invokevirtual(builder, "networkProtocolVersion", MethodTypeDesc.of(builder, ConstantDescs.CD_int));
            code.invokevirtual(builder, "simpleChannel", MethodTypeDesc.of(channel));
            code.ldc(ConstantDescs.CD_String);
            code.invokevirtual(channel, "messageBuilder", MethodTypeDesc.of(messages, ClassDesc.of("java.lang.Class")));
            code.aconst_null();
            code.invokevirtual(messages, "consumerMainThread", MethodTypeDesc.of(messages, biConsumer));
            code.invokevirtual(messages, "add", MethodTypeDesc.of(channel));
            code.pop();
            code.aconst_null();
            code.ldc("hello");
            code.getstatic(distributor, "SERVER", distributor);
            code.invokevirtual(distributor, "noArg", MethodTypeDesc.of(target));
            code.invokevirtual(
                    channel, "send", MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_Object, target));
            code.aconst_null();
            code.invokevirtual(
                    context, "getSender", MethodTypeDesc.of(ClassDesc.of("net.minecraft.server.level.ServerPlayer")));
            code.pop();
            code.aconst_null();
            code.iconst_1();
            code.invokevirtual(
                    context, "setPacketHandled", MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_boolean));
            // A version test written as a lambda takes the status of the remote side.
            ClassDesc status = ClassDesc.ofInternalName("net/minecraftforge/network/Channel$VersionTest$Status");
            code.getstatic(status, "PRESENT", status);
            code.pop();
        });
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * What the networking slice does not carry is named: other phases' protocols and directions, the event bus of all
     * payloads, and targets that are not PLAYER, SERVER or ALL. Event channels and the remote check run (ADR-0051 32).
     */
    @Test
    void networkingBeyondThePlayPhasesSimpleChannelIsNamed() throws IOException {
        // ADR-0051 71: TRACKING_ENTITY runs now; a SimpleChannel of the configuration phase is still named.
        ClassDesc builder = ClassDesc.ofInternalName("net/minecraftforge/network/ChannelBuilder");
        ClassDesc channel = ClassDesc.ofInternalName("net/minecraftforge/network/SimpleChannel");
        ClassDesc events = ClassDesc.ofInternalName("net/minecraftforge/network/EventNetworkChannel");
        ClassDesc protocol = ClassDesc.ofInternalName("net/minecraftforge/network/NetworkProtocol");
        ClassDesc distributor = ClassDesc.ofInternalName("net/minecraftforge/network/PacketDistributor");
        ClassDesc payloadEvent = ClassDesc.ofInternalName("net/minecraftforge/event/network/CustomPayloadEvent");
        Path jar = jar("network-beyond.jar", Map.of(), null, code -> {
            code.aconst_null();
            code.invokevirtual(builder, "eventNetworkChannel", MethodTypeDesc.of(events));
            code.pop();
            code.getstatic(protocol, "CONFIGURATION", protocol);
            code.pop();
            code.aconst_null();
            code.aconst_null();
            code.invokevirtual(
                    channel,
                    "isRemotePresent",
                    MethodTypeDesc.of(ConstantDescs.CD_boolean, ClassDesc.of("net.minecraft.network.Connection")));
            code.pop();
            code.getstatic(payloadEvent, "BUS", EVENT_BUS);
            code.pop();
            code.getstatic(distributor, "TRACKING_ENTITY", distributor);
            code.pop();
        });
        assertEquals(
                List.of(
                        "net/minecraftforge/event/network/CustomPayloadEvent.BUS",
                        "net/minecraftforge/network/NetworkProtocol.CONFIGURATION"),
                ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * ADR-0051 71: a payload channel of the play and configuration phases (as GeckoLib and Common Networking build
     * theirs), the tracking targets and a play message's vanilla packet run; the login phase is named.
     */
    @Test
    void aPayloadChannelRuns() throws IOException {
        ClassDesc builder = ClassDesc.ofInternalName("net/minecraftforge/network/ChannelBuilder");
        ClassDesc connection = ClassDesc.ofInternalName("net/minecraftforge/network/payload/PayloadConnection");
        ClassDesc protocol = ClassDesc.ofInternalName("net/minecraftforge/network/payload/PayloadProtocol");
        ClassDesc flow = ClassDesc.ofInternalName("net/minecraftforge/network/payload/PayloadFlow");
        ClassDesc channel = ClassDesc.ofInternalName("net/minecraftforge/network/Channel");
        ClassDesc networkProtocol = ClassDesc.ofInternalName("net/minecraftforge/network/NetworkProtocol");
        ClassDesc distributor = ClassDesc.ofInternalName("net/minecraftforge/network/PacketDistributor");
        ClassDesc type = ClassDesc.of("net.minecraft.network.protocol.common.custom.CustomPacketPayload$Type");
        ClassDesc codec = ClassDesc.of("net.minecraft.network.codec.StreamCodec");
        ClassDesc biConsumer = ClassDesc.of("java.util.function.BiConsumer");
        MethodTypeDesc add = MethodTypeDesc.of(flow, type, codec, biConsumer);
        Path jar = jar("payload.jar", Map.of(), null, code -> {
            code.ldc("example:main");
            code.invokestatic(builder, "named", MethodTypeDesc.of(builder, STRING));
            code.invokevirtual(builder, "optionalServer", MethodTypeDesc.of(builder));
            code.invokevirtual(builder, "payloadChannel", MethodTypeDesc.of(connection));
            code.invokeinterface(connection, "play", MethodTypeDesc.of(protocol));
            code.invokeinterface(protocol, "bidirectional", MethodTypeDesc.of(ConstantDescs.CD_Object));
            code.checkcast(flow);
            code.aconst_null();
            code.aconst_null();
            code.aconst_null();
            code.invokeinterface(flow, "add", add);
            code.aconst_null();
            code.aconst_null();
            code.aconst_null();
            code.invokeinterface(flow, "addMain", add);
            code.invokeinterface(flow, "build", MethodTypeDesc.of(channel));
            code.pop();
            code.aconst_null();
            code.invokeinterface(connection, "configuration", MethodTypeDesc.of(protocol));
            code.pop();
            // ADR-0051 101, as supermartijn642corelib's PacketChannel: a channel of any phase.
            code.aconst_null();
            code.invokeinterface(connection, "any", MethodTypeDesc.of(protocol));
            code.pop();
            code.getstatic(networkProtocol, "PLAY", networkProtocol);
            code.pop();
            for (String target : List.of("TRACKING_ENTITY_AND_SELF", "TRACKING_CHUNK", "NEAR")) {
                code.getstatic(distributor, target, distributor);
                code.pop();
            }
            code.aconst_null();
            code.invokeinterface(connection, "login", MethodTypeDesc.of(protocol));
            code.pop();
        });
        assertEquals(
                List.of("net/minecraftforge/network/payload/PayloadConnection.login"),
                ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * ADR-0051 33: Forge's client events are named on a client, where the host does not pass them all on, and not on a
     * server, where Forge never posts them; other client classes are named on both.
     */
    @Test
    void clientEventsAreNamedOnAClientOnly() throws IOException {
        ClassDesc tooltips = ClassDesc.ofInternalName("net/minecraftforge/client/event/RenderTooltipEvent");
        ClassDesc hooks = ClassDesc.ofInternalName("net/minecraftforge/client/ForgeHooksClient");
        Path jar = jar("client-events.jar", Map.of(), null, code -> {
            code.getstatic(tooltips, "BUS", EVENT_BUS);
            code.pop();
            code.ldc(hooks);
            code.pop();
        });
        assertEquals(
                List.of(
                        "net/minecraftforge/client/ForgeHooksClient",
                        // ADR-0051 66: the class runs as an outer class; its BUS is named.
                        "net/minecraftforge/client/event/RenderTooltipEvent.BUS"),
                ForgeOnNeoForgeScope.unsupported(jar));
        assertEquals(
                List.of("net/minecraftforge/client/ForgeHooksClient"), ForgeOnNeoForgeScope.unsupported(jar, true));
    }

    /**
     * ADR-0051 39 and 66, as Iceberg: a mod that looks Forge's client item extensions up and reads their font runs on a
     * server and on a client, where the host answers them from NeoForge's. Their other members, and a class of the mod
     * that implements them, are named on a client: nothing reads a Forge item's own extensions there.
     */
    @Test
    void clientItemExtensionsAreLookedUpOnAClientToo() throws IOException {
        ClassDesc extensions = ClassDesc.ofInternalName(ForgeOnNeoForgeScope.ITEM_EXTENSIONS);
        ClassDesc fontContext = ClassDesc.ofInternalName(ForgeOnNeoForgeScope.ITEM_EXTENSIONS + "$FontContext");
        ClassDesc stack = ClassDesc.of("net.minecraft.world.item.ItemStack");
        Path jar = jar("item-extensions.jar", Map.of(), null, code -> {
            code.aconst_null();
            code.invokestatic(extensions, "of", MethodTypeDesc.of(extensions, stack), true);
            code.aconst_null();
            code.getstatic(fontContext, "TOOLTIP", fontContext);
            code.invokeinterface(
                    extensions,
                    "getFont",
                    MethodTypeDesc.of(ClassDesc.of("net.minecraft.client.gui.Font"), stack, fontContext));
            code.pop();
        });
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(jar));
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(jar, true));

        Path armPose = jar("item-extensions-arm-pose.jar", Map.of(), null, code -> {
            code.aconst_null();
            code.aconst_null();
            code.aconst_null();
            code.aconst_null();
            code.invokeinterface(
                    extensions,
                    "getArmPose",
                    MethodTypeDesc.of(
                            ClassDesc.of("net.minecraft.client.model.HumanoidModel$ArmPose"),
                            ClassDesc.of("net.minecraft.world.entity.LivingEntity"),
                            ClassDesc.of("net.minecraft.world.InteractionHand"),
                            stack));
            code.pop();
        });
        assertEquals(
                List.of(ForgeOnNeoForgeScope.ITEM_EXTENSIONS + ".getArmPose"),
                ForgeOnNeoForgeScope.unsupported(armPose));
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(armPose, true));

        byte[] implementer =
                ClassFile.of().build(ClassDesc.of("example.Extensions"), type -> type.withInterfaceSymbols(extensions));
        Set<String> client = new TreeSet<>();
        ForgeOnNeoForgeScope.collect(implementer, client, false);
        assertEquals(Set.of(ForgeOnNeoForgeScope.ITEM_EXTENSIONS), client);
        Set<String> server = new TreeSet<>();
        ForgeOnNeoForgeScope.collect(implementer, server, true);
        assertEquals(Set.of(), server);
    }

    /**
     * ADR-0051 66, as Iceberg: Forge's {@code RenderTooltipEvent} named as the outer class of {@code GatherComponents}
     * runs; its {@code BUS}, or the class in a descriptor (a listener of all its events), is named on a client, where
     * none of its other events is passed on. On a server, where Forge never posts it, all of it runs.
     */
    @Test
    void theRenderTooltipEventRunsOnlyAsAnOuterClassOnAClient() throws IOException {
        ClassDesc gather = ClassDesc.ofInternalName(ForgeOnNeoForgeScope.RENDER_TOOLTIP_EVENT + "$GatherComponents");
        ClassDesc outer = ClassDesc.ofInternalName(ForgeOnNeoForgeScope.RENDER_TOOLTIP_EVENT);
        byte[] nested = ClassFile.of()
                .build(
                        ClassDesc.of("example.Listener"),
                        type -> type.with(java.lang.classfile.attribute.InnerClassesAttribute.of(
                                        java.lang.classfile.attribute.InnerClassInfo.of(
                                                gather,
                                                java.util.Optional.of(outer),
                                                java.util.Optional.of("GatherComponents"),
                                                ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC | ClassFile.ACC_FINAL)))
                                .withMethodBody(
                                        "onGather",
                                        MethodTypeDesc.of(ConstantDescs.CD_void, gather),
                                        ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC,
                                        CodeBuilder::return_));
        Set<String> found = new TreeSet<>();
        ForgeOnNeoForgeScope.collect(nested, found, false);
        assertEquals(Set.of(), found);

        byte[] wide = ClassFile.of()
                .build(
                        ClassDesc.of("example.Listener"),
                        type -> type.withMethodBody(
                                "onTooltip",
                                MethodTypeDesc.of(ConstantDescs.CD_void, outer),
                                ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC,
                                code -> {
                                    code.getstatic(
                                            outer, "BUS", ClassDesc.of("net.minecraftforge.eventbus.api.bus.EventBus"));
                                    code.pop();
                                    code.return_();
                                }));
        Set<String> client = new TreeSet<>();
        ForgeOnNeoForgeScope.collect(wide, client, false);
        assertEquals(
                Set.of(ForgeOnNeoForgeScope.RENDER_TOOLTIP_EVENT, ForgeOnNeoForgeScope.RENDER_TOOLTIP_EVENT + ".BUS"),
                client);
        Set<String> server = new TreeSet<>();
        ForgeOnNeoForgeScope.collect(wide, server, true);
        assertEquals(Set.of(), server);
    }

    /**
     * ADR-0051 42, as Simple Voice Chat and spark: Forge's GUI layers and client command handler behave on a server as
     * on MinecraftForge's; on a client, of the GUI layers what the host does not pass on (ADR-0051 52) is named, and of
     * the client command handler its dispatcher (ADR-0051 49), which a server does not name.
     */
    @Test
    void guiLayersAndClientCommandsAreNamedOnAClientOnly() throws IOException {
        ClassDesc draw = ClassDesc.ofInternalName("net/minecraftforge/client/gui/overlay/ForgeLayeredDraw");
        ClassDesc layer = ClassDesc.ofInternalName("net/minecraftforge/client/gui/overlay/ForgeLayer");
        ClassDesc handler = ClassDesc.ofInternalName("net/minecraftforge/client/ClientCommandHandler");
        ClassDesc source = ClassDesc.ofInternalName("net/minecraftforge/client/ClientCommandSourceStack");
        ClassDesc identifier = ClassDesc.of("net.minecraft.resources.Identifier");
        Path jar = jar("client-classes.jar", Map.of(), null, code -> {
            code.aconst_null();
            code.aconst_null();
            code.aconst_null();
            code.invokevirtual(draw, "add", MethodTypeDesc.of(draw, identifier, layer));
            code.aconst_null();
            code.aconst_null();
            code.aconst_null();
            code.invokevirtual(draw, "replace", MethodTypeDesc.of(draw, identifier, identifier, layer));
            code.pop();
            code.invokestatic(handler, "getSource", MethodTypeDesc.of(source));
            code.pop();
            code.invokestatic(
                    handler,
                    "getDispatcher",
                    MethodTypeDesc.of(ClassDesc.of("com.mojang.brigadier.CommandDispatcher")));
            code.pop();
        });
        assertEquals(
                List.of(
                        "net/minecraftforge/client/ClientCommandHandler.getDispatcher",
                        "net/minecraftforge/client/gui/overlay/ForgeLayeredDraw.replace"),
                ForgeOnNeoForgeScope.unsupported(jar));
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(jar, true));
    }

    /**
     * ADR-0051 52, as Simple Voice Chat: on a client, adding a GUI layer in Forge's overlay event, moving it among the
     * vanilla names, and reading the name tag event are passed on; changing a name tag's text is not, so it is named.
     */
    @Test
    void guiLayerAddsAndNameTagReadsAreNotNamedOnAClient() throws IOException {
        ClassDesc overlays = ClassDesc.ofInternalName("net/minecraftforge/client/event/AddGuiOverlayLayersEvent");
        ClassDesc draw = ClassDesc.ofInternalName("net/minecraftforge/client/gui/overlay/ForgeLayeredDraw");
        ClassDesc layer = ClassDesc.ofInternalName("net/minecraftforge/client/gui/overlay/ForgeLayer");
        ClassDesc tags = ClassDesc.ofInternalName("net/minecraftforge/client/event/RenderNameTagEvent");
        ClassDesc identifier = ClassDesc.of("net.minecraft.resources.Identifier");
        ClassDesc component = ClassDesc.of("net.minecraft.network.chat.Component");
        ClassDesc state = ClassDesc.of("net.minecraft.client.renderer.entity.state.EntityRenderState");
        Path jar = jar("voice-chat-like.jar", Map.of(), null, code -> {
            code.getstatic(overlays, "BUS", EVENT_BUS);
            code.getstatic(tags, "BUS", EVENT_BUS);
            code.pop2();
            code.aconst_null();
            code.invokevirtual(overlays, "getLayeredDraw", MethodTypeDesc.of(draw));
            code.getstatic(draw, "VANILLA_ROOT", identifier);
            code.aconst_null();
            code.getstatic(draw, "POTION_EFFECTS", identifier);
            code.invokevirtual(draw, "putBelow", MethodTypeDesc.of(draw, identifier, identifier, identifier));
            code.aconst_null();
            code.aconst_null();
            code.invokevirtual(draw, "add", MethodTypeDesc.of(draw, identifier, layer));
            code.pop();
            code.aconst_null();
            code.invokevirtual(tags, "getState", MethodTypeDesc.of(state));
            code.pop();
            code.aconst_null();
            code.aconst_null();
            code.invokevirtual(tags, "setContent", MethodTypeDesc.of(ConstantDescs.CD_void, component));
        });
        assertEquals(
                List.of("net/minecraftforge/client/event/RenderNameTagEvent.setContent"),
                ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * ADR-0051 43, as Simple Voice Chat and spark: Forge's permission API, which NeoForge's answers; Forge's own handler
     * choice stays named, as NeoForge's setting chooses the handler.
     */
    @Test
    void permissionNodesAreNotNamedButHandlerChoiceIs() throws IOException {
        ClassDesc api = ClassDesc.ofInternalName("net/minecraftforge/server/permission/PermissionAPI");
        ClassDesc nodes =
                ClassDesc.ofInternalName("net/minecraftforge/server/permission/events/PermissionGatherEvent$Nodes");
        ClassDesc handlers =
                ClassDesc.ofInternalName("net/minecraftforge/server/permission/events/PermissionGatherEvent$Handler");
        ClassDesc node = ClassDesc.ofInternalName("net/minecraftforge/server/permission/nodes/PermissionNode");
        ClassDesc context =
                ClassDesc.ofInternalName("net/minecraftforge/server/permission/nodes/PermissionDynamicContext");
        ClassDesc bus = ClassDesc.ofInternalName("net/minecraftforge/eventbus/api/bus/EventBus");
        Path jar = jar("permission.jar", Map.of(), null, code -> {
            code.getstatic(nodes, "BUS", bus);
            code.pop();
            code.aconst_null();
            code.aconst_null();
            code.aconst_null();
            code.invokestatic(
                    api,
                    "getOfflinePermission",
                    MethodTypeDesc.of(
                            ConstantDescs.CD_Object, ClassDesc.of("java.util.UUID"), node, context.arrayType()));
            code.pop();
            code.getstatic(handlers, "BUS", bus);
            code.pop();
        });
        assertEquals(
                List.of("net/minecraftforge/server/permission/events/PermissionGatherEvent$Handler"),
                ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * ADR-0051 101, as supermartijn642corelib's {@code WidgetContainerScreen}: Forge's container screen background and
     * foreground events posted through Forge's own client event factory run on a client, and on a server the class is as
     * on MinecraftForge's. Its other methods, and other uses of the class, are named on a client.
     */
    @Test
    void theContainerScreenEventsOfForgesClientFactoryRun() throws IOException {
        ClassDesc factory = ClassDesc.ofInternalName("net/minecraftforge/client/event/ForgeEventFactoryClient");
        MethodTypeDesc render = MethodTypeDesc.of(
                ConstantDescs.CD_void,
                ClassDesc.of("net.minecraft.client.gui.screens.inventory.AbstractContainerScreen"),
                ClassDesc.of("net.minecraft.client.gui.GuiGraphicsExtractor"),
                ConstantDescs.CD_int,
                ConstantDescs.CD_int);
        Path runs = jar("container-screen.jar", Map.of(), null, code -> {
            for (String method : List.of("onContainerRenderBackground", "onContainerRenderForeground")) {
                code.aconst_null();
                code.aconst_null();
                code.iconst_0();
                code.iconst_0();
                code.invokestatic(factory, method, render);
            }
        });
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(runs));
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(runs, true));

        Path other = jar("factory-other.jar", Map.of(), null, code -> {
            code.aconst_null();
            code.invokestatic(
                    factory, "onScreenOpening", MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_Object));
            code.aconst_null();
            code.checkcast(factory);
            code.pop();
        });
        assertEquals(
                List.of(
                        "net/minecraftforge/client/event/ForgeEventFactoryClient",
                        "net/minecraftforge/client/event/ForgeEventFactoryClient.onScreenOpening"),
                ForgeOnNeoForgeScope.unsupported(other));
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(other, true));
    }

    /**
     * ADR-0051 102, as supermartijn642corelib: a listener of Forge's creative tab contents event reads the tab and adds
     * stacks; the event's map, through which a mod could reorder or remove the tab's entries, is named.
     */
    @Test
    void aCreativeTabListenerMayAddStacksButNotReadTheMap() throws IOException {
        ClassDesc event = ClassDesc.ofInternalName("net/minecraftforge/event/BuildCreativeModeTabContentsEvent");
        ClassDesc visibility = ClassDesc.of("net.minecraft.world.item.CreativeModeTab$TabVisibility");
        ClassDesc stack = ClassDesc.of("net.minecraft.world.item.ItemStack");
        Path adds = jar("creative-tab.jar", Map.of(), null, code -> {
            code.getstatic(event, "BUS", ClassDesc.of("net.minecraftforge.eventbus.api.bus.EventBus"));
            code.pop();
            code.aconst_null();
            code.checkcast(event);
            code.invokevirtual(
                    event, "getTab", MethodTypeDesc.of(ClassDesc.of("net.minecraft.world.item.CreativeModeTab")));
            code.pop();
            code.aconst_null();
            code.checkcast(event);
            code.aconst_null();
            code.aconst_null();
            code.invokevirtual(event, "accept", MethodTypeDesc.of(ConstantDescs.CD_void, stack, visibility));
        });
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(adds));

        Path map = jar("creative-tab-map.jar", Map.of(), null, code -> {
            code.aconst_null();
            code.checkcast(event);
            code.invokevirtual(
                    event,
                    "getEntries",
                    MethodTypeDesc.of(ClassDesc.of("net.minecraftforge.common.util.MutableHashedLinkedMap")));
            code.pop();
        });
        assertEquals(
                List.of(
                        "net/minecraftforge/common/util/MutableHashedLinkedMap",
                        "net/minecraftforge/event/BuildCreativeModeTabContentsEvent.getEntries"),
                ForgeOnNeoForgeScope.unsupported(map));
    }

    /**
     * ADR-0051 121, as supermartijn642corelib: a listener of Forge's {@code IdMappingEvent} on its static bus, which
     * reads the event, runs. Posting one, with the event's constructor or its {@code IdRemapping}, is still named.
     */
    @Test
    void anIdMappingListenerRunsButPostingOneIsNamed() throws IOException {
        ClassDesc event = ClassDesc.ofInternalName("net/minecraftforge/registries/IdMappingEvent");
        ClassDesc remapping = ClassDesc.ofInternalName("net/minecraftforge/registries/IdMappingEvent$ModRemapping");
        ClassDesc identifier = ClassDesc.of("net.minecraft.resources.Identifier");
        Path listens = jar("id-mapping.jar", Map.of(), null, code -> {
            code.getstatic(event, "BUS", ClassDesc.of("net.minecraftforge.eventbus.api.bus.EventBus"));
            code.pop();
            code.aconst_null();
            code.checkcast(event);
            code.aconst_null();
            code.invokevirtual(
                    event,
                    "getRemaps",
                    MethodTypeDesc.of(ClassDesc.of("com.google.common.collect.ImmutableList"), identifier));
            code.pop();
            code.aconst_null();
            code.checkcast(remapping);
            code.getfield(remapping, "newId", ConstantDescs.CD_int);
            code.pop();
            code.aconst_null();
            code.checkcast(event);
            code.invokevirtual(event, "isFrozen", MethodTypeDesc.of(ConstantDescs.CD_boolean));
            code.pop();
        });
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(listens));

        ClassDesc idRemapping = ClassDesc.ofInternalName("net/minecraftforge/registries/IdMappingEvent$IdRemapping");
        Path posts = jar("id-mapping-post.jar", Map.of(), null, code -> {
            code.new_(event);
            code.dup();
            code.aconst_null();
            code.iconst_1();
            code.invokespecial(
                    event,
                    "<init>",
                    MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_Map, ConstantDescs.CD_boolean));
            code.pop();
            code.new_(idRemapping);
            code.pop();
        });
        assertEquals(
                List.of(
                        "net/minecraftforge/registries/IdMappingEvent$IdRemapping",
                        "net/minecraftforge/registries/IdMappingEvent.<init>"),
                ForgeOnNeoForgeScope.unsupported(posts));
    }

    /**
     * ADR-0051 63, as GlitchCore: a call of Forge's {@code ForgeHooksClient.registerLayerDefinition} runs, on a client and
     * a server. Forge's other hooks stay named, and so does any use of the class other than a call of that member: a
     * class constant, a Mixin's target in a class that also calls the member (ADR-0051 161 allows the target alone), a Mixin's {@code targets} string, a cast and a
     * descriptor.
     */
    @Test
    void theLayerDefinitionHookRunsButForgesOtherHooksAndOtherUsesOfTheClassAreNamed() throws IOException {
        ClassDesc hooks = ClassDesc.ofInternalName("net/minecraftforge/client/ForgeHooksClient");
        ClassDesc location = ClassDesc.ofInternalName("net/minecraft/client/model/geom/ModelLayerLocation");
        MethodTypeDesc register =
                MethodTypeDesc.of(ConstantDescs.CD_void, location, ClassDesc.of("java.util.function.Supplier"));
        Path runs = jar("layer-definition.jar", Map.of(), null, code -> {
            code.aconst_null();
            code.aconst_null();
            code.invokestatic(hooks, "registerLayerDefinition", register);
        });
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(runs));
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(runs, true));

        Path drawScreen = jar("draw-screen.jar", Map.of(), null, code -> {
            code.aconst_null();
            code.aconst_null();
            code.invokestatic(hooks, "registerLayerDefinition", register);
            code.aconst_null();
            code.invokestatic(hooks, "drawScreen", MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_Object));
        });
        assertEquals(
                List.of("net/minecraftforge/client/ForgeHooksClient.drawScreen"),
                ForgeOnNeoForgeScope.unsupported(drawScreen));

        Path cast = jar("cast.jar", Map.of(), null, code -> {
            code.aconst_null();
            code.checkcast(hooks);
            code.pop();
        });
        assertEquals(
                List.of("net/minecraftforge/client/ForgeHooksClient"), ForgeOnNeoForgeScope.unsupported(cast, true));

        Path field = jar("field.jar", Map.of(), null, code -> {
            code.aconst_null();
            code.aconst_null();
            code.invokestatic(hooks, "registerLayerDefinition", register);
            code.aconst_null();
            code.invokestatic(ClassDesc.of("example.Other"), "take", MethodTypeDesc.of(ConstantDescs.CD_void, hooks));
        });
        assertEquals(List.of("net/minecraftforge/client/ForgeHooksClient"), ForgeOnNeoForgeScope.unsupported(field));

        ClassDesc mixin = ClassDesc.of("org.spongepowered.asm.mixin.Mixin");
        for (AnnotationValue target : List.of(
                AnnotationValue.ofClass(hooks),
                AnnotationValue.ofString("net.minecraftforge.client.ForgeHooksClient"),
                AnnotationValue.ofString("net/minecraftforge/client/ForgeHooksClient"))) {
            String element = target instanceof AnnotationValue.OfClass ? "value" : "targets";
            // The class also calls the allowed member, so a slash-form string shares its pool entry with the class
            // entry of the call.
            byte[] bytes = ClassFile.of()
                    .build(
                            ClassDesc.of("example.ClientHooksMixin"),
                            type -> type.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                                            mixin, AnnotationElement.of(element, AnnotationValue.ofArray(target)))))
                                    .withMethodBody(
                                            "register",
                                            MethodTypeDesc.of(ConstantDescs.CD_void),
                                            ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC,
                                            code -> {
                                                code.aconst_null();
                                                code.aconst_null();
                                                code.invokestatic(hooks, "registerLayerDefinition", register);
                                                code.return_();
                                            }));
            Set<String> found = new TreeSet<>();
            ForgeOnNeoForgeScope.collect(bytes, found);
            assertEquals(Set.of("net/minecraftforge/client/ForgeHooksClient"), found, target::toString);
        }
        // ADR-0051 161: only the @Mixin target, which a CALL_SITE rule moves on 26.1 to 26.1.2.
        byte[] targetOnly = ClassFile.of()
                .build(
                        ClassDesc.of("example.ClientHooksMixin"),
                        type -> type.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                                mixin,
                                AnnotationElement.of(
                                        "value", AnnotationValue.ofArray(AnnotationValue.ofClass(hooks)))))));
        Set<String> found = new TreeSet<>();
        ForgeOnNeoForgeScope.collect(targetOnly, found);
        assertEquals(Set.of(), found);
    }

    /**
     * ADR-0051 133, as JourneyMap's {@code ClientHooksMixin}: a mixin may name Forge's {@code ForgeLayerInstance} as its
     * {@code @Mixin} target, which a {@code CALL_SITE} rule moves to the game's {@code Gui}; any other use of the class
     * is still a reason, in that mixin too.
     */
    @Test
    void aMixinMayNameForgesLayerInstanceAsItsTargetOnly() {
        ClassDesc layers = ClassDesc.ofInternalName("net/minecraftforge/client/gui/overlay/ForgeLayerInstance");
        ClassDesc screen = ClassDesc.ofInternalName("net/minecraft/client/gui/screens/Screen");
        ClassDesc mixin = ClassDesc.of("org.spongepowered.asm.mixin.Mixin");
        ClassDesc shadow = ClassDesc.of("org.spongepowered.asm.mixin.Shadow");
        Annotation target = Annotation.of(
                mixin, AnnotationElement.of("value", AnnotationValue.ofArray(AnnotationValue.ofClass(layers))));
        Set<String> found = new TreeSet<>();
        ForgeOnNeoForgeScope.collect(layerMixin(target, shadow, null), found);
        assertEquals(Set.of(), found);

        // A call of a member of the class, a field of its type, a string naming it, or another annotation naming it.
        Body call = code -> {
            code.aconst_null();
            code.invokevirtual(layers, "screen", MethodTypeDesc.of(screen));
            code.pop();
        };
        Body string = code -> {
            code.ldc("net.minecraftforge.client.gui.overlay.ForgeLayerInstance");
            code.pop();
        };
        Body field = code -> {
            code.aconst_null();
            code.getfield(ClassDesc.of("example.Other"), "layers", layers);
            code.pop();
        };
        for (Body body : List.of(call, string, field)) {
            Set<String> named = new TreeSet<>();
            ForgeOnNeoForgeScope.collect(layerMixin(target, shadow, body), named);
            assertEquals(Set.of("net/minecraftforge/client/gui/overlay/ForgeLayerInstance"), named);
        }
        Set<String> otherAnnotation = new TreeSet<>();
        ForgeOnNeoForgeScope.collect(
                layerMixin(
                        target,
                        ClassDesc.of("example.Marker"),
                        null,
                        AnnotationElement.of("value", AnnotationValue.ofClass(layers))),
                otherAnnotation);
        assertEquals(Set.of("net/minecraftforge/client/gui/overlay/ForgeLayerInstance"), otherAnnotation);

        // A @Pseudo mixin's missing target is not reported by the link check, so the name is a reason.
        byte[] pseudo = ClassFile.of()
                .transformClass(ClassFile.of().parse(layerMixin(target, shadow, null)), (builder, element) -> {
                    if (element instanceof RuntimeInvisibleAnnotationsAttribute) {
                        builder.with(RuntimeInvisibleAnnotationsAttribute.of(
                                target, Annotation.of(ClassDesc.of("org.spongepowered.asm.mixin.Pseudo"))));
                    } else {
                        builder.with(element);
                    }
                });
        Set<String> pseudoNamed = new TreeSet<>();
        ForgeOnNeoForgeScope.collect(pseudo, pseudoNamed);
        assertEquals(Set.of("net/minecraftforge/client/gui/overlay/ForgeLayerInstance"), pseudoNamed);

        // Without @Mixin the name is a reason.
        Set<String> notMixin = new TreeSet<>();
        ForgeOnNeoForgeScope.collect(
                layerMixin(
                        Annotation.of(
                                ClassDesc.of("example.Marker"),
                                AnnotationElement.of("value", AnnotationValue.ofClass(layers))),
                        shadow,
                        null),
                notMixin);
        assertEquals(Set.of("net/minecraftforge/client/gui/overlay/ForgeLayerInstance"), notMixin);
    }

    /**
     * A mixin class with {@code annotation}, a method {@code screen()} with an annotation of {@code methodAnnotation} (with
     * {@code elements}), and a method {@code handle()} with {@code body}, when given.
     */
    private static byte[] layerMixin(
            Annotation annotation, ClassDesc methodAnnotation, Body body, AnnotationElement... elements) {
        ClassDesc screen = ClassDesc.ofInternalName("net/minecraft/client/gui/screens/Screen");
        return ClassFile.of().build(ClassDesc.of("example.ClientHooksMixin"), type -> {
            type.with(RuntimeInvisibleAnnotationsAttribute.of(annotation));
            type.withMethod(
                    "screen",
                    MethodTypeDesc.of(screen),
                    ClassFile.ACC_PROTECTED | ClassFile.ACC_ABSTRACT,
                    method -> method.with(
                            RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(methodAnnotation, elements))));
            if (body != null) {
                type.withMethodBody(
                        "handle",
                        MethodTypeDesc.of(ConstantDescs.CD_void),
                        ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC,
                        code -> {
                            body.emit(code);
                            code.return_();
                        });
            }
        });
    }

    /**
     * ADR-0051 106, as supermartijn642corelib's {@code GameDataMixin}: a mixin class may name Forge's {@code GameData}
     * and {@code ObjectHolderRegistry} in its Mixin annotations, which the link check judges; the same names in a
     * class that is not a mixin, or a call into one of them from a mixin, are still named.
     */
    @Test
    void forgesRegistrationIsNamedOnlyOutsideAMixinsAnnotations() {
        ClassDesc gameData = ClassDesc.ofInternalName("net/minecraftforge/registries/GameData");
        ClassDesc mixin = ClassDesc.of("org.spongepowered.asm.mixin.Mixin");
        ClassDesc inject = ClassDesc.of("org.spongepowered.asm.mixin.injection.Inject");
        ClassDesc at = ClassDesc.of("org.spongepowered.asm.mixin.injection.At");
        String holders = "Lnet/minecraftforge/registries/ObjectHolderRegistry;applyObjectHolders("
                + "Lnet/minecraft/resources/Identifier;)V";
        Annotation injection = Annotation.of(
                inject,
                AnnotationElement.of(
                        "method", AnnotationValue.ofArray(AnnotationValue.ofString("postRegisterEvents()V"))),
                AnnotationElement.of(
                        "at",
                        AnnotationValue.ofArray(AnnotationValue.ofAnnotation(Annotation.of(
                                at,
                                AnnotationElement.ofString("value", "INVOKE"),
                                AnnotationElement.ofString("target", holders))))));
        for (boolean isMixin : List.of(true, false)) {
            for (boolean calls : List.of(false, true)) {
                byte[] bytes = ClassFile.of().build(ClassDesc.of("example.GameDataMixin"), type -> {
                    if (isMixin) {
                        type.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                                mixin,
                                AnnotationElement.of(
                                        "value", AnnotationValue.ofArray(AnnotationValue.ofClass(gameData))))));
                    }
                    type.withMethodBody(
                            "afterHolders",
                            MethodTypeDesc.of(ConstantDescs.CD_void),
                            ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC,
                            code -> {
                                if (calls) {
                                    code.invokestatic(
                                            gameData,
                                            "getRegistrationOrder",
                                            MethodTypeDesc.of(ClassDesc.of("java.util.Set")));
                                    code.pop();
                                }
                                code.return_();
                            });
                    type.withMethod(
                            "annotated",
                            MethodTypeDesc.of(ConstantDescs.CD_void),
                            ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC,
                            method -> method.with(RuntimeInvisibleAnnotationsAttribute.of(injection))
                                    .withCode(CodeBuilder::return_));
                });
                Set<String> found = new TreeSet<>();
                ForgeOnNeoForgeScope.collect(bytes, found);
                Set<String> expected = new TreeSet<>();
                if (!isMixin) {
                    expected.add("net/minecraftforge/registries/ObjectHolderRegistry");
                }
                if (calls) {
                    expected.add("net/minecraftforge/registries/GameData");
                }
                assertEquals(expected, found, "mixin " + isMixin + ", calls " + calls);
            }
        }
    }

    private interface Body {
        void emit(CodeBuilder code);
    }

    /** A jar with one class {@code example/Mod} whose method {@code run(FMLJavaModLoadingContext)} has {@code body}. */
    private Path jar(String name, Map<String, String> files, Manifest manifest, Body body) throws IOException {
        byte[] bytes = ClassFile.of()
                .build(
                        ClassDesc.of("example.Mod"),
                        type -> type.withMethodBody(
                                "run",
                                MethodTypeDesc.of(ConstantDescs.CD_void, CONTEXT),
                                ClassFile.ACC_PUBLIC,
                                code -> {
                                    body.emit(code);
                                    code.return_();
                                }));
        Path jar = directory.resolve(name);
        try (OutputStream out = Files.newOutputStream(jar);
                JarOutputStream output =
                        manifest != null ? new JarOutputStream(out, manifest) : new JarOutputStream(out)) {
            output.putNextEntry(new JarEntry("example/Mod.class"));
            output.write(bytes);
            output.closeEntry();
            for (Map.Entry<String, String> file : files.entrySet()) {
                output.putNextEntry(new JarEntry(file.getKey()));
                output.write(file.getValue().getBytes(StandardCharsets.UTF_8));
                output.closeEntry();
            }
        }
        return jar;
    }
}
