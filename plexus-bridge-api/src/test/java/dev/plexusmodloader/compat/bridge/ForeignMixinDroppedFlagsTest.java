package dev.plexusmodloader.compat.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationElement;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.MethodModel;
import java.lang.classfile.attribute.RuntimeInvisibleAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * ADR-0051 82: Open Parties and Claims' injections into MinecraftForge's {@code Block.dropResources} with a "drop
 * experience" flag, and at the call that gives an experience orb its player, move to NeoForge's forms.
 */
class ForeignMixinDroppedFlagsTest {

    private static final String BLOCK = "net/minecraft/world/level/block/Block";
    private static final ClassDesc BLOCK_DESC = ClassDesc.ofInternalName(BLOCK);
    private static final ClassDesc CALLBACK_INFO =
            ClassDesc.ofInternalName("org/spongepowered/asm/mixin/injection/callback/CallbackInfo");
    private static final ClassDesc MIXIN_DESC = ClassDesc.of("example.mixin.BlockMixin");
    private static final MethodTypeDesc HOST =
            MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_String, ConstantDescs.CD_long);
    private static final MethodTypeDesc FLAGGED = MethodTypeDesc.of(
            ConstantDescs.CD_void, ConstantDescs.CD_String, ConstantDescs.CD_long, ConstantDescs.CD_boolean);
    private static final String FLAGGED_NAME = "dropResources" + FLAGGED.descriptorString();
    private static final String HOST_NAME = "dropResources" + HOST.descriptorString();
    private static final String NEAREST = "Lexample/Level;nearest(D)Ljava/lang/String;";
    private static final String FROM_EVENT = "Lexample/Event;player()Ljava/lang/String;";
    private static final List<ForeignMixinRetarget> RULES = List.of(
            new ForeignMixinRetarget(
                    BLOCK, "dropResources", FLAGGED_NAME, HOST_NAME, ForeignMixinRetarget.Kind.DROPPED_FLAG),
            new ForeignMixinRetarget(BLOCK, "follow", NEAREST, FROM_EVENT, ForeignMixinRetarget.Kind.SAME_VALUE));

    private static final String INJECTION = "Lorg/spongepowered/asm/mixin/injection/";

    @Test
    void handlerWithTheArgumentsIsCalledThroughOneWithoutTheFlag() throws ReflectiveOperationException {
        byte[] rewritten = ForeignMixinRetargets.apply(
                mixin("Inject", FLAGGED_NAME, handler(FLAGGED), at("RETURN", null)), RULES, game(false));
        assertEquals(
                Map.of("handler$plexusWithoutFlag" + handler(HOST).descriptorString(), HOST_NAME),
                selectors(rewritten));
        // The added handler passes the host's arguments on, with true for the flag; the mixin's one stores them.
        Class<?> type = new ClassLoader(getClass().getClassLoader()) {
            @Override
            protected Class<?> findClass(String name) throws ClassNotFoundException {
                byte[] bytes = name.equals("example.mixin.BlockMixin")
                        ? rewritten
                        : ClassFile.of().build(CALLBACK_INFO, builder -> {});
                return defineClass(name, bytes, 0, bytes.length);
            }
        }.loadClass("example.mixin.BlockMixin");
        Class<?> callback = type.getClassLoader().loadClass(CALLBACK_INFO.packageName() + ".CallbackInfo");
        var added = type.getDeclaredMethod("handler$plexusWithoutFlag", String.class, long.class, callback);
        added.setAccessible(true);
        added.invoke(null, "stone", 7L, null);
        assertEquals("stone7true", type.getField("seen").get(null));
    }

    @Test
    void handlersWithoutTheArgumentsOnlyChangeTheirSelector() {
        MethodTypeDesc argument = MethodTypeDesc.of(ConstantDescs.CD_String, ConstantDescs.CD_String);
        assertEquals(
                Map.of("handler" + argument.descriptorString(), HOST_NAME),
                selectors(ForeignMixinRetargets.apply(
                        mixin("ModifyArg", FLAGGED_NAME, argument, at("INVOKE", NEAREST)), RULES, game(false))));
        MethodTypeDesc callbackOnly = MethodTypeDesc.of(ConstantDescs.CD_void, CALLBACK_INFO);
        assertEquals(
                Map.of("handler" + callbackOnly.descriptorString(), HOST_NAME),
                selectors(ForeignMixinRetargets.apply(
                        mixin("Inject", FLAGGED_NAME, callbackOnly, at("RETURN", null)), RULES, game(false))));
    }

    @Test
    void otherShapesStayAsWritten() {
        byte[] mixin = mixin("Inject", FLAGGED_NAME, handler(FLAGGED), at("RETURN", null));
        // MinecraftForge's own game has the form with the flag.
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, game(true)));
        byte[] host = mixin("Inject", HOST_NAME, handler(HOST), at("RETURN", null));
        assertSame(host, ForeignMixinRetargets.apply(host, RULES, game(false)));
        byte[] local = mixin(
                "Inject",
                FLAGGED_NAME,
                handler(FLAGGED.insertParameterTypes(3, ConstantDescs.CD_int)),
                at("RETURN", null));
        assertSame(local, ForeignMixinRetargets.apply(local, RULES, game(false)));
    }

    @Test
    void variableFromAReplacedCallIsReadFromTheHostsCall() {
        MethodTypeDesc variable = MethodTypeDesc.of(ConstantDescs.CD_String, ConstantDescs.CD_String);
        byte[] mixin = mixin("ModifyVariable", "follow", variable, at("INVOKE_ASSIGN", NEAREST));
        assertEquals(Optional.of(FROM_EVENT), atTarget(ForeignMixinRetargets.apply(mixin, RULES, game(false))));
        assertSame(mixin, ForeignMixinRetargets.apply(mixin, RULES, game(true)));
        // At the call itself the handler would stand before another call.
        byte[] before = mixin("ModifyVariable", "follow", variable, at("INVOKE", NEAREST));
        assertSame(before, ForeignMixinRetargets.apply(before, RULES, game(false)));
    }

    private static MethodTypeDesc handler(MethodTypeDesc target) {
        return target.insertParameterTypes(target.parameterCount(), CALLBACK_INFO);
    }

    /** The patched class: MinecraftForge's shapes with {@code forge}, otherwise NeoForge's. */
    private static Function<String, Optional<byte[]>> game(boolean forge) {
        byte[] block = ClassFile.of().build(BLOCK_DESC, type -> {
            int flags = ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC;
            type.withMethodBody("dropResources", HOST, flags, code -> code.return_());
            if (forge) {
                type.withMethodBody("dropResources", FLAGGED, flags, code -> code.return_());
            }
            type.withMethodBody("follow", MethodTypeDesc.of(ConstantDescs.CD_void), flags, code -> {
                code.aconst_null();
                if (forge) {
                    code.dconst_0();
                    code.invokevirtual(
                            ClassDesc.of("example.Level"),
                            "nearest",
                            MethodTypeDesc.of(ConstantDescs.CD_String, ConstantDescs.CD_double));
                } else {
                    code.invokevirtual(
                            ClassDesc.of("example.Event"), "player", MethodTypeDesc.of(ConstantDescs.CD_String));
                }
                code.astore(0);
                code.return_();
            });
        });
        return name -> name.equals(BLOCK) ? Optional.of(block) : Optional.empty();
    }

    private static AnnotationValue at(String value, String target) {
        List<AnnotationElement> elements = new ArrayList<>(List.of(AnnotationElement.ofString("value", value)));
        if (target != null) {
            elements.add(AnnotationElement.ofString("target", target));
        }
        return AnnotationValue.ofAnnotation(Annotation.of(ClassDesc.ofDescriptor(INJECTION + "At;"), elements));
    }

    /**
     * A mixin of {@code Block} with one static handler; a handler with {@link #FLAGGED}'s arguments stores them in the
     * field {@code seen}.
     */
    private static byte[] mixin(String injector, String method, MethodTypeDesc handler, AnnotationValue at) {
        return ClassFile.of().build(MIXIN_DESC, type -> {
            type.withFlags(ClassFile.ACC_PUBLIC);
            type.withField("seen", ConstantDescs.CD_String, ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC);
            type.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                    ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/Mixin;"),
                    AnnotationElement.of("value", AnnotationValue.ofArray(AnnotationValue.ofClass(BLOCK_DESC))))));
            type.withMethod(
                    "handler",
                    handler,
                    ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC,
                    builder -> builder.with(RuntimeVisibleAnnotationsAttribute.of(Annotation.of(
                                    ClassDesc.ofDescriptor(INJECTION + injector + ";"),
                                    AnnotationElement.of(
                                            "method", AnnotationValue.ofArray(AnnotationValue.ofString(method))),
                                    AnnotationElement.of("at", at))))
                            .withCode(code -> {
                                if (handler.equals(handler(FLAGGED))) {
                                    code.aload(0);
                                    code.lload(1);
                                    append(code, ConstantDescs.CD_long);
                                    code.iload(3);
                                    append(code, ConstantDescs.CD_boolean);
                                    code.putstatic(MIXIN_DESC, "seen", ConstantDescs.CD_String);
                                }
                                if (handler.returnType().equals(ConstantDescs.CD_void)) {
                                    code.return_();
                                } else {
                                    code.aload(0);
                                    code.areturn();
                                }
                            }));
        });
    }

    private static void append(java.lang.classfile.CodeBuilder code, ClassDesc type) {
        code.invokestatic(ConstantDescs.CD_String, "valueOf", MethodTypeDesc.of(ConstantDescs.CD_String, type));
        code.invokevirtual(
                ConstantDescs.CD_String, "concat", MethodTypeDesc.of(ConstantDescs.CD_String, ConstantDescs.CD_String));
    }

    /** The {@code method} selector of each method with an injector, by the method's name and descriptor. */
    private static Map<String, String> selectors(byte[] mixin) {
        Map<String, String> selectors = new TreeMap<>();
        for (MethodModel method : ClassFile.of().parse(mixin).methods()) {
            injector(method)
                    .ifPresent(annotation -> selectors.put(
                            method.methodName().stringValue()
                                    + method.methodType().stringValue(),
                            ((AnnotationValue.OfString) ((AnnotationValue.OfArray) element(annotation, "method")
                                                    .orElseThrow())
                                            .values()
                                            .getFirst())
                                    .stringValue()));
        }
        return selectors;
    }

    private static Optional<String> atTarget(byte[] mixin) {
        return ClassFile.of().parse(mixin).methods().stream()
                .flatMap(method -> injector(method).stream())
                .flatMap(annotation -> element(annotation, "at").stream())
                .flatMap(at -> element(((AnnotationValue.OfAnnotation) at).annotation(), "target").stream())
                .map(target -> ((AnnotationValue.OfString) target).stringValue())
                .findFirst();
    }

    private static Optional<Annotation> injector(MethodModel method) {
        return method.findAttribute(Attributes.runtimeVisibleAnnotations())
                .map(attribute -> attribute.annotations().getFirst());
    }

    private static Optional<AnnotationValue> element(Annotation annotation, String name) {
        return annotation.elements().stream()
                .filter(element -> element.name().equalsString(name))
                .map(AnnotationElement::value)
                .findFirst();
    }
}
