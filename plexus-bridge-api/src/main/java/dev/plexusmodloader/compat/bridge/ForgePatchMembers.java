package dev.plexusmodloader.compat.bridge;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.Opcode;
import java.lang.classfile.instruction.InvokeInstruction;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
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
 * NeoForge member ({@code ModLinkVerifier.answeredByHost}).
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
            containerScreenGetter("getGuiLeft", "getLeftPos", "leftPos"),
            containerScreenGetter("getGuiTop", "getTopPos", "topPos"),
            containerScreenGetter("getXSize", "getImageWidth", "imageWidth"),
            containerScreenGetter("getYSize", "getImageHeight", "imageHeight"),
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

    /** ADR-0051 76: a getter Forge's patch adds for a protected field of the container screen, and NeoForge's for it. */
    private static Member containerScreenGetter(String name, String neoForgeName, String field) {
        return new Member(
                "net/minecraft/client/gui/screens/inventory/AbstractContainerScreen",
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
     * the member's owner, once per method and member, in the order of the jar; nested jars are not read.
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
                boolean calls = code.get()
                        .elementStream()
                        .anyMatch(element -> element instanceof InvokeInstruction invoke
                                && invoke.opcode() == Opcode.INVOKEVIRTUAL
                                && invoke.owner().asInternalName().equals(member.owner())
                                && invoke.name().equalsString(member.name())
                                && invoke.type().equalsString(member.descriptor()));
                if (calls) {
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
}
