package dev.plexusmodloader.runtime.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.plexusmodloader.api.runtime.GameSide;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationElement;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.ClassBuilder;
import java.lang.classfile.ClassFile;
import java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.DirectMethodHandleDesc;
import java.lang.constant.MethodHandleDesc;
import java.lang.constant.MethodTypeDesc;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * ADR-0051 53: a Forge mod whose construction reads the client's {@code Minecraft} is named, with the call chain; one
 * that reads it only in a listener is not.
 */
class ForgeOnNeoForgeConstructionTest {

    private static final ClassDesc MINECRAFT = ClassDesc.ofInternalName(ForgeOnNeoForgeConstruction.MINECRAFT);
    private static final ClassDesc MOD = ClassDesc.of("example.ExampleMod");
    private static final ClassDesc HELPER = ClassDesc.of("example.Helper");
    private static final ClassDesc SERVICE = ClassDesc.of("example.Service");
    private static final ClassDesc SERVICE_IMPL = ClassDesc.of("example.ServiceImpl");
    private static final MethodTypeDesc VOID = MethodTypeDesc.of(ConstantDescs.CD_void);
    private static final MethodTypeDesc GET_INSTANCE = MethodTypeDesc.of(MINECRAFT);

    @TempDir
    Path directory;

    /** As Mouse Tweaks: the constructor calls a method that calls {@code Minecraft.getInstance()}. */
    @Test
    void aConstructorReachingMinecraftIsNamedWithItsChain() throws IOException {
        Map<ClassDesc, byte[]> classes = new LinkedHashMap<>();
        classes.put(MOD, mod(code -> code.invokestatic(HELPER, "initialize", VOID)));
        classes.put(
                HELPER,
                type(
                        HELPER,
                        null,
                        type -> type.withMethodBody(
                                "initialize", VOID, ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC, code -> {
                                    code.invokestatic(MINECRAFT, "getInstance", GET_INSTANCE);
                                    code.pop();
                                    code.return_();
                                })));
        assertEquals(
                Optional.of("ExampleMod.<init> -> Helper.initialize calls Minecraft.getInstance()"),
                ForgeOnNeoForgeConstruction.readsMinecraft(jar(classes)));
    }

    /** The pre-launch check's reason, on a client only: a dedicated server has no {@code Minecraft} to read. */
    @Test
    void theReasonIsGivenOnAClientOnly() throws IOException {
        Map<ClassDesc, byte[]> classes = new LinkedHashMap<>();
        classes.put(MOD, mod(code -> {
            code.invokestatic(MINECRAFT, "getInstance", GET_INSTANCE);
            code.pop();
        }));
        Path jar = jar(classes);
        assertEquals(
                Optional.of("construction reads the client's Minecraft, which NeoForge makes only after constructing"
                        + " mods (ExampleMod.<init> calls Minecraft.getInstance(); ADR-0051 53)"),
                ForgeOnNeoForgeConstruction.reason(jar, GameSide.CLIENT, "NeoForge"));
        assertEquals(Optional.empty(), ForgeOnNeoForgeConstruction.reason(jar, GameSide.DEDICATED_SERVER, "NeoForge"));
    }

    /**
     * ADR-0051 54: on a client, the jars a host holds back to construct where MinecraftForge does, with their chains, in
     * the order given; a mod that does not read {@code Minecraft} at construction and every mod on a server are not.
     */
    @Test
    void theModsReadingMinecraftAtConstructionTakeTheLatePathOnAClientOnly() throws IOException {
        Map<ClassDesc, byte[]> reads = new LinkedHashMap<>();
        reads.put(MOD, mod(code -> {
            code.invokestatic(MINECRAFT, "getInstance", GET_INSTANCE);
            code.pop();
        }));
        Path late = Files.move(jar(reads), directory.resolve("late.jar"));
        Map<ClassDesc, byte[]> plain = new LinkedHashMap<>();
        plain.put(MOD, mod(code -> {}));
        Path early = Files.move(jar(plain), directory.resolve("early.jar"));

        assertEquals(
                Map.of(late, "ExampleMod.<init> calls Minecraft.getInstance()"),
                ForgeOnNeoForgeConstruction.late(java.util.List.of(early, late), GameSide.CLIENT));
        assertEquals(
                Map.of(), ForgeOnNeoForgeConstruction.late(java.util.List.of(early, late), GameSide.DEDICATED_SERVER));
    }

    /**
     * As Simple Voice Chat: the constructor calls a method of an abstract class, whose subclass (made by a service
     * loader, which the walk does not see) took {@code Minecraft} in its constructor.
     */
    @Test
    void theConstructorOfAnOverridingClassIsFollowed() throws IOException {
        Map<ClassDesc, byte[]> classes = new LinkedHashMap<>();
        classes.put(MOD, mod(code -> {
            code.aconst_null();
            code.invokevirtual(SERVICE, "addSource", VOID);
        }));
        classes.put(SERVICE, type(SERVICE, null, type -> {
            type.withFlags(ClassFile.ACC_PUBLIC | ClassFile.ACC_ABSTRACT);
            type.withMethod("addSource", VOID, ClassFile.ACC_PUBLIC | ClassFile.ACC_ABSTRACT, method -> {});
        }));
        classes.put(SERVICE_IMPL, type(SERVICE_IMPL, SERVICE, type -> {
            type.withMethodBody("<init>", VOID, ClassFile.ACC_PUBLIC, code -> {
                code.aload(0);
                code.invokespecial(SERVICE, "<init>", VOID);
                code.invokestatic(MINECRAFT, "getInstance", GET_INSTANCE);
                code.pop();
                code.return_();
            });
            type.withMethodBody("addSource", VOID, ClassFile.ACC_PUBLIC, code -> code.return_());
        }));
        assertEquals(
                Optional.of("ExampleMod.<init> -> ServiceImpl.<init> calls Minecraft.getInstance()"),
                ForgeOnNeoForgeConstruction.readsMinecraft(jar(classes)));
    }

