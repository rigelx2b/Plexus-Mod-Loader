package dev.plexusmodloader.compat.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/** ADR-0051 78: the key mapping renames and the block model calls with Forge's model data. */
final class ForgeClassRenamesTest {

    private static final String MODEL = "net/minecraft/client/renderer/block/dispatch/BlockStateModel";
    private static final String DATA = "Lnet/minecraftforge/client/model/data/ModelData;";
    private static final String NEOFORGE_DATA = "Lnet/neoforged/neoforge/model/data/ModelData;";

    /**
     * ADR-0051 111: the model data classes are NeoForge's; a lookup of one block's data goes to the adapter, which finds
     * none (ADR-0051 89), and the level's manager is NeoForge's own.
     */
    @Test
    void forgesModelDataIsNeoForgesAndItsLookupsFindNone() {
        String forgeManager = "net/minecraftforge/client/model/data/ModelDataManager";
        String manager = "net/neoforged/neoforge/model/data/ModelDataManager";
        assertEquals(
                List.of("dev/plexusmodloader/compat/forge/adapter/ModelDataManagerAdapter.getAtOrEmpty(L" + manager
                        + ";Lnet/minecraft/core/BlockPos;)" + NEOFORGE_DATA),
                instructions(ForgeFluidRenames.apply(caller(
                        Opcodes.INVOKEVIRTUAL,
                        forgeManager,
                        "getAtOrEmpty",
                        "(Lnet/minecraft/core/BlockPos;)" + DATA))));
        assertEquals(
                List.of("net/minecraft/client/multiplayer/ClientLevel.getModelDataManager()L" + manager + ";"),
                instructions(ForgeFluidRenames.apply(caller(
                        Opcodes.INVOKEVIRTUAL,
                        "net/minecraft/client/multiplayer/ClientLevel",
                        "getModelDataManager",
                        "()L" + forgeManager + ";"))));
        assertEquals(
                List.of("net/neoforged/neoforge/model/data/ModelData$Builder.with"
                        + "(Lnet/neoforged/neoforge/model/data/ModelProperty;Ljava/lang/Object;)"
                        + "Lnet/neoforged/neoforge/model/data/ModelData$Builder;"),
                instructions(ForgeFluidRenames.apply(caller(
                        Opcodes.INVOKEVIRTUAL,
                        "net/minecraftforge/client/model/data/ModelData$Builder",
                        "with",
                        "(Lnet/minecraftforge/client/model/data/ModelProperty;Ljava/lang/Object;)"
                                + "Lnet/minecraftforge/client/model/data/ModelData$Builder;"))));
    }

    @Test
    void aKeyModifierCallNamesNeoForgesClass() {
        assertEquals(
                List.of("net/minecraft/client/KeyMapping.getKeyModifier"
                        + "()Lnet/neoforged/neoforge/client/settings/KeyModifier;"),
                instructions(ForgeFluidRenames.apply(caller(
                        Opcodes.INVOKEVIRTUAL,
                        "net/minecraft/client/KeyMapping",
                        "getKeyModifier",
                        "()Lnet/minecraftforge/client/settings/KeyModifier;"))));
    }

    /** ADR-0051 112: a Forge model method called through {@code BlockStateModel} is answered by the adapter. */
    @Test
    void aModelCallWithForgesModelDataGoesToTheAdapter() {
        assertEquals(
                List.of("dev/plexusmodloader/compat/forge/adapter/BlockModelsAdapter.collectParts(L" + MODEL
                        + ";Lnet/minecraft/util/RandomSource;Ljava/util/List;" + NEOFORGE_DATA + ")V"),
                instructions(ForgeFluidRenames.apply(caller(
                        Opcodes.INVOKEINTERFACE,
                        MODEL,
                        "collectParts",
                        "(Lnet/minecraft/util/RandomSource;Ljava/util/List;" + DATA + ")V"))));
    }

    /**
     * ADR-0051 135: {@code BlockStateModel.super} with Forge's model data calls the default of the adapter's model
     * interface, which the class implements in place of {@code BlockStateModel}, not the adapter's static answer, which
     * would call the class's own override again.
     */
    @Test
    void aSuperCallWithForgesModelDataRunsTheAdaptersDefault() {
        byte[] patched = ForgeFluidRenames.apply(caller(
                Opcodes.INVOKESPECIAL,
                MODEL,
                "collectParts",
                "(Lnet/minecraft/util/RandomSource;Ljava/util/List;" + DATA + ")V"));
        List<String> calls = new ArrayList<>();
        new ClassReader(patched)
                .accept(
                        new ClassVisitor(Opcodes.ASM9) {
                            @Override
                            public MethodVisitor visitMethod(
                                    int access, String name, String descriptor, String signature, String[] thrown) {
                                return new MethodVisitor(Opcodes.ASM9) {
                                    @Override
                                    public void visitMethodInsn(
                                            int opcode, String owner, String member, String type, boolean isInterface) {
                                        calls.add(opcode + " " + owner + "." + member + type + " " + isInterface);
                                    }
                                };
                            }
                        },
                        0);
        assertEquals(
                List.of(Opcodes.INVOKESPECIAL + " dev/plexusmodloader/compat/forge/adapter/ForgeBlockStateModel"
                        + ".collectParts(Lnet/minecraft/util/RandomSource;Ljava/util/List;" + NEOFORGE_DATA
                        + ")V true"),
                calls);
    }

