package dev.plexusmodloader.compat.fabric.mixin;

import dev.plexusmodloader.compat.bridge.GameClassBytes;
import java.io.ByteArrayInputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassHierarchyResolver;
import java.lang.classfile.ClassModel;
import java.lang.classfile.ClassTransform;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeTransform;
import java.lang.classfile.Instruction;
import java.lang.classfile.MethodModel;
import java.lang.classfile.Opcode;
import java.lang.classfile.instruction.InvokeDynamicInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.DirectMethodHandleDesc;
import java.lang.constant.DynamicCallSiteDesc;
import java.lang.constant.MethodHandleDesc;
import java.lang.constant.MethodTypeDesc;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A host's patch that passes a game call as a bound method reference where the earlier release of the same host passed
 * a lambda making that call, so that other loaders' mixins that wrap the call have no call to wrap (ADR-0026, ADR-0030).
 * NeoForge 26.3.0.119's {@code ItemStack.useOn(UseOnContext)} ends with {@code onItemUse(context, item::useOn)}: it
 * reads {@code getItem()}, checks it for null and binds {@code Item.useOn(UseOnContext)} to it ({@code javap},
 * 2026-12-17). NeoForge 26.2.0.95 and 26.3.0.98 pass {@code c -> this.getItem().useOn(c)}, javac's private {@code
 * lambda$useOn$0(UseOnContext, UseOnContext)}, where Fabric API's {@code ItemStackMixin} wraps {@code Item.useOn} for
 * {@code UseItemCallback}'s item use on a block ({@code NeoForgeInjectionPoints}' {@code IN_METHOD} rule moves the wrap
 * there).
 *
 * <p>Before Mixin reads the class, the method reference becomes that lambda again: the {@code getItem()} read with its
 * null check and the {@code invokedynamic} are replaced by {@code context} and an {@code invokedynamic} of {@code
 * lambda$useOn$0}, added with the 26.3.0.98 body ({@code this.getItem().useOn(c)}). {@code getItem()} is then read when
 * {@code onItemUse} calls the function instead of right before; {@code onItemUse} only copies the stack in between, and
 * {@code getItem()} is never null (it returns air for an empty stack). The class is left as it is unless {@code useOn}
 * has exactly that shape, once, and the class has no {@code lambda$useOn$0}; so 26.3.0.98, 26.2, vanilla and
 * MinecraftForge are not changed.
 *
 * <p>Thread: stateless.
 *
 * @see dev.plexusmodloader.compat.bridge.InjectionPointReplacement.Placement#IN_METHOD
 */
public final class HostMethodReferenceLambdas {

    private static final String ITEM_STACK = "net/minecraft/world/item/ItemStack";
    private static final ClassDesc ITEM_STACK_DESC = ClassDesc.ofInternalName(ITEM_STACK);
    private static final ClassDesc ITEM = ClassDesc.ofInternalName("net/minecraft/world/item/Item");
    private static final ClassDesc CONTEXT = ClassDesc.ofInternalName("net/minecraft/world/item/context/UseOnContext");
    private static final ClassDesc RESULT = ClassDesc.ofInternalName("net/minecraft/world/InteractionResult");
    private static final ClassDesc FUNCTION = ClassDesc.of("java.util.function.Function");
    private static final MethodTypeDesc USE_ON = MethodTypeDesc.of(RESULT, CONTEXT);
    private static final MethodTypeDesc GET_ITEM = MethodTypeDesc.of(ITEM);
    private static final MethodTypeDesc REQUIRE_NON_NULL =
            MethodTypeDesc.of(ConstantDescs.CD_Object, ConstantDescs.CD_Object);
    private static final String LAMBDA = "lambda$useOn$0";
    private static final MethodTypeDesc LAMBDA_TYPE = MethodTypeDesc.of(RESULT, CONTEXT, CONTEXT);
    private static final DirectMethodHandleDesc METAFACTORY = MethodHandleDesc.ofMethod(
            DirectMethodHandleDesc.Kind.STATIC,
            ClassDesc.of("java.lang.invoke.LambdaMetafactory"),
            "metafactory",
            MethodTypeDesc.of(
                    ConstantDescs.CD_CallSite,
                    ConstantDescs.CD_MethodHandles_Lookup,
                    ConstantDescs.CD_String,
                    ConstantDescs.CD_MethodType,
                    ConstantDescs.CD_MethodType,
                    ConstantDescs.CD_MethodHandle,
                    ConstantDescs.CD_MethodType));

    private HostMethodReferenceLambdas() {}

