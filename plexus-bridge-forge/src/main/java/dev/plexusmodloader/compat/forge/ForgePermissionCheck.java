package dev.plexusmodloader.compat.forge;

import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Forge on NeoForge (ADR-0051 43): whether Forge's permission API can be answered by NeoForge's, as the host does it
 * ({@code ForgePermissions} in the host). When NeoForge gathers its permission nodes, the host posts Forge's {@code
 * PermissionGatherEvent.Nodes}, gives NeoForge a node for each Forge node (its name, type, dynamic context keys and
 * default resolver), and sets Forge's {@code PermissionAPI.activeHandler} to a handler that asks NeoForge's {@code
 * PermissionAPI}. This check names the members of Forge's {@code universal} jar and NeoForge's {@code universal} jar
 * that this needs; when one is missing (another release), the Forge mods that name Forge's permission classes are left
 * out ({@code PLEXUS-COMPAT-229}).
 *
 * <p>Thread: stateless.
 */
final class ForgePermissionCheck {

    private static final String FORGE = "net/minecraftforge/server/permission/";
    private static final String NEOFORGE = "net/neoforged/neoforge/server/permission/";
    private static final String COMPONENT = "Lnet/minecraft/network/chat/Component;";
    private static final String PLAYER = "Lnet/minecraft/server/level/ServerPlayer;";

    /** The Forge permission classes Forge mods may name ({@code ForgeOnNeoForgeScope}, ADR-0051 43). */
    static final List<String> FORGE_CLASSES = List.of(
            FORGE + "PermissionAPI",
            FORGE + "events/PermissionGatherEvent",
            FORGE + "events/PermissionGatherEvent$Nodes",
            FORGE + "nodes/PermissionDynamicContext",
            FORGE + "nodes/PermissionDynamicContextKey",
            FORGE + "nodes/PermissionNode",
            FORGE + "nodes/PermissionNode$PermissionResolver",
            FORGE + "nodes/PermissionType",
            FORGE + "nodes/PermissionTypes");

    /** The members of Forge's {@code universal} jar the host uses, as {@code class member descriptor}. */
    static final List<String> FORGE_MEMBERS = members(FORGE);

    /** The members of NeoForge's {@code universal} jar the host uses, as {@code class member descriptor}. */
    static final List<String> NEOFORGE_MEMBERS = List.of(
            NEOFORGE + "events/PermissionGatherEvent$Nodes addNodes (Ljava/lang/Iterable;)V",
            NEOFORGE + "nodes/PermissionNode <init> (Ljava/lang/String;Ljava/lang/String;L" + NEOFORGE
                    + "nodes/PermissionType;L" + NEOFORGE + "nodes/PermissionNode$PermissionResolver;[L" + NEOFORGE
                    + "nodes/PermissionDynamicContextKey;)V",
            NEOFORGE + "nodes/PermissionNode setInformation (" + COMPONENT + COMPONENT + ")L" + NEOFORGE
                    + "nodes/PermissionNode;",
            NEOFORGE + "nodes/PermissionTypes getTypeByName (Ljava/lang/String;)L" + NEOFORGE + "nodes/PermissionType;",
            NEOFORGE + "nodes/PermissionDynamicContextKey <init> (Ljava/lang/Class;Ljava/lang/String;"
                    + "Ljava/util/function/Function;)V",
            NEOFORGE + "nodes/PermissionDynamicContextKey createContext (Ljava/lang/Object;)L" + NEOFORGE
                    + "nodes/PermissionDynamicContext;",
            NEOFORGE + "nodes/PermissionDynamicContext getDynamic ()L" + NEOFORGE
                    + "nodes/PermissionDynamicContextKey;",
            NEOFORGE + "nodes/PermissionDynamicContext getValue ()Ljava/lang/Object;",
            NEOFORGE + "nodes/PermissionNode$PermissionResolver resolve (" + PLAYER + "Ljava/util/UUID;[L" + NEOFORGE
                    + "nodes/PermissionDynamicContext;)Ljava/lang/Object;",
            NEOFORGE + "PermissionAPI getPermission (" + PLAYER + "L" + NEOFORGE + "nodes/PermissionNode;[L" + NEOFORGE
                    + "nodes/PermissionDynamicContext;)Ljava/lang/Object;",
            NEOFORGE + "PermissionAPI getOfflinePermission (Ljava/util/UUID;L" + NEOFORGE + "nodes/PermissionNode;[L"
                    + NEOFORGE + "nodes/PermissionDynamicContext;)Ljava/lang/Object;",
            NEOFORGE + "PermissionAPI getActivePermissionHandler ()Lnet/minecraft/resources/Identifier;");

