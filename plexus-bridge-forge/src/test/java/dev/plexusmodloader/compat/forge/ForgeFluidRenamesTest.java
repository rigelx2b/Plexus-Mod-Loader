package dev.plexusmodloader.compat.forge;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeDynamicInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.TypeCheckInstruction;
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

    private static final String SERVER_PLAYER_EXTENSION = "net/minecraftforge/common/extensions/IForgeServerPlayer";

    /**
     * As supermartijn642corelib's {@code CommonUtils.openContainer}: a player tested and cast to Forge's server player
     * extension, then its {@code openMenu(MenuProvider, Consumer)}; and the {@code BlockPos} form.
     */
    private static byte[] menuOpeningClass() {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, "example/Menus", null, "java/lang/Object", null);
        MethodVisitor open = writer.visitMethod(
                Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                "open",
                "(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/MenuProvider;)V",
                null,
                null);
        open.visitCode();
        open.visitVarInsn(Opcodes.ALOAD, 0);
        open.visitTypeInsn(Opcodes.INSTANCEOF, SERVER_PLAYER_EXTENSION);
        open.visitInsn(Opcodes.POP);
        open.visitVarInsn(Opcodes.ALOAD, 0);
        open.visitTypeInsn(Opcodes.CHECKCAST, SERVER_PLAYER_EXTENSION);
        open.visitVarInsn(Opcodes.ALOAD, 1);
        open.visitInsn(Opcodes.ACONST_NULL);
        open.visitMethodInsn(
                Opcodes.INVOKEINTERFACE,
                SERVER_PLAYER_EXTENSION,
                "openMenu",
                "(Lnet/minecraft/world/MenuProvider;Ljava/util/function/Consumer;)V",
                true);
        open.visitVarInsn(Opcodes.ALOAD, 0);
        open.visitTypeInsn(Opcodes.CHECKCAST, SERVER_PLAYER_EXTENSION);
        open.visitVarInsn(Opcodes.ALOAD, 1);
        open.visitInsn(Opcodes.ACONST_NULL);
        open.visitMethodInsn(
                Opcodes.INVOKEINTERFACE,
                SERVER_PLAYER_EXTENSION,
                "openMenu",
                "(Lnet/minecraft/world/MenuProvider;Lnet/minecraft/core/BlockPos;)V",
                true);
        open.visitInsn(Opcodes.RETURN);
        open.visitMaxs(0, 0);
        open.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }

    /** ADR-0051 101: NeoForge's server player is the extension's receiver, and its menu calls go to the adapter. */
    @Test
    void opensForgeMenusThroughNeoForgesServerPlayer() {
        ClassModel model = ClassFile.of().parse(ForgeFluidRenames.apply(menuOpeningClass()));

        List<String> types = model.methods().stream()
                .flatMap(method -> method.code().orElseThrow().elementStream())
                .filter(TypeCheckInstruction.class::isInstance)
                .map(TypeCheckInstruction.class::cast)
                .map(check -> check.type().asInternalName())
                .distinct()
                .toList();
        assertEquals(List.of("net/minecraft/server/level/ServerPlayer"), types);
        List<InvokeInstruction> calls = model.methods().stream()
                .flatMap(method -> method.code().orElseThrow().elementStream())
                .filter(InvokeInstruction.class::isInstance)
                .map(InvokeInstruction.class::cast)
                .toList();
        String adapter = "dev/plexusmodloader/compat/forge/adapter/ServerPlayerMenusAdapter.openMenu"
                + "(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/MenuProvider;";
        assertEquals(
                List.of(adapter + "Ljava/util/function/Consumer;)V", adapter + "Lnet/minecraft/core/BlockPos;)V"),
                calls.stream()
                        .map(call -> call.owner().asInternalName() + "."
                                + call.name().stringValue() + call.type().stringValue())
                        .toList());
        assertTrue(calls.stream()
                .allMatch(call -> call.opcode() == java.lang.classfile.Opcode.INVOKESTATIC && !call.isInterface()));
    }

    /** ADR-0051 101: Forge's {@code FluidStack.getDisplayName()} is called as NeoForge's {@code getHoverName()}. */
    @Test
    void callsAFluidStacksDisplayNameAsNeoForgesHoverName() {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, "example/FluidText", null, "java/lang/Object", null);
        MethodVisitor name = writer.visitMethod(
                Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                "name",
                "(Lnet/minecraftforge/fluids/FluidStack;)Lnet/minecraft/network/chat/Component;",
                null,
                null);
        name.visitCode();
        name.visitVarInsn(Opcodes.ALOAD, 0);
        name.visitMethodInsn(
                Opcodes.INVOKEVIRTUAL,
                "net/minecraftforge/fluids/FluidStack",
                "getDisplayName",
                "()Lnet/minecraft/network/chat/Component;",
                false);
        name.visitInsn(Opcodes.ARETURN);
        name.visitMaxs(0, 0);
        name.visitEnd();
        writer.visitEnd();

        InvokeInstruction call = ClassFile.of().parse(ForgeFluidRenames.apply(writer.toByteArray())).methods().stream()
                .flatMap(method -> method.code().orElseThrow().elementStream())
                .filter(InvokeInstruction.class::isInstance)
                .map(InvokeInstruction.class::cast)
                .findFirst()
                .orElseThrow();
        assertEquals(
                "net/neoforged/neoforge/fluids/FluidStack.getHoverName()Lnet/minecraft/network/chat/Component;",
                call.owner().asInternalName() + "." + call.name().stringValue()
                        + call.type().stringValue());
    }

    /**
     * ADR-0051 105: a lambda of Forge's menu factory (corelib's {@code BaseContainerType}) implements the adapter's
     * interface, with its own method types Forge's, and a field of Forge's factory is NeoForge's.
     */
    @Test
    void makesAForgeMenuFactoryLambdaTheAdaptersInterface() {
        String forgeFactory = "Lnet/minecraftforge/network/IContainerFactory;";
        String create = "(ILnet/minecraft/world/entity/player/Inventory;Lnet/minecraft/network/FriendlyByteBuf;)";
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, "example/MenuTypes", null, "java/lang/Object", null);
        writer.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "factory", forgeFactory, null, null)
                .visitEnd();
        MethodVisitor make = writer.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "make", "()V", null, null);
        make.visitCode();
        make.visitInvokeDynamicInsn(
                "create",
                "()" + forgeFactory,
                new org.objectweb.asm.Handle(
                        Opcodes.H_INVOKESTATIC,
                        "java/lang/invoke/LambdaMetafactory",
                        "metafactory",
                        "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;"
                                + "Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodHandle;"
                                + "Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/CallSite;",
                        false),
                org.objectweb.asm.Type.getMethodType(create + "Lnet/minecraft/world/inventory/AbstractContainerMenu;"),
                new org.objectweb.asm.Handle(
                        Opcodes.H_INVOKESTATIC,
                        "example/MenuTypes",
                        "menu",
                        create + "Lnet/minecraft/world/inventory/AbstractContainerMenu;",
                        false),
                org.objectweb.asm.Type.getMethodType(create + "Lnet/minecraft/world/inventory/AbstractContainerMenu;"));
        make.visitFieldInsn(Opcodes.PUTSTATIC, "example/MenuTypes", "factory", forgeFactory);
        make.visitInsn(Opcodes.RETURN);
        make.visitMaxs(0, 0);
        make.visitEnd();
        writer.visitEnd();

        ClassModel model = ClassFile.of().parse(ForgeFluidRenames.apply(writer.toByteArray()));

        InvokeDynamicInstruction lambda = model.methods().stream()
                .flatMap(method -> method.code().orElseThrow().elementStream())
                .filter(InvokeDynamicInstruction.class::isInstance)
                .map(InvokeDynamicInstruction.class::cast)
                .findFirst()
                .orElseThrow();
        assertEquals(
                "()Ldev/plexusmodloader/compat/forge/adapter/ForgeContainerFactory;",
                lambda.typeSymbol().descriptorString());
        assertEquals(
                create + "Lnet/minecraft/world/inventory/AbstractContainerMenu;",
                ((java.lang.constant.MethodTypeDesc) lambda.bootstrapArgs().getFirst()).descriptorString());
        assertEquals(
                "Lnet/neoforged/neoforge/network/IContainerFactory;",
                model.fields().getFirst().fieldType().stringValue());
    }
}
