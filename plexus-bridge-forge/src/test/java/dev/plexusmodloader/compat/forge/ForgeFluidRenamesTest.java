package dev.plexusmodloader.compat.forge;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

class ForgeFluidRenamesTest {

    private static final String FORGE_TYPE = "net/minecraftforge/fluids/FluidType";
    private static final String NEOFORGE_TYPE = "net/neoforged/neoforge/fluids/FluidType";

    /** A mod's fluid type: extends Forge's, reads Forge's key, overrides getFluidType with Forge's return type. */
    private static byte[] modClass() {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, "example/BloodType", null, FORGE_TYPE, null);
        MethodVisitor key = writer.visitMethod(
                Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "key", "()Lnet/minecraft/resources/ResourceKey;", null, null);
        key.visitCode();
        key.visitFieldInsn(
                Opcodes.GETSTATIC,
                "net/minecraftforge/registries/ForgeRegistries$Keys",
                "FLUID_TYPES",
                "Lnet/minecraft/resources/ResourceKey;");
        key.visitInsn(Opcodes.ARETURN);
        key.visitMaxs(0, 0);
        key.visitEnd();
        MethodVisitor type =
                writer.visitMethod(Opcodes.ACC_PUBLIC, "getFluidType", "()L" + FORGE_TYPE + ";", null, null);
        type.visitCode();
        type.visitVarInsn(Opcodes.ALOAD, 0);
        type.visitInsn(Opcodes.ARETURN);
        type.visitMaxs(0, 0);
        type.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }

    @Test
    void renamesForgeFluidTypeAndKey() {
        ClassModel model = ClassFile.of().parse(ForgeFluidRenames.apply(modClass()));

        assertEquals(NEOFORGE_TYPE, model.superclass().orElseThrow().asInternalName());
        assertTrue(model.methods().stream()
                .anyMatch(method -> method.methodName().equalsString("getFluidType")
                        && method.methodType().equalsString("()L" + NEOFORGE_TYPE + ";")));
        FieldInstruction read = model.methods().stream()
                .filter(method -> method.methodName().equalsString("key"))
                .flatMap(method -> method.code().orElseThrow().elementStream())
                .filter(FieldInstruction.class::isInstance)
                .map(FieldInstruction.class::cast)
                .findFirst()
                .orElseThrow();
        assertEquals(
                "net/neoforged/neoforge/registries/NeoForgeRegistries$Keys",
                read.owner().asInternalName());
        assertFalse(new String(ForgeFluidRenames.apply(modClass()), StandardCharsets.ISO_8859_1)
                .contains("net/minecraftforge/fluids/"));
    }

    @Test
    void leavesOtherClassesAsTheyAre() {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, "example/Plain", null, "java/lang/Object", null);
        writer.visitEnd();
        byte[] plain = writer.toByteArray();

        assertFalse(ForgeFluidRenames.names(plain));
        assertArrayEquals(plain, ForgeFluidRenames.apply(plain));
    }

    /** A mod class whose method {@code read} reads Forge's empty fluid type and fluid type registry and asks for water's client extensions. */
    private static byte[] readingClass() {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, "example/Reader", null, "java/lang/Object", null);
        MethodVisitor read = writer.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "read", "()V", null, null);
        read.visitCode();
        read.visitFieldInsn(
                Opcodes.GETSTATIC,
                "net/minecraftforge/common/ForgeMod",
                "EMPTY_TYPE",
                "Lnet/minecraftforge/registries/RegistryObject;");
        read.visitInsn(Opcodes.POP);
        read.visitFieldInsn(
                Opcodes.GETSTATIC,
                "net/minecraftforge/registries/ForgeRegistries",
                "FLUID_TYPES",
                "Lnet/minecraftforge/registries/DeferredRegister$RegistryHolder;");
        read.visitInsn(Opcodes.POP);
        read.visitInsn(Opcodes.ACONST_NULL);
        read.visitMethodInsn(
                Opcodes.INVOKESTATIC,
                "net/minecraftforge/client/extensions/common/IClientFluidTypeExtensions",
                "of",
                "(L" + FORGE_TYPE + ";)Lnet/minecraftforge/client/extensions/common/IClientFluidTypeExtensions;",
                true);
        read.visitInsn(Opcodes.POP);
        read.visitInsn(Opcodes.RETURN);
        read.visitMaxs(0, 0);
        read.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }

    @Test
    void readsForgeFluidMembersThroughTheAdapters() {
        ClassModel model = ClassFile.of().parse(ForgeFluidRenames.apply(readingClass()));

        List<InvokeInstruction> calls = model.methods().stream()
                .flatMap(method -> method.code().orElseThrow().elementStream())
                .filter(InvokeInstruction.class::isInstance)
                .map(InvokeInstruction.class::cast)
                .toList();
        String adapters = "dev/plexusmodloader/compat/forge/adapter/";
        assertEquals(
                List.of(
                        adapters + "FluidTypesAdapter.emptyType()Lnet/minecraftforge/registries/RegistryObject;",
                        adapters + "FluidTypesAdapter.fluidTypes()"
                                + "Lnet/minecraftforge/registries/DeferredRegister$RegistryHolder;",
                        adapters + "FluidExtensionsAdapter.of(L" + NEOFORGE_TYPE
                                + ";)Lnet/minecraftforge/client/extensions/common/IClientFluidTypeExtensions;"),
                calls.stream()
                        .map(call -> call.owner().asInternalName() + "."
                                + call.name().stringValue() + call.type().stringValue())
                        .toList());
        assertTrue(calls.stream()
                .allMatch(call -> call.opcode() == java.lang.classfile.Opcode.INVOKESTATIC && !call.isInterface()));
        assertTrue(model.methods().stream()
                .flatMap(method -> method.code().orElseThrow().elementStream())
                .noneMatch(FieldInstruction.class::isInstance));
    }
}
