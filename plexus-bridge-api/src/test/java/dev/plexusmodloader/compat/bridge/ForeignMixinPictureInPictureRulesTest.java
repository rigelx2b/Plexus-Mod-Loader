package dev.plexusmodloader.compat.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationElement;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.ClassFile;
import java.lang.classfile.Label;
import java.lang.classfile.attribute.RuntimeInvisibleAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * ADR-0051 97: a mixin's {@code @Shadow} of a field the host's class does not have reads it from a static method, and a
 * {@code @ModifyVariable} of a list argument whose elements the host takes in another type goes through a converter.
 * The rewritten classes are loaded and run.
 */
class ForeignMixinPictureInPictureRulesTest {

    private static final String GUI = "example/Gui";
    private static final ClassDesc GUI_DESC = ClassDesc.ofInternalName(GUI);
    private static final ClassDesc MIXIN = ClassDesc.of("example.mixin.GuiMixin");
    private static final ClassDesc HOST = ClassDesc.of("example.host.Adapter");
    private static final ClassDesc MAP = ClassDesc.of("java.util.Map");
    private static final ClassDesc LIST = ClassDesc.of("java.util.List");
    private static final ClassDesc ARRAY_LIST = ClassDesc.of("java.util.ArrayList");
    private static final String READS = "Lexample/Pools;create(Ljava/util/List;)Ljava/util/Map;";
    private static final List<ForeignMixinRetarget> RULES = List.of(
            new ForeignMixinRetarget(
                    GUI,
                    "renderers",
                    "Ljava/util/Map;",
                    "Lexample/host/Adapter;renderers(Ljava/lang/Object;)Ljava/util/Map;",
                    ForeignMixinRetarget.Kind.MISSING_FIELD),
            new ForeignMixinRetarget(
                    GUI,
                    "<init>",
                    READS,
                    "Lexample/host/Adapter;convert(Ljava/util/List;Ljava/util/List;)Ljava/util/List;",
                    ForeignMixinRetarget.Kind.CONVERTED_LIST));
    private static final String MIXIN_PACKAGE = "Lorg/spongepowered/asm/mixin/";

    @Test
    void readsOfAMissingShadowFieldComeFromTheHostsMethod() throws ReflectiveOperationException {
        byte[] rewritten = ForeignMixinRetargets.apply(fieldMixin(false), RULES, game(false));
        assertTrue(ClassFile.of().parse(rewritten).fields().isEmpty());
        assertTrue(ClassFile.of().verify(rewritten).isEmpty());
        Class<?> type = load(rewritten);
        Object mixin = type.getDeclaredConstructor().newInstance();
        Method count = type.getDeclaredMethod("count");
        count.setAccessible(true);
        // The adapter's map has two entries; the loop counts them.
        assertEquals(2, count.invoke(mixin));
    }

    @Test
    void aFieldTheHostHasOrTheMixinWritesStays() {
        byte[] read = fieldMixin(false);
        assertSame(read, ForeignMixinRetargets.apply(read, RULES, game(true)));
        byte[] written = fieldMixin(true);
        assertSame(written, ForeignMixinRetargets.apply(written, RULES, game(false)));
    }

    @Test
    void listHandlerGetsAnEmptyListAndTheConverterTheHostsList() throws ReflectiveOperationException {
        byte[] rewritten = ForeignMixinRetargets.apply(listMixin("HEAD", false), RULES, game(false));
        assertTrue(ClassFile.of().verify(rewritten).isEmpty());
        Method added = load(rewritten).getDeclaredMethod("add$plexusConverted", List.class);
        added.setAccessible(true);
        // The handler adds "forge" to what it gets; the converter puts that after the host's list.
        assertEquals(List.of("neo", "forge"), added.invoke(null, List.of("neo")));
        assertEquals(
                List.of("add$plexusConverted"),
                ClassFile.of().parse(rewritten).methods().stream()
                        .filter(method -> method.findAttribute(
                                        java.lang.classfile.Attributes.runtimeVisibleAnnotations())
                                .isPresent())
                        .map(method -> method.methodName().stringValue())
                        .toList());
    }

    /** Physics Mod 3.2.5 for 26.3 names {@code argsOnly}; 3.2.4 for 26.2 does not (ADR-0051 166). */
    @Test
    void listHandlerThatTakesArgumentsOnlyMovesToo() throws ReflectiveOperationException {
        byte[] rewritten = ForeignMixinRetargets.apply(listMixin("HEAD", false, true), RULES, game(false));
        Method added = load(rewritten).getDeclaredMethod("add$plexusConverted", List.class);
        added.setAccessible(true);
        assertEquals(List.of("neo", "forge"), added.invoke(null, List.of("neo")));
    }