    private ForgePermissionCheck() {}

    private static List<String> members(String p) {
        String node = "L" + p + "nodes/PermissionNode;";
        String contexts = "[L" + p + "nodes/PermissionDynamicContext;";
        return List.of(
                p + "PermissionAPI activeHandler L" + p + "handler/IPermissionHandler;",
                p + "events/PermissionGatherEvent$Nodes <init> ()V",
                p + "events/PermissionGatherEvent$Nodes BUS Lnet/minecraftforge/eventbus/api/bus/EventBus;",
                p + "events/PermissionGatherEvent$Nodes getNodes ()Ljava/util/Collection;",
                p + "nodes/PermissionNode getNodeName ()Ljava/lang/String;",
                p + "nodes/PermissionNode getType ()L" + p + "nodes/PermissionType;",
                p + "nodes/PermissionNode getDynamics ()[L" + p + "nodes/PermissionDynamicContextKey;",
                p + "nodes/PermissionNode getDefaultResolver ()L" + p + "nodes/PermissionNode$PermissionResolver;",
                p + "nodes/PermissionNode getReadableName ()" + COMPONENT,
                p + "nodes/PermissionNode getDescription ()" + COMPONENT,
                p + "nodes/PermissionType typeName ()Ljava/lang/String;",
                p + "nodes/PermissionNode$PermissionResolver resolve (" + PLAYER + "Ljava/util/UUID;" + contexts
                        + ")Ljava/lang/Object;",
                p + "nodes/PermissionDynamicContextKey typeToken ()Ljava/lang/Class;",
                p + "nodes/PermissionDynamicContextKey name ()Ljava/lang/String;",
                p + "nodes/PermissionDynamicContextKey serializer ()Ljava/util/function/Function;",
                p + "nodes/PermissionDynamicContextKey createContext (Ljava/lang/Object;)L" + p
                        + "nodes/PermissionDynamicContext;",
                p + "nodes/PermissionDynamicContext getDynamic ()L" + p + "nodes/PermissionDynamicContextKey;",
                p + "nodes/PermissionDynamicContext getValue ()Ljava/lang/Object;",
                p + "handler/IPermissionHandler getIdentifier ()Lnet/minecraft/resources/Identifier;",
                p + "handler/IPermissionHandler getRegisteredNodes ()Ljava/util/Set;",
                p + "handler/IPermissionHandler getPermission (" + PLAYER + node + contexts + ")Ljava/lang/Object;",
                p + "handler/IPermissionHandler getOfflinePermission (Ljava/util/UUID;" + node + contexts
                        + ")Ljava/lang/Object;");
    }

    /**
     * The members of {@link #FORGE_MEMBERS} missing from {@code forgeUniversal} and of {@link #NEOFORGE_MEMBERS}
     * missing from {@code neoForgeUniversal}; empty when the host can answer Forge's permission API with NeoForge's.
     *
     * @throws IOException when a jar cannot be read
     */
    static List<String> missing(Path forgeUniversal, Path neoForgeUniversal) throws IOException {
        List<String> missing = new ArrayList<>();
        missing(forgeUniversal, FORGE_MEMBERS, missing);
        missing(neoForgeUniversal, NEOFORGE_MEMBERS, missing);
        return List.copyOf(missing);
    }

    private static void missing(Path jar, List<String> members, List<String> missing) throws IOException {
        try (JarFile file = new JarFile(jar.toFile())) {
            for (String member : members) {
                String[] parts = member.split(" ");
                JarEntry entry = file.getJarEntry(parts[0] + ".class");
                if (entry == null) {
                    missing.add(parts[0].replace('/', '.'));
                    continue;
                }
                ClassModel model;
                try (InputStream input = file.getInputStream(entry)) {
                    model = ClassFile.of().parse(input.readAllBytes());
                }
                boolean found = parts[2].startsWith("(")
                        ? model.methods().stream()
                                .anyMatch(method -> method.methodName().equalsString(parts[1])
                                        && method.methodType().equalsString(parts[2]))
                        : model.fields().stream()
                                .anyMatch(field -> field.fieldName().equalsString(parts[1])
                                        && field.fieldType().equalsString(parts[2]));
                if (!found) {
                    missing.add(parts[0].replace('/', '.') + "." + parts[1] + parts[2]);
                }
            }
        }
    }
}