    /** A static field of a jar class runs its static initializer, which reads {@code Minecraft.instance}. */
    @Test
    void aStaticInitializerReadingTheInstanceFieldIsNamed() throws IOException {
        Map<ClassDesc, byte[]> classes = new LinkedHashMap<>();
        classes.put(MOD, mod(code -> {
            code.getstatic(HELPER, "VALUE", ConstantDescs.CD_Object);
            code.pop();
        }));
        classes.put(HELPER, type(HELPER, null, type -> {
            type.withField("VALUE", ConstantDescs.CD_Object, ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC);
            type.withMethodBody("<clinit>", VOID, ClassFile.ACC_STATIC, code -> {
                code.getstatic(MINECRAFT, "instance", MINECRAFT);
                code.putstatic(HELPER, "VALUE", ConstantDescs.CD_Object);
                code.return_();
            });
        }));
        assertEquals(
                Optional.of("ExampleMod.<init> -> Helper.<clinit> reads Minecraft.instance"),
                ForgeOnNeoForgeConstruction.readsMinecraft(jar(classes)));
    }

    /** A listener's lambda that reads {@code Minecraft} runs when its event comes, after construction. */
    @Test
    void aLambdaBodyIsNotFollowed() throws IOException {
        DirectMethodHandleDesc metafactory = ConstantDescs.ofCallsiteBootstrap(
                ClassDesc.of("java.lang.invoke.LambdaMetafactory"),
                "metafactory",
                ConstantDescs.CD_CallSite,
                ConstantDescs.CD_MethodType,
                ConstantDescs.CD_MethodHandle,
                ConstantDescs.CD_MethodType);
        ClassDesc runnable = ClassDesc.of("java.lang.Runnable");
        Map<ClassDesc, byte[]> classes = new LinkedHashMap<>();
        classes.put(MOD, type(MOD, null, type -> {
            annotate(type);
            type.withMethodBody("<init>", VOID, ClassFile.ACC_PUBLIC, code -> {
                code.aload(0);
                code.invokespecial(ConstantDescs.CD_Object, "<init>", VOID);
                code.invokedynamic(java.lang.constant.DynamicCallSiteDesc.of(
                        metafactory,
                        "run",
                        MethodTypeDesc.of(runnable),
                        VOID,
                        MethodHandleDesc.ofMethod(DirectMethodHandleDesc.Kind.STATIC, MOD, "lambda$new$0", VOID),
                        VOID));
                code.pop();
                code.return_();
            });
            type.withMethodBody("lambda$new$0", VOID, ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC, code -> {
                code.invokestatic(MINECRAFT, "getInstance", GET_INSTANCE);
                code.pop();
                code.return_();
            });
        }));
        assertEquals(Optional.empty(), ForgeOnNeoForgeConstruction.readsMinecraft(jar(classes)));
    }

    /** A class that reads {@code Minecraft} but is not a {@code @Mod} class and is not reached is not named. */
    @Test
    void codeNoConstructionReachesIsNotNamed() throws IOException {
        Map<ClassDesc, byte[]> classes = new LinkedHashMap<>();
        classes.put(MOD, mod(code -> {}));
        classes.put(
                HELPER,
                type(
                        HELPER,
                        null,
                        type -> type.withMethodBody(
                                "later", VOID, ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC, code -> {
                                    code.invokestatic(MINECRAFT, "getInstance", GET_INSTANCE);
                                    code.pop();
                                    code.return_();
                                })));
        assertEquals(Optional.empty(), ForgeOnNeoForgeConstruction.readsMinecraft(jar(classes)));
    }

    private static byte[] mod(Consumer<java.lang.classfile.CodeBuilder> body) {
        return type(MOD, null, type -> {
            annotate(type);
            type.withMethodBody("<init>", VOID, ClassFile.ACC_PUBLIC, code -> {
                code.aload(0);
                code.invokespecial(ConstantDescs.CD_Object, "<init>", VOID);
                body.accept(code);
                code.return_();
            });
        });
    }

    private static void annotate(ClassBuilder type) {
        type.with(RuntimeVisibleAnnotationsAttribute.of(Annotation.of(
                ClassDesc.of("net.minecraftforge.fml.common.Mod"),
                AnnotationElement.of("value", AnnotationValue.ofString("example")))));
    }

    private static byte[] type(ClassDesc name, ClassDesc superclass, Consumer<ClassBuilder> body) {
        return ClassFile.of().build(name, type -> {
            type.withFlags(ClassFile.ACC_PUBLIC);
            type.withSuperclass(superclass != null ? superclass : ConstantDescs.CD_Object);
            body.accept(type);
        });
    }

    private Path jar(Map<ClassDesc, byte[]> classes) throws IOException {
        Path jar = directory.resolve("mod.jar");
        try (OutputStream out = Files.newOutputStream(jar);
                JarOutputStream output = new JarOutputStream(out)) {
            for (Map.Entry<ClassDesc, byte[]> entry : classes.entrySet()) {
                String internal = entry.getKey().descriptorString();
                output.putNextEntry(new JarEntry(internal.substring(1, internal.length() - 1) + ".class"));
                output.write(entry.getValue());
                output.closeEntry();
            }
        }
        return jar;
    }
}
