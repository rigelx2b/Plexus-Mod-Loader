package dev.plexusmodloader.compat.fabric.mixin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.plexusmodloader.compat.bridge.GameClassBytes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.instruction.InvokeDynamicInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.DirectMethodHandleDesc;
import java.lang.constant.DynamicCallSiteDesc;
import java.lang.constant.MethodHandleDesc;
import java.lang.constant.MethodTypeDesc;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** ADR-0051 73: NeoForge 26.3.0.119's {@code item::useOn} in {@code ItemStack.useOn} becomes 26.3.0.98's lambda again. */
class HostMethodReferenceLambdasTest {

    private static final String STACK = "net/minecraft/world/item/ItemStack";
    private static final ClassDesc STACK_DESC = ClassDesc.ofInternalName(STACK);
    private static final ClassDesc ITEM = ClassDesc.ofInternalName("net/minecraft/world/item/Item");
    private static final ClassDesc CONTEXT = ClassDesc.ofInternalName("net/minecraft/world/item/context/UseOnContext");
    private static final ClassDesc RESULT = ClassDesc.ofInternalName("net/minecraft/world/InteractionResult");
    private static final ClassDesc FUNCTION = ClassDesc.of("java.util.function.Function");
    private static final MethodTypeDesc USE_ON = MethodTypeDesc.of(RESULT, CONTEXT);
    private static final GameClassBytes NO_CLASSES = new GameClassBytes() {
        @Override
        public Optional<byte[]> classBytes(String className) {
            return Optional.empty();
        }

        @Override
        public boolean isDefined(String className) {
            return false;
        }
    };

    @Test
    void boundReferenceBecomesTheLambda() {
        byte[] patched = itemStack(true);
        byte[] adapted = HostMethodReferenceLambdas.apply(NO_CLASSES, "net.minecraft.world.item.ItemStack", patched);
        ClassModel model = ClassFile.of().parse(adapted);
        MethodModel lambda = model.methods().stream()
                .filter(method -> method.methodName().equalsString("lambda$useOn$0"))
                .findFirst()
                .orElseThrow();
        assertEquals(
                "(" + CONTEXT.descriptorString() + CONTEXT.descriptorString() + ")" + RESULT.descriptorString(),
                lambda.methodType().stringValue());
        assertTrue(calls(lambda).contains("net/minecraft/world/item/Item.useOn"));
        MethodModel useOn = model.methods().stream()
                .filter(method -> method.methodName().equalsString("useOn"))
                .findFirst()
                .orElseThrow();
        assertFalse(calls(useOn).contains("java/util/Objects.requireNonNull"));
        InvokeDynamicInstruction indy = useOn.code().orElseThrow().elementList().stream()
                .filter(InvokeDynamicInstruction.class::isInstance)
                .map(InvokeDynamicInstruction.class::cast)
                .findFirst()
                .orElseThrow();
        assertEquals(MethodTypeDesc.of(FUNCTION, STACK_DESC, CONTEXT), indy.typeSymbol());
        assertEquals(
                "lambda$useOn$0", ((DirectMethodHandleDesc) indy.bootstrapArgs().get(1)).methodName());
    }

    /** NeoForge 26.3.0.98, 26.2 and vanilla: the class is left as it is. */
    @Test
    void otherShapesAndClassesAreLeftAsTheyAre() {
        byte[] lambda = itemStack(false);
        assertSame(lambda, HostMethodReferenceLambdas.apply(NO_CLASSES, STACK, lambda));
        byte[] patched = itemStack(true);
        assertSame(patched, HostMethodReferenceLambdas.apply(NO_CLASSES, "net/minecraft/world/item/Item", patched));
    }

    /**
     * {@code ItemStack} with {@code useOn} ending in {@code onItemUse(context, f)}: with {@code reference}, {@code f} is
     * {@code getItem()::useOn} after a null check (26.3.0.119); without, {@code useOn} passes null and the class already
     * has a {@code lambda$useOn$0}.
     */
    private static byte[] itemStack(boolean reference) {
        return ClassFile.of().build(STACK_DESC, type -> {
            type.withMethodBody("getItem", MethodTypeDesc.of(ITEM), ClassFile.ACC_PUBLIC, code -> {
                code.aconst_null();
                code.areturn();
            });
            type.withMethodBody(
                    "onItemUse", MethodTypeDesc.of(RESULT, CONTEXT, FUNCTION), ClassFile.ACC_PRIVATE, code -> {
                        code.aconst_null();
                        code.areturn();
                    });
            type.withMethodBody("useOn", USE_ON, ClassFile.ACC_PUBLIC, code -> {
                code.aload(0);
                code.aload(1);
                if (reference) {
                    code.aload(0);
                    code.invokevirtual(STACK_DESC, "getItem", MethodTypeDesc.of(ITEM));
                    code.dup();
                    code.invokestatic(
                            ClassDesc.of("java.util.Objects"),
                            "requireNonNull",
                            MethodTypeDesc.of(ConstantDescs.CD_Object, ConstantDescs.CD_Object));
                    code.pop();
                    code.invokedynamic(DynamicCallSiteDesc.of(
                            ConstantDescs.ofCallsiteBootstrap(
                                    ClassDesc.of("java.lang.invoke.LambdaMetafactory"),
                                    "metafactory",
                                    ConstantDescs.CD_CallSite,
                                    ConstantDescs.CD_MethodType,
                                    ConstantDescs.CD_MethodHandle,
                                    ConstantDescs.CD_MethodType),
                            "apply",
                            MethodTypeDesc.of(FUNCTION, ITEM),
                            MethodTypeDesc.of(ConstantDescs.CD_Object, ConstantDescs.CD_Object),
                            MethodHandleDesc.ofMethod(DirectMethodHandleDesc.Kind.VIRTUAL, ITEM, "useOn", USE_ON),
                            USE_ON));
                } else {
                    code.aconst_null();
                }
                code.invokevirtual(STACK_DESC, "onItemUse", MethodTypeDesc.of(RESULT, CONTEXT, FUNCTION));
                code.areturn();
            });
            if (!reference) {
                type.withMethodBody(
                        "lambda$useOn$0",
                        MethodTypeDesc.of(RESULT, CONTEXT, CONTEXT),
                        ClassFile.ACC_PRIVATE | ClassFile.ACC_SYNTHETIC,
                        code -> {
                            code.aconst_null();
                            code.areturn();
                        });
            }
        });
    }

    private static List<String> calls(MethodModel method) {
        return method.code().orElseThrow().elementList().stream()
                .filter(InvokeInstruction.class::isInstance)
                .map(InvokeInstruction.class::cast)
                .map(call -> call.owner().asInternalName() + "." + call.name().stringValue())
                .toList();
    }
}
