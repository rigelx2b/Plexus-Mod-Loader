package dev.plexusmodloader.compat.forge.fml;

import dev.plexusmodloader.compat.bridge.ForgeClassRenames;
import dev.plexusmodloader.compat.bridge.ForgeFluidTypes;
import dev.plexusmodloader.compat.bridge.ForgeMemberCalls;
import dev.plexusmodloader.compat.forge.ForgeFluidRenames;
import java.util.Set;
import net.neoforged.neoforgespi.transformation.ClassProcessor;
import net.neoforged.neoforgespi.transformation.ClassProcessorIds;
import net.neoforged.neoforgespi.transformation.ClassProcessorProvider;
import net.neoforged.neoforgespi.transformation.ProcessorName;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.SimpleRemapper;
import org.objectweb.asm.tree.ClassNode;

/**
 * Forge on NeoForge (ADR-0051 decision 72): renames Forge's fluid classes to NeoForge's in the Forge mods' classes
 * that name them ({@code ForgeFluidRenames} in the Forge bridge), before NeoForge's Mixin, so that a Forge mod's fluid
 * type is one of NeoForge's and its fluids' {@code getFluidType()} overrides NeoForge's. Mixin reads the mixin classes
 * of the mods through the processors that run before it, so a mixin's added members are renamed too (to be confirmed
 * by a client run, as for ADR-0051 67).
 *
 * <p>The node FML gives is of FML's ASM, so the renaming runs on that ASM here, with the bridge's map ({@link
 * ForgeFluidTypes}); the bridge's copy reads the same bytes for the link check before launch.
 *
 * <p>FML loads it as a service of the host jar; without Forge mods, or when no Forge mod names a renamed class, it adds
 * nothing.
 *
 * <p>Thread: FML creates the processors once; the processor runs on the threads that load classes.
 */
public final class ForgeFluidTypeNames implements ClassProcessorProvider {

    static final ProcessorName NAME = new ProcessorName("plexusmodloader", "forge_fluid_type_names");

    @Override
    public void createProcessors(Context context, Collector collector) {
        Set<String> classes = ForgeFluidRenames.classesNaming(PlexusFml.forgeModJars());
        if (classes.isEmpty()) {
            return;
        }
        collector.add(new Processor(classes));
        PlexusFml.log("Forge on NeoForge: Forge's fluid classes are renamed to NeoForge's in " + classes.size()
                + " class(es) of the Forge mods (experimental, ADR-0051 72)");
    }

    /** The renaming, for the classes named in {@code classes} (internal names). */
    private record Processor(Set<String> classes) implements ClassProcessor {

        @Override
        public ProcessorName name() {
            return NAME;
        }

        @Override
        public Set<ProcessorName> runsBefore() {
            return Set.of(ClassProcessorIds.MIXIN);
        }

        @Override
        public boolean handlesClass(SelectionContext context) {
            return !context.empty() && classes.contains(context.type().getInternalName());
        }

        @Override
        public ComputeFlags processClass(TransformationContext context) {
            rename(context.node());
            return ComputeFlags.SIMPLE_REWRITE;
        }
    }

    /** Renames the names in {@code node} in place. */
    static void rename(ClassNode node) {
        ClassNode renamed = new ClassNode();
        node.accept(
                keyReading(new ClassRemapper(renamed, new SimpleRemapper(Opcodes.ASM9, ForgeClassRenames.CLASSES))));
        node.version = renamed.version;
        node.access = renamed.access;
        node.name = renamed.name;
        node.signature = renamed.signature;
        node.superName = renamed.superName;
        node.interfaces = renamed.interfaces;
        node.sourceFile = renamed.sourceFile;
        node.sourceDebug = renamed.sourceDebug;
        node.module = renamed.module;
        node.outerClass = renamed.outerClass;
        node.outerMethod = renamed.outerMethod;
        node.outerMethodDesc = renamed.outerMethodDesc;
        node.visibleAnnotations = renamed.visibleAnnotations;
        node.invisibleAnnotations = renamed.invisibleAnnotations;
        node.visibleTypeAnnotations = renamed.visibleTypeAnnotations;
        node.invisibleTypeAnnotations = renamed.invisibleTypeAnnotations;
        node.attrs = renamed.attrs;
        node.innerClasses = renamed.innerClasses;
        node.nestHostClass = renamed.nestHostClass;
        node.nestMembers = renamed.nestMembers;
        node.permittedSubclasses = renamed.permittedSubclasses;
        node.recordComponents = renamed.recordComponents;
        node.fields = renamed.fields;
        node.methods = renamed.methods;
    }

