package dev.plexusmodloader.compat.bridge;

import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.ClassTransform;
import java.lang.classfile.constantpool.PoolEntry;
import java.lang.classfile.constantpool.Utf8Entry;
import java.util.HashSet;
import java.util.Set;

/**
 * Forge on NeoForge (ADR-0051 decision 74): Forge classes that a Forge mod's class may name only in the types of its
 * stack map frames, where the NeoForge host widens them to {@code java/lang/Object}.
 *
 * <p>Under MinecraftForge, {@code Entity}, {@code Level} and {@code BlockEntity} extend Forge's abstract class {@code
 * CapabilityProvider}. When a compiler merges two of them at a branch, it writes {@code CapabilityProvider} as the type
 * of that stack or local slot in the frame (Inventory Profiles Next 26.2, {@code ItemTypeExtensionsKt.initGroupIndex}:
 * a {@code LocalPlayer} or a {@code Level}, popped right after). On NeoForge's game they do not extend it, so the JVM's
 * verifier would reject the method. When the class names the type nowhere but in frames, nothing uses the value as a
 * {@code CapabilityProvider}: a member, a cast, a descriptor or a constant would name it. {@code Object} is then a valid
 * frame type for the same code, under both games.
 *
 * <p>Thread: stateless.
 */
public final class ForgeFrameOnlyTypes {

    /** Forge's capability provider, the superclass Forge's patch gives some game classes. */
    public static final String CAPABILITY_PROVIDER = "net/minecraftforge/common/capabilities/CapabilityProvider";

    /** The classes that may be named in frames only (internal names). */
    public static final Set<String> CLASSES = Set.of(CAPABILITY_PROVIDER);

    /** What the frames name instead. */
    public static final String WIDENED = "java/lang/Object";

    private ForgeFrameOnlyTypes() {}

    /**
     * The classes of {@link #CLASSES} that class file {@code bytes} names only in its stack map frames: the class
     * rebuilt with a new constant pool and without its frames no longer names them.
     *
     * @throws IllegalArgumentException when {@code bytes} is not a class file
     */
    public static Set<String> frameOnly(byte[] bytes) {
        Set<String> named = named(ClassFile.of().parse(bytes));
        if (named.isEmpty()) {
            return Set.of();
        }
        byte[] withoutFrames = ClassFile.of(
                        ClassFile.StackMapsOption.DROP_STACK_MAPS, ClassFile.ConstantPoolSharingOption.NEW_POOL)
                .transformClass(ClassFile.of().parse(bytes), ClassTransform.ACCEPT_ALL);
        named.removeAll(named(ClassFile.of().parse(withoutFrames)));
        return Set.copyOf(named);
    }

    private static Set<String> named(ClassModel model) {
        Set<String> named = new HashSet<>();
        for (PoolEntry entry : model.constantPool()) {
            if (entry instanceof Utf8Entry utf8 && CLASSES.contains(utf8.stringValue())) {
                named.add(utf8.stringValue());
            }
        }
        return named;
    }
}