    @Test
    void otherListHandlersStay() {
        byte[] head = listMixin("HEAD", false);
        // MinecraftForge's constructor does not hand the list to the host's pools.
        assertSame(head, ForeignMixinRetargets.apply(head, RULES, game(true)));
        byte[] tail = listMixin("TAIL", false);
        assertSame(tail, ForeignMixinRetargets.apply(tail, RULES, game(false)));
        byte[] named = listMixin("HEAD", true);
        assertSame(named, ForeignMixinRetargets.apply(named, RULES, game(false)));
    }

    /** The patched {@code Gui}: MinecraftForge's with {@code forge} (the field, no pools), otherwise NeoForge's. */
    private static Function<String, Optional<byte[]>> game(boolean forge) {
        byte[] gui = ClassFile.of().build(GUI_DESC, type -> {
            if (forge) {
                type.withField("renderers", MAP, ClassFile.ACC_PRIVATE | ClassFile.ACC_FINAL);
            } else {
                type.withField("pools", MAP, ClassFile.ACC_PRIVATE | ClassFile.ACC_FINAL);
            }
            type.withMethodBody(
                    "<init>", MethodTypeDesc.of(ConstantDescs.CD_void, LIST), ClassFile.ACC_PUBLIC, code -> {
                        code.aload(0);
                        code.invokespecial(ConstantDescs.CD_Object, "<init>", ConstantDescs.MTD_void);
                        if (!forge) {
                            code.aload(1);
                            code.invokestatic(ClassDesc.of("example.Pools"), "create", MethodTypeDesc.of(MAP, LIST));
                            code.pop();
                        }
                        code.return_();
                    });
        });
        return name -> name.equals(GUI) ? Optional.of(gui) : Optional.empty();
    }

    private static void mixinAnnotation(java.lang.classfile.ClassBuilder type) {
        type.withFlags(ClassFile.ACC_PUBLIC);
        type.with(RuntimeInvisibleAnnotationsAttribute.of(Annotation.of(
                ClassDesc.ofDescriptor(MIXIN_PACKAGE + "Mixin;"),
                AnnotationElement.of("value", AnnotationValue.ofArray(AnnotationValue.ofClass(GUI_DESC))))));
        type.withMethodBody("<init>", ConstantDescs.MTD_void, ClassFile.ACC_PUBLIC, code -> {
            code.aload(0);
            code.invokespecial(ConstantDescs.CD_Object, "<init>", ConstantDescs.MTD_void);
            code.return_();
        });
    }

    /** A mixin with a {@code @Shadow} map and a loop over its values; with {@code writes}, it also sets the map. */
    private static byte[] fieldMixin(boolean writes) {
        return ClassFile.of().build(MIXIN, type -> {
            mixinAnnotation(type);
            type.withField(
                    "renderers",
                    MAP,
                    field -> field.withFlags(ClassFile.ACC_PRIVATE)
                            .with(RuntimeVisibleAnnotationsAttribute.of(
                                    Annotation.of(ClassDesc.ofDescriptor(MIXIN_PACKAGE + "Shadow;")))));
            type.withMethodBody("count", MethodTypeDesc.of(ConstantDescs.CD_int), ClassFile.ACC_PRIVATE, code -> {
                ClassDesc iterator = ClassDesc.of("java.util.Iterator");
                if (writes) {
                    code.aload(0);
                    code.aconst_null();
                    code.putfield(MIXIN, "renderers", MAP);
                }
                code.iconst_0();
                code.istore(1);
                code.aload(0);
                code.getfield(MIXIN, "renderers", MAP);
                code.invokeinterface(MAP, "values", MethodTypeDesc.of(ClassDesc.of("java.util.Collection")));
                code.invokeinterface(ClassDesc.of("java.util.Collection"), "iterator", MethodTypeDesc.of(iterator));
                code.astore(2);
                Label loop = code.newBoundLabel();
                Label done = code.newLabel();
                code.aload(2);
                code.invokeinterface(iterator, "hasNext", MethodTypeDesc.of(ConstantDescs.CD_boolean));
                code.ifeq(done);
                code.aload(2);
                code.invokeinterface(iterator, "next", MethodTypeDesc.of(ConstantDescs.CD_Object));
                code.pop();
                code.iinc(1, 1);
                code.goto_(loop);
                code.labelBinding(done);
                code.iload(1);
                code.ireturn();
            });
        });
    }