    /** {@code next}, with a read of Forge's fluid type registry key turned into a read of NeoForge's. */
    private static ClassVisitor keyReading(ClassVisitor next) {
        return new ClassVisitor(Opcodes.ASM9, next) {
            // ADR-0051 103: a Forge interface implemented through an adapter's interface, which extends NeoForge's.
            @Override
            public void visit(
                    int version, int access, String name, String signature, String superName, String[] interfaces) {
                super.visit(version, access, name, signature, superName, ForgeClassRenames.implemented(interfaces));
            }

            @Override
            public MethodVisitor visitMethod(
                    int access, String name, String descriptor, String signature, String[] exceptions) {
                return new MethodVisitor(
                        Opcodes.ASM9, super.visitMethod(access, name, descriptor, signature, exceptions)) {
                    @Override
                    public void visitFieldInsn(int opcode, String owner, String field, String type) {
                        // ADR-0051 88: a Forge field the NeoForge game has nothing like, read through an adapter.
                        java.util.Optional<ForgeMemberCalls.Answer> answer = opcode == Opcodes.GETSTATIC
                                ? ForgeMemberCalls.field(owner, field, type)
                                : java.util.Optional.empty();
                        if (answer.isPresent()) {
                            super.visitMethodInsn(
                                    Opcodes.INVOKESTATIC,
                                    answer.get().owner(),
                                    answer.get().name(),
                                    answer.get().descriptor(),
                                    false);
                            return;
                        }
                        boolean key = opcode == Opcodes.GETSTATIC
                                && owner.equals(ForgeFluidTypes.KEYS_OWNER)
                                && field.equals(ForgeFluidTypes.KEY_FIELD);
                        super.visitFieldInsn(opcode, key ? ForgeFluidTypes.NEOFORGE_KEYS_OWNER : owner, field, type);
                    }

                    // ADR-0051 105: a lambda of a Forge interface implemented through an adapter's interface.
                    @Override
                    public void visitInvokeDynamicInsn(
                            String member, String type, org.objectweb.asm.Handle bootstrap, Object... arguments) {
                        boolean lambda = bootstrap.getOwner().equals("java/lang/invoke/LambdaMetafactory");
                        super.visitInvokeDynamicInsn(
                                member, lambda ? ForgeClassRenames.lambdaDescriptor(type) : type, bootstrap, arguments);
                    }

                    // ADR-0051 78: a block model method with Forge's model data, which its own body drops.
                    @Override
                    public void visitMethodInsn(
                            int opcode, String owner, String member, String type, boolean isInterface) {
                        // ADR-0051 84: a method only Forge's patch adds, answered by an adapter.
                        // ADR-0051 88: a static Forge method whose body does not link next to NeoForge.
                        java.util.Optional<ForgeMemberCalls.Answer> answer = opcode == Opcodes.INVOKESTATIC
                                ? ForgeMemberCalls.staticCall(owner, member, type)
                                : ForgeMemberCalls.answer(owner, member, type);
                        if (answer.isPresent()) {
                            super.visitMethodInsn(
                                    Opcodes.INVOKESTATIC,
                                    answer.get().owner(),
                                    answer.get().name(),
                                    answer.get().descriptor(),
                                    false);
                            return;
                        }
                        java.util.Optional<String> vanilla = ForgeClassRenames.withoutLastArgument(owner, member, type);
                        if (vanilla.isPresent()) {
                            super.visitInsn(Opcodes.POP);
                        }
                        // ADR-0051 101: a method of a renamed class that NeoForge's names otherwise.
                        String name = ForgeFluidTypes.METHODS.getOrDefault(owner + "." + member + type, member);
                        super.visitMethodInsn(opcode, owner, name, vanilla.orElse(type), isInterface);
                    }
                };
            }
        };
    }
}