    /**
     * {@code bytes} of class {@code className} with the method reference turned into the lambda, or {@code bytes} itself
     * when the class does not have that shape.
     *
     * @param classes the game's classes, for the stack map frames of the changed method
     * @param className the class name, with dots or slashes
     */
    public static byte[] apply(GameClassBytes classes, String className, byte[] bytes) {
        if (!className.replace('.', '/').equals(ITEM_STACK)) {
            return bytes;
        }
        ClassModel model = ClassFile.of().parse(bytes);
        if (model.methods().stream().anyMatch(method -> method.methodName().equalsString(LAMBDA))) {
            return bytes;
        }
        List<MethodModel> useOn = model.methods().stream()
                .filter(method -> method.methodName().equalsString("useOn")
                        && method.methodType().equalsString(USE_ON.descriptorString()))
                .toList();
        if (useOn.size() != 1) {
            return bytes;
        }
        Optional<Integer> start = referenceStart(useOn.getFirst());
        if (start.isEmpty()) {
            return bytes;
        }
        int first = start.get();
        ClassHierarchyResolver hierarchy = ClassHierarchyResolver.defaultResolver()
                .orElse(ClassHierarchyResolver.ofResourceParsing(desc -> classes.classBytes(desc.descriptorString()
                                .substring(1, desc.descriptorString().length() - 1))
                        .map(ByteArrayInputStream::new)
                        .orElse(null)));
        ClassFile classFile = ClassFile.of(ClassFile.ClassHierarchyResolverOption.of(hierarchy));
        CodeTransform replace = CodeTransform.ofStateful(() -> new CodeTransform() {
            private int index;

            @Override
            public void accept(java.lang.classfile.CodeBuilder code, CodeElement element) {
                int at = index++;
                if (at < first || at > first + LENGTH - 1) {
                    code.with(element);
                } else if (at == first + LENGTH - 1) {
                    code.aload(1);
                    code.invokedynamic(DynamicCallSiteDesc.of(
                            METAFACTORY,
                            "apply",
                            MethodTypeDesc.of(FUNCTION, ITEM_STACK_DESC, CONTEXT),
                            MethodTypeDesc.of(ConstantDescs.CD_Object, ConstantDescs.CD_Object),
                            MethodHandleDesc.ofMethod(
                                    DirectMethodHandleDesc.Kind.VIRTUAL, ITEM_STACK_DESC, LAMBDA, LAMBDA_TYPE),
                            USE_ON));
                }
            }
        });
        ClassTransform transform = ClassTransform.transformingMethodBodies(
                        method -> method.methodName().equalsString("useOn")
                                && method.methodType().equalsString(USE_ON.descriptorString()),
                        replace)
                .andThen(ClassTransform.endHandler(type -> type.withMethodBody(
                        LAMBDA, LAMBDA_TYPE, ClassFile.ACC_PRIVATE | ClassFile.ACC_SYNTHETIC, code -> {
                            code.aload(0);
                            code.invokevirtual(ITEM_STACK_DESC, "getItem", GET_ITEM);
                            code.aload(2);
                            code.invokevirtual(ITEM, "useOn", USE_ON);
                            code.areturn();
                        })));
        return classFile.transformClass(model, transform);
    }

    /** A view of {@code classes} as {@link #apply} leaves them. */
    public static GameClassBytes view(GameClassBytes classes) {
        return new GameClassBytes() {
            @Override
            public Optional<byte[]> classBytes(String className) {
                return classes.classBytes(className).map(bytes -> apply(classes, className, bytes));
            }

            @Override
            public boolean isDefined(String className) {
                return classes.isDefined(className);
            }
        };
    }

    /** The code elements replaced: {@code getItem()}, {@code dup}, {@code requireNonNull}, {@code pop}, the reference. */
    private static final int LENGTH = 5;

    /**
     * The index, among {@code method}'s code elements, of the {@code getItem()} that starts the one bound reference to
     * {@code Item.useOn}, with the four that follow it as the only elements up to the reference; empty unless there is
     * exactly one such reference with that shape, right after {@code this}.
     */
    private static Optional<Integer> referenceStart(MethodModel method) {
        List<CodeElement> elements = new ArrayList<>();
        method.code().ifPresent(code -> elements.addAll(code.elementList()));
        Integer found = null;
        for (int i = 0; i < elements.size(); i++) {
            if (!(elements.get(i) instanceof InvokeDynamicInstruction indy) || !isUseOnReference(indy)) {
                continue;
            }
            int start = i - (LENGTH - 1);
            if (found != null
                    || start < 1
                    || !(elements.get(start - 1) instanceof Instruction self)
                    || self.opcode() != Opcode.ALOAD_0
                    || !(elements.get(start) instanceof InvokeInstruction getItem)
                    || getItem.opcode() != Opcode.INVOKEVIRTUAL
                    || !getItem.owner().asInternalName().equals(ITEM_STACK)
                    || !getItem.name().equalsString("getItem")
                    || !getItem.type().equalsString(GET_ITEM.descriptorString())
                    || !(elements.get(start + 1) instanceof Instruction dup)
                    || dup.opcode() != Opcode.DUP
                    || !(elements.get(start + 2) instanceof InvokeInstruction check)
                    || check.opcode() != Opcode.INVOKESTATIC
                    || !check.owner().asInternalName().equals("java/util/Objects")
                    || !check.name().equalsString("requireNonNull")
                    || !check.type().equalsString(REQUIRE_NON_NULL.descriptorString())
                    || !(elements.get(start + 3) instanceof Instruction pop)
                    || pop.opcode() != Opcode.POP) {
                return Optional.empty();
            }
            found = start;
        }
        return Optional.ofNullable(found);
    }

    /** Whether {@code indy} binds {@code Item.useOn(UseOnContext)} to an {@code Item} as a {@code Function}. */
    private static boolean isUseOnReference(InvokeDynamicInstruction indy) {
        List<java.lang.constant.ConstantDesc> arguments = indy.bootstrapArgs();
        return indy.bootstrapMethod().equals(METAFACTORY)
                && indy.name().equalsString("apply")
                && indy.typeSymbol().equals(MethodTypeDesc.of(FUNCTION, ITEM))
                && arguments.size() == 3
                && arguments.get(1) instanceof DirectMethodHandleDesc target
                && target.kind() == DirectMethodHandleDesc.Kind.VIRTUAL
                && target.owner().equals(ITEM)
                && target.methodName().equals("useOn")
                && target.lookupDescriptor().equals(USE_ON.descriptorString())
                && arguments.get(2).equals(USE_ON);
    }
}