    /** A mixin whose static {@code @ModifyVariable} handler adds {@code "forge"} to a copy of the list it gets. */
    private static byte[] listMixin(String at, boolean named) {
        return listMixin(at, named, false);
    }

    private static byte[] listMixin(String at, boolean named, boolean argsOnly) {
        return ClassFile.of().build(MIXIN, type -> {
            mixinAnnotation(type);
            List<AnnotationElement> elements = new java.util.ArrayList<>(List.of(
                    AnnotationElement.of("method", AnnotationValue.ofArray(AnnotationValue.ofString("<init>"))),
                    AnnotationElement.of(
                            "at",
                            AnnotationValue.ofAnnotation(Annotation.of(
                                    ClassDesc.ofDescriptor(MIXIN_PACKAGE + "injection/At;"),
                                    AnnotationElement.ofString("value", at)))),
                    AnnotationElement.ofInt("ordinal", 0)));
            if (argsOnly) {
                elements.add(AnnotationElement.ofBoolean("argsOnly", true));
            }
            if (named) {
                elements.add(AnnotationElement.ofString("name", "renderers"));
            }
            type.withMethod(
                    "add",
                    MethodTypeDesc.of(LIST, LIST),
                    ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC,
                    method -> method.with(RuntimeVisibleAnnotationsAttribute.of(Annotation.of(
                                    ClassDesc.ofDescriptor(MIXIN_PACKAGE + "injection/ModifyVariable;"), elements)))
                            .withCode(code -> {
                                code.new_(ARRAY_LIST);
                                code.dup();
                                code.aload(0);
                                code.invokespecial(
                                        ARRAY_LIST,
                                        "<init>",
                                        MethodTypeDesc.of(ConstantDescs.CD_void, ClassDesc.of("java.util.Collection")));
                                code.astore(1);
                                code.aload(1);
                                code.ldc("forge");
                                code.invokeinterface(
                                        LIST,
                                        "add",
                                        MethodTypeDesc.of(ConstantDescs.CD_boolean, ConstantDescs.CD_Object));
                                code.pop();
                                code.aload(1);
                                code.areturn();
                            }));
        });
    }

    /** The host's adapter: a map of two entries, and a converter that appends the handler's answer to the host's list. */
    private static byte[] adapter() {
        return ClassFile.of().build(HOST, type -> {
            type.withFlags(ClassFile.ACC_PUBLIC);
            type.withMethodBody(
                    "renderers",
                    MethodTypeDesc.of(MAP, ConstantDescs.CD_Object),
                    ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC,
                    code -> {
                        code.ldc("a");
                        code.ldc("1");
                        code.ldc("b");
                        code.ldc("2");
                        code.invokestatic(
                                MAP,
                                "of",
                                MethodTypeDesc.of(
                                        MAP,
                                        ConstantDescs.CD_Object,
                                        ConstantDescs.CD_Object,
                                        ConstantDescs.CD_Object,
                                        ConstantDescs.CD_Object),
                                true);
                        code.areturn();
                    });
            type.withMethodBody(
                    "convert",
                    MethodTypeDesc.of(LIST, LIST, LIST),
                    ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC,
                    code -> {
                        code.new_(ARRAY_LIST);
                        code.dup();
                        code.aload(0);
                        code.invokespecial(
                                ARRAY_LIST,
                                "<init>",
                                MethodTypeDesc.of(ConstantDescs.CD_void, ClassDesc.of("java.util.Collection")));
                        code.astore(2);
                        code.aload(2);
                        code.aload(1);
                        code.invokeinterface(
                                LIST,
                                "addAll",
                                MethodTypeDesc.of(ConstantDescs.CD_boolean, ClassDesc.of("java.util.Collection")));
                        code.pop();
                        code.aload(2);
                        code.areturn();
                    });
        });
    }

    private Class<?> load(byte[] mixin) throws ClassNotFoundException {
        Map<String, byte[]> classes = Map.of("example.mixin.GuiMixin", mixin, "example.host.Adapter", adapter());
        return new ClassLoader(getClass().getClassLoader()) {
            @Override
            protected Class<?> findClass(String name) throws ClassNotFoundException {
                byte[] bytes = classes.get(name);
                if (bytes == null) {
                    throw new ClassNotFoundException(name);
                }
                return defineClass(name, bytes, 0, bytes.length);
            }
        }.loadClass("example.mixin.GuiMixin");
    }
}
