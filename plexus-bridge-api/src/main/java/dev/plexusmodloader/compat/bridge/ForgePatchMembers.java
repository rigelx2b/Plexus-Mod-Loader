package dev.plexusmodloader.compat.bridge;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.Opcode;
import java.lang.classfile.constantpool.ConstantDynamicEntry;
import java.lang.classfile.constantpool.DynamicConstantPoolEntry;
import java.lang.classfile.constantpool.LoadableConstantEntry;
import java.lang.classfile.constantpool.MemberRefEntry;
import java.lang.classfile.constantpool.MethodHandleEntry;
import java.lang.classfile.constantpool.PoolEntry;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.InvokeDynamicInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Forge on NeoForge (ADR-0051 decision 50): members MinecraftForge's patches add to Minecraft classes that NeoForge's
 * patches add under another name or shape, with the same effect. A Forge mod that calls one of them does not link on
 * NeoForge's game; the NeoForge host rewrites each such call in the Forge mod's classes, as they load, to a static hook
 * of the game layer ({@link #HOOKS}) that calls NeoForge's member. The game's classes are not changed.
 *
 * <p>Each entry names its evidence: the {@code javap -c} comparison of both patched games that shows the two members
 * do the same. The link check takes a call to an entry's Forge member as linking only when the game has the entry's
 * NeoForge member ({@code ModLinkVerifier.answeredByHost}) and the class uses the member only in ways the host
 * rewrites ({@link #notRewritten}): calls and method references to it in lambdas.
 *
 * <p>Thread: immutable; {@link #callSites} reads a jar on the calling thread.
 */
@ApiStability(StabilityLevel.INTERNAL)
public final class ForgePatchMembers {

    /** The game layer class, in the game layer's package, that declares every entry's hook. */
    public static final String HOOKS = "ForgePatchMemberHooks";

    /**
     * One Forge patch member: the method {@code owner.name descriptor} MinecraftForge's patches add, as a Forge mod's
     * call names it; the NeoForge member of the same class that does the same ({@code neoForgeName}{@code
     * neoForgeDescriptor}); the hook ({@code static} in {@link #HOOKS}, taking the receiver and then the Forge member's
     * parameters); and the evidence.
     */
    public record Member(
            String owner,
            String name,
            String descriptor,
            String neoForgeName,
            String neoForgeDescriptor,
            String hook,
            String evidence) {
        public Member {
            Objects.requireNonNull(owner, "owner");
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(descriptor, "descriptor");
            Objects.requireNonNull(neoForgeName, "neoForgeName");
            Objects.requireNonNull(neoForgeDescriptor, "neoForgeDescriptor");
            Objects.requireNonNull(hook, "hook");
            Objects.requireNonNull(evidence, "evidence");
        }

        /** {@code owner.name descriptor}, as the link check names a member ({@code a.b.C#name()V}). */
        public String linkName() {
            return owner.replace('/', '.') + "#" + name + descriptor;
        }
    }

    private static final String CONTAINER_SCREEN = "net/minecraft/client/gui/screens/inventory/AbstractContainerScreen";

    /** The player's inventory screens, which a mod's call can name in place of the container screen (ADR-0051 155). */
    private static final String INVENTORY_SCREEN = "net/minecraft/client/gui/screens/inventory/InventoryScreen";

    private static final String CREATIVE_SCREEN =
            "net/minecraft/client/gui/screens/inventory/CreativeModeInventoryScreen";

    /** The members, in the order they were added. */
    public static final List<Member> MEMBERS = List.of(
            new Member(
                    "net/minecraft/core/MappedRegistry",
                    "unfreeze",
                    "()V",
                    "unfreeze",
                    "(Z)V",
                    "unfreeze",
                    "javap -c on the 26.2 patched client jars (Forge 26.2-65.1.5, NeoForge 26.2.0.93, 2026-11-28): Forge's"
                            + " unfreeze() sets frozen to false and allTags to MappedRegistry$TagSet.unbound(); NeoForge's"
                            + " unfreeze(boolean) does both when its argument is true. TerraBlender calls it from"
                            + " InitializationHandler$1.create."),
            containerScreenGetter(CONTAINER_SCREEN, "getGuiLeft", "getLeftPos", "leftPos"),
            containerScreenGetter(CONTAINER_SCREEN, "getGuiTop", "getTopPos", "topPos"),
            containerScreenGetter(CONTAINER_SCREEN, "getXSize", "getImageWidth", "imageWidth"),
            containerScreenGetter(CONTAINER_SCREEN, "getYSize", "getImageHeight", "imageHeight"),
            containerScreenGetter(INVENTORY_SCREEN, "getGuiLeft", "getLeftPos", "leftPos"),
            containerScreenGetter(INVENTORY_SCREEN, "getGuiTop", "getTopPos", "topPos"),
            containerScreenGetter(INVENTORY_SCREEN, "getXSize", "getImageWidth", "imageWidth"),
            containerScreenGetter(INVENTORY_SCREEN, "getYSize", "getImageHeight", "imageHeight"),
            containerScreenGetter(CREATIVE_SCREEN, "getGuiLeft", "getLeftPos", "leftPos"),
            containerScreenGetter(CREATIVE_SCREEN, "getGuiTop", "getTopPos", "topPos"),
            containerScreenGetter(CREATIVE_SCREEN, "getXSize", "getImageWidth", "imageWidth"),
            containerScreenGetter(CREATIVE_SCREEN, "getYSize", "getImageHeight", "imageHeight"),
            new Member(
                    "net/minecraft/world/level/chunk/ChunkAccess",
                    "getWorldForge",
                    "()Lnet/minecraft/world/level/LevelAccessor;",
                    "getLevel",
                    "()Lnet/minecraft/world/level/Level;",
                    "getWorldForge",
                    "javap -c on the patched client jars (2026-12-19): Forge 26.2-65.1.9's ChunkAccess.getWorldForge()"
                            + " returns null and LevelChunk's returns getLevel(); NeoForge 26.2.0.95's"
                            + " ChunkAccess.getLevel() returns null and LevelChunk's returns its level field, which"
                            + " LevelChunk.getLevel() also returns on Forge; NeoForge 26.1.0.19-beta and 26.3.0.119 have the same"
                            + " getLevel()."
                            + " Forge's own ChunkEvent.getLevel() calls it, so JourneyMap's chunk load listener does"
                            + " (ADR-0051 138)."));

    /**
     * ADR-0051 76: a getter Forge's patch adds for a protected field of the container screen, and NeoForge's for it.
     * {@code owner} is the screen class the call names: javac names the receiver's own class, so Better Advancements
     * calls {@code InventoryScreen.getGuiLeft()} (ADR-0051 155). The hook has an overload for each owner.
     */
    private static Member containerScreenGetter(String owner, String name, String neoForgeName, String field) {
        return new Member(
                owner,
                name,
                "()I",
                neoForgeName,
                "()I",
                name,
                "javap on the patched client jars (2026-12-18): NeoForge 26.2.0.95 has both names, NeoForge 26.3.0.119"
                        + " only " + neoForgeName + "; each returns the field " + field + ", as Forge's does. Inventory"
                        + " Profiles Next calls it.");
    }

    private ForgePatchMembers() {}

    /** A method of a Forge mod's class that calls {@code member}: the class (internal name), method name and descriptor. */
    public record CallSite(String className, String methodName, String methodDescriptor, Member member) {}

    /**
     * Every method in {@code jar}'s classes that calls a member of {@link #MEMBERS} with {@code invokevirtual} naming
     * the member's owner, or names it in a virtual method handle of an {@code invokedynamic} ({@code
     * ChunkAccess::getWorldForge}, ADR-0051 141), once per method and member, in the order of the jar; nested jars are
     * not read.
     *
     * @throws IOException when the jar or one of its classes cannot be read
     */
    public static List<CallSite> callSites(Path jar) throws IOException {
        List<CallSite> sites = new ArrayList<>();
        try (JarFile file = new JarFile(jar.toFile())) {
            Enumeration<JarEntry> entries = file.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                String name = entry.getName();
                if (!name.endsWith(".class") || name.startsWith("META-INF/") || name.endsWith("module-info.class")) {
                    continue;
                }
                byte[] bytes;
                try (InputStream input = file.getInputStream(entry)) {
                    bytes = input.readAllBytes();
                }
                try {
                    sites.addAll(callSites(bytes));
                } catch (IllegalArgumentException e) {
                    throw new IOException(name + " in " + jar.getFileName() + ": " + e.getMessage(), e);
                }
            }
        }
        return List.copyOf(sites);
    }

    /** As {@link #callSites(Path)}, for one class's bytes. */
    public static List<CallSite> callSites(byte[] classBytes) {
        ClassModel model = ClassFile.of().parse(classBytes);
        String className = model.thisClass().asInternalName();
        List<CallSite> sites = new ArrayList<>();
        for (MethodModel method : model.methods()) {
            Optional<CodeModel> code = method.code();
            if (code.isEmpty()) {
                continue;
            }
            for (Member member : MEMBERS) {
                boolean uses = code.get().elementStream().anyMatch(element -> use(element, member) == Use.REWRITTEN);
                if (uses) {
                    sites.add(new CallSite(
                            className,
                            method.methodName().stringValue(),
                            method.methodType().stringValue(),
                            member));
                }
            }
        }
        return sites;
    }

    /**
     * The members of {@link #MEMBERS} that {@code model} uses in a way the host does not rewrite (ADR-0051 141): an
     * {@code invokespecial} of the member, a {@code super::} or other method handle that is not a virtual call, or a
     * handle loaded by {@code ldc}, used as a bootstrap method or passed to a dynamic constant. The link check blocks
     * such a use even when another instruction in the class can be rewritten.
     */
    public static Set<Member> notRewritten(ClassModel model) {
        Set<Member> members = new HashSet<>();
        // Each nested dynamic constant has its own pool entry. Visiting those once also covers cycles without
        // recursion.
        for (PoolEntry entry : model.constantPool()) {
            if (entry instanceof DynamicConstantPoolEntry dynamic) {
                addReferencedMember(members, dynamic.bootstrap().bootstrapMethod());
            }
            if (entry instanceof ConstantDynamicEntry constant) {
                for (LoadableConstantEntry argument : constant.bootstrap().arguments()) {
                    if (argument instanceof MethodHandleEntry handle) {
                        addReferencedMember(members, handle);
                    }
                }
            }
        }
        for (MethodModel method : model.methods()) {
            Optional<CodeModel> code = method.code();
            if (code.isEmpty()) {
                continue;
            }
            code.get().elementStream().forEach(element -> {
                for (Member member : MEMBERS) {
                    if (use(element, member) == Use.NOT_REWRITTEN) {
                        members.add(member);
                    }
                }
            });
        }
        return Set.copyOf(members);
    }

    private static void addReferencedMember(Set<Member> members, MethodHandleEntry handle) {
        for (Member member : MEMBERS) {
            if (names(handle.reference(), member)) {
                members.add(member);
            }
        }
    }

    /** How a code element uses a member. */
    private enum Use {
        NONE,
        /** An {@code invokevirtual}, or a virtual method handle among an {@code invokedynamic}'s arguments. */
        REWRITTEN,
        NOT_REWRITTEN
    }

    private static Use use(CodeElement element, Member member) {
        return switch (element) {
            case InvokeInstruction invoke
            when names(invoke.method(), member) ->
                invoke.opcode() == Opcode.INVOKEVIRTUAL ? Use.REWRITTEN : Use.NOT_REWRITTEN;
            case InvokeDynamicInstruction dynamic -> {
                Use use = Use.NONE;
                for (LoadableConstantEntry argument :
                        dynamic.invokedynamic().bootstrap().arguments()) {
                    if (argument instanceof MethodHandleEntry handle && names(handle.reference(), member)) {
                        if (handle.kind() != java.lang.invoke.MethodHandleInfo.REF_invokeVirtual) {
                            yield Use.NOT_REWRITTEN;
                        }
                        use = Use.REWRITTEN;
                    }
                }
                yield use;
            }
            case ConstantInstruction.LoadConstantInstruction load
            when load.constantEntry() instanceof MethodHandleEntry handle && names(handle.reference(), member) ->
                Use.NOT_REWRITTEN;
            default -> Use.NONE;
        };
    }

    private static boolean names(MemberRefEntry reference, Member member) {
        return reference.owner().asInternalName().equals(member.owner())
                && reference.name().equalsString(member.name())
                && reference.type().equalsString(member.descriptor());
    }
}