    /**
     * ADR-0051 135: a model class that implements {@code BlockStateModel} and names nothing of Forge's still implements
     * the adapter's model interface in its place, so a Forge override in a subclass is called.
     */
    @Test
    void aModelThatNamesNothingOfForgesImplementsTheAdaptersInterface() {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, "example/Model", null, "java/lang/Object", new String[] {MODEL});
        writer.visitEnd();
        byte[] model = writer.toByteArray();
        assertTrue(ForgeFluidRenames.names(model));
        String[] interfaces = new ClassReader(ForgeFluidRenames.apply(model)).getInterfaces();
        assertEquals(List.of("dev/plexusmodloader/compat/forge/adapter/ForgeBlockStateModel"), List.of(interfaces));
    }

    /** ADR-0051 113: Forge's block appearance with a {@code BlockAndTintGetter} is answered by the adapter. */
    @Test
    void aBlockAppearanceCallGoesToTheAdapter() {
        String state = "Lnet/minecraft/world/level/block/state/BlockState;";
        String arguments = "Lnet/minecraft/client/renderer/block/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;"
                + "Lnet/minecraft/core/Direction;" + state + "Lnet/minecraft/core/BlockPos;)" + state;
        assertEquals(
                List.of("dev/plexusmodloader/compat/forge/adapter/BlockAppearanceAdapter.getAppearance(" + state
                        + arguments),
                instructions(ForgeFluidRenames.apply(caller(
                        Opcodes.INVOKEVIRTUAL,
                        "net/minecraft/world/level/block/state/BlockState",
                        "getAppearance",
                        "(" + arguments))));
    }

    /**
     * ADR-0051 112: a mod's model implements the adapter's model interface in place of {@code BlockStateModel} and of
     * Forge's extension, once when it named both.
     */
    @Test
    void aModModelImplementsTheAdaptersModelInterfaceOnce() {
        String extension = "net/minecraftforge/client/extensions/IForgeBlockStateModel";
        String adapter = "dev/plexusmodloader/compat/forge/adapter/ForgeBlockStateModel";
        assertEquals(
                List.of(adapter, "java/lang/Runnable"),
                List.of(dev.plexusmodloader.compat.bridge.ForgeClassRenames.implemented(
                        new String[] {MODEL, extension, "java/lang/Runnable"})));
        assertEquals(adapter, dev.plexusmodloader.compat.bridge.ForgeClassRenames.CLASSES.get(extension));
    }

    /** ADR-0051 111: Forge's model data is NeoForge's in another method's descriptor too. */
    @Test
    void anotherMethodWithModelDataAndAnUnrelatedClassStay() {
        assertEquals(
                List.of("example/Model.collectParts(" + NEOFORGE_DATA + ")V"),
                instructions(ForgeFluidRenames.apply(
                        caller(Opcodes.INVOKEVIRTUAL, "example/Model", "collectParts", "(" + DATA + ")V"))));
        byte[] unrelated = caller(Opcodes.INVOKEVIRTUAL, "example/Model", "collectParts", "()V");
        assertSame(unrelated, ForgeFluidRenames.apply(unrelated));
    }

    /** A class whose one method calls {@code owner.name descriptor}; its stack is not valid and it is never loaded. */
    private static byte[] caller(int opcode, String owner, String name, String descriptor) {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, "example/Caller", null, "java/lang/Object", null);
        MethodVisitor method = writer.visitMethod(Opcodes.ACC_STATIC, "call", "()V", null, null);
        method.visitCode();
        method.visitMethodInsn(opcode, owner, name, descriptor, opcode == Opcodes.INVOKEINTERFACE);
        method.visitInsn(Opcodes.RETURN);
        method.visitMaxs(4, 0);
        method.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }

    private static List<String> instructions(byte[] bytes) {
        List<String> found = new ArrayList<>();
        new ClassReader(bytes)
                .accept(
                        new ClassVisitor(Opcodes.ASM9) {
                            @Override
                            public MethodVisitor visitMethod(
                                    int access, String name, String descriptor, String signature, String[] thrown) {
                                return new MethodVisitor(Opcodes.ASM9) {
                                    @Override
                                    public void visitInsn(int opcode) {
                                        if (opcode == Opcodes.POP) {
                                            found.add("pop");
                                        }
                                    }

                                    @Override
                                    public void visitMethodInsn(
                                            int opcode, String owner, String member, String type, boolean isInterface) {
                                        found.add(owner + "." + member + type);
                                    }
                                };
                            }
                        },
                        0);
        return found;
    }

    /** ADR-0051 105: only a lambda returning an interface of {@code INTERFACES} implements the adapter's in its place. */
    @Test
    void aLambdaOfForgesMenuFactoryImplementsTheAdaptersInterface() {
        assertEquals(
                "(Ljava/util/function/BiFunction;)Ldev/plexusmodloader/compat/forge/adapter/ForgeContainerFactory;",
                dev.plexusmodloader.compat.bridge.ForgeClassRenames.lambdaDescriptor(
                        "(Ljava/util/function/BiFunction;)Lnet/minecraftforge/network/IContainerFactory;"));
        assertEquals(
                "()Ljava/lang/Runnable;",
                dev.plexusmodloader.compat.bridge.ForgeClassRenames.lambdaDescriptor("()Ljava/lang/Runnable;"));
        assertEquals("()[I", dev.plexusmodloader.compat.bridge.ForgeClassRenames.lambdaDescriptor("()[I"));
    }
}
