package dev.plexusmodloader.compat.forge;

import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.internal.transform.MethodTarget;
import dev.plexusmodloader.internal.transform.RedirectCall;
import dev.plexusmodloader.internal.transform.TransformFailurePolicy;
import dev.plexusmodloader.internal.transform.TransformRuleDefinition;
import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.instruction.InvokeInstruction;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Forge on NeoForge (ADR-0051 decision 34): NeoForge 26.1.0.19-beta and 26.1.1.15-beta stop the game on a mod's {@code
 * pack.mcmeta} that Minecraft's codec rejects ({@link ForgePackMetadataCheck}), where MinecraftForge and NeoForge
 * 26.1.2.122 read it on. This rule gives those releases the fallback of NeoForge 26.1.2.122: the first {@code
 * PackResources.getMetadataSection} call of {@code ResourcePackLoader.readMeta}, which reads the pack section of the
 * pack type, becomes a call of the game layer's {@code PackMetadataFallback.packMetadata}, which reads the section again
 * as {@code PackMetadataSection.FALLBACK_TYPE} when the codec rejects it.
 *
 * <p>The host adds the rule only when Forge mods are handed over and the release has no fallback of its own; {@link
 * #fits} checks the call before launch, and without it the Forge mods with such metadata stay left out ({@code
 * PLEXUS-COMPAT-229}), as before.
 *
 * <p>Thread: stateless.
 */
final class NeoForgePackMetadataFallback {

    static final String RULE_ID = "plexus:neoforge_pack_metadata_fallback";
    static final String HOOKS = "PackMetadataFallback";
    static final String HOOK = "packMetadata";

    static final MethodTarget READ_META = new MethodTarget(
            "net/neoforged/neoforge/resource/ResourcePackLoader",
            ForgePackMetadataCheck.READ_META,
            "(Lnet/minecraft/server/packs/PackType;Lnet/minecraft/server/packs/PackLocationInfo;"
                    + "Lnet/minecraft/server/packs/repository/Pack$ResourcesSupplier;)"
                    + "Lnet/minecraft/server/packs/repository/Pack$Metadata;");

    static final MethodTarget GET_METADATA_SECTION = new MethodTarget(
            "net/minecraft/server/packs/PackResources",
            "getMetadataSection",
            "(Lnet/minecraft/server/packs/metadata/MetadataSectionType;)Ljava/lang/Object;");

    /** The call that gives the first {@code getMetadataSection} its argument: the pack section of the pack type. */
    static final String METADATA_TYPE_FOR_PACK_TYPE = "metadataTypeForPackType";

    private NeoForgePackMetadataFallback() {}

    /** The rule for {@code gameVersion}, with its hook in {@code gameLayerPackage}'s {@code PackMetadataFallback}. */
    static TransformRuleDefinition rule(String gameVersion, String gameLayerPackage) {
        return new TransformRuleDefinition(
                RULE_ID,
                "plexus",
                gameVersion,
                Set.of(GameSide.CLIENT, GameSide.DEDICATED_SERVER),
                READ_META,
                new RedirectCall(GET_METADATA_SECTION, 0, gameLayerPackage + "/" + HOOKS, HOOK),
                TransformFailurePolicy.DISABLE_RULE);
    }

    /**
     * Whether {@code neoForgeUniversal}'s {@code ResourcePackLoader.readMeta} has the call the rule rewrites: its first
     * {@code PackResources.getMetadataSection} call, directly after {@code metadataTypeForPackType}.
     *
     * @throws IOException when the jar or the class cannot be read
     */
    static boolean fits(Path neoForgeUniversal) throws IOException {
        try (JarFile jar = new JarFile(neoForgeUniversal.toFile())) {
            JarEntry entry = jar.getJarEntry(ForgePackMetadataCheck.RESOURCE_PACK_LOADER);
            if (entry == null) {
                return false;
            }
            ClassModel model;
            try (InputStream input = jar.getInputStream(entry)) {
                model = ClassFile.of().parse(input.readAllBytes());
            } catch (IllegalArgumentException e) {
                throw new IOException(
                        ForgePackMetadataCheck.RESOURCE_PACK_LOADER + " in " + neoForgeUniversal.getFileName() + ": "
                                + e,
                        e);
            }
            Optional<CodeModel> code = model.methods().stream()
                    .filter(method -> method.methodName().equalsString(READ_META.name())
                            && method.methodType().equalsString(READ_META.descriptor()))
                    .findFirst()
                    .flatMap(MethodModel::code);
            return code.map(NeoForgePackMetadataFallback::firstReadFollowsPackType)
                    .orElse(false);
        }
    }

    private static boolean firstReadFollowsPackType(CodeModel code) {
        InvokeInstruction previous = null;
        for (CodeElement element : code) {
            if (!(element instanceof InvokeInstruction invoke)) {
                continue;
            }
            if (invoke.owner().asInternalName().equals(GET_METADATA_SECTION.ownerInternalName())
                    && invoke.name().equalsString(GET_METADATA_SECTION.name())
                    && invoke.type().equalsString(GET_METADATA_SECTION.descriptor())) {
                return previous != null
                        && previous.owner().asInternalName().equals(READ_META.ownerInternalName())
                        && previous.name().equalsString(METADATA_TYPE_FOR_PACK_TYPE);
            }
            previous = invoke;
        }
        return false;
    }
}
