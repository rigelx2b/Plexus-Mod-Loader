package dev.plexusmodloader.runtime.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.attribute.InnerClassInfo;
import java.lang.classfile.attribute.InnerClassesAttribute;
import java.lang.classfile.attribute.NestMembersAttribute;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class NestedLibraryUseTest {

    @TempDir
    Path dir;

    /** A class that extends {@code superclass} (internal name), or {@code Object} when it is null. */
    private static byte[] type(String name, String superclass) {
        return ClassFile.of().build(ClassDesc.ofInternalName(name), cb -> {
            if (superclass != null) {
                cb.withSuperclass(ClassDesc.ofInternalName(superclass));
            }
        });
    }

    /** A class with a static field of each type in {@code fieldTypes} (internal names). */
    private static byte[] withFields(String name, String... fieldTypes) {
        return ClassFile.of().build(ClassDesc.ofInternalName(name), cb -> {
            for (int i = 0; i < fieldTypes.length; i++) {
                cb.withField("f" + i, ClassDesc.ofDescriptor("L" + fieldTypes[i] + ";"), ClassFile.ACC_STATIC);
            }
            // Fields alone put no class entry in the pool; a superclass does, as a call or a new would.
            if (fieldTypes.length > 0) {
                cb.withInterfaceSymbols(List.of(fieldTypes).stream()
                        .map(ClassDesc::ofInternalName)
                        .toList());
            }
        });
    }

    private Path jar(String name, Map<String, byte[]> classes) throws IOException {
        Path jar = dir.resolve(name);
        try (OutputStream out = Files.newOutputStream(jar);
                JarOutputStream jarOut = new JarOutputStream(out)) {
            for (Map.Entry<String, byte[]> entry : classes.entrySet()) {
                jarOut.putNextEntry(new JarEntry(entry.getKey() + ".class"));
                jarOut.write(entry.getValue());
                jarOut.closeEntry();
            }
        }
        return jar;
    }

    private Path library() throws IOException {
        Map<String, byte[]> classes = new LinkedHashMap<>();
        classes.put("lib/Gui", type("lib/Gui", null));
        classes.put("lib/Other", type("lib/Other", null));
        return jar("lib.jar", classes);
    }

    @Test
    void aClassTheEntrypointReachesThroughTheModsOwnClassesIsUsed() throws IOException {
        // Engination 2.1.3: its init entrypoint names ItemBoxGuiDescription, which extends LibGui's class.
        Map<String, byte[]> classes = new LinkedHashMap<>();
        classes.put("mod/Main", withFields("mod/Main", "mod/Screen"));
        classes.put("mod/Screen", type("mod/Screen", "lib/Gui"));
        classes.put("mod/Unused", type("mod/Unused", "lib/Other"));
        Path mod = jar("mod.jar", classes);
        Path lib = library();

        Map<Path, Set<String>> used =
                new NestedLibraryUse().usedClasses(mod, List.of("mod.Main"), List.of(lib), List.of());

        assertEquals(Map.of(lib, Set.of("lib.Gui")), used, "mod.Unused is not reached from the entrypoint");
    }

    @Test
    void anEntrypointThatNamesAMemberStartsAtItsClass() throws IOException {
        Path mod = jar("mod.jar", Map.of("mod/Main", withFields("mod/Main", "lib/Gui")));
        Path lib = library();

        assertEquals(
                Map.of(lib, Set.of("lib.Gui")),
                new NestedLibraryUse().usedClasses(mod, List.of("mod.Main::init"), List.of(lib), List.of()));
    }

    @Test
    void classesALoadedJarOrTheModItselfHoldsAreNotMissing() throws IOException {
        Map<String, byte[]> classes = new LinkedHashMap<>();
        classes.put("mod/Main", withFields("mod/Main", "lib/Gui", "lib/Other"));
        // The mod carries its own copy of lib/Other.
        classes.put("lib/Other", type("lib/Other", null));
        Path mod = jar("mod.jar", classes);
        Path lib = library();
        Path copy = jar("copy.jar", Map.of("lib/Gui", type("lib/Gui", null)));

        assertEquals(
                Map.of(), new NestedLibraryUse().usedClasses(mod, List.of("mod.Main"), List.of(lib), List.of(copy)));
    }

    @Test
    void anEntrypointThatIsNotAClassOfTheModUsesNothing() throws IOException {
        Path mod = jar("mod.jar", Map.of("mod/Main", withFields("mod/Main", "lib/Gui")));
        Path lib = library();

        assertEquals(
                Map.of(), new NestedLibraryUse().usedClasses(mod, List.of("other.Adapter"), List.of(lib), List.of()));
    }

    /**
     * On a dedicated server, as {@link ModLinkVerifier#otherSideClass} says: the game's client classes, in client
     * packages or, before 26.1, with obfuscated names that have no package ({@code enn}).
     */
    private static final NestedLibraryUse ON_A_SERVER =
            new NestedLibraryUse(name -> name.startsWith("net/minecraft/client/") || name.indexOf('/') < 0);

    /**
     * Scattered Shards 1.3.0's way: {@code use(Minecraft)} opens a screen whose class is nested in a GUI class of the
     * mod, and calls a private lambda that makes another class. {@code run(int, int[])} makes the screen too when
     * {@code serverMethod}. The mod's GUI classes extend LibGui's.
     */
    private Path modWithClientMethod(boolean serverMethod) throws IOException {
        return modWithClientMethod(serverMethod, false);
    }

    /**
     * As {@link #modWithClientMethod(boolean)}; with {@code nestedHelper}, the private method is a plain helper (not
     * synthetic) of a class with a nestmate, which may call it too.
     */
    private Path modWithClientMethod(boolean serverMethod, boolean nestedHelper) throws IOException {
        ClassDesc main = ClassDesc.ofInternalName("mod/Main");
        ClassDesc screen = ClassDesc.ofInternalName("mod/Gui$Screen");
        ClassDesc other = ClassDesc.ofInternalName("mod/Other");
        MethodTypeDesc none = MethodTypeDesc.of(ConstantDescs.CD_void);
        byte[] mainBytes = ClassFile.of(ClassFile.StackMapsOption.DROP_STACK_MAPS)
                .build(main, cb -> {
                    cb.withMethodBody(
                            "use",
                            MethodTypeDesc.of(
                                    ConstantDescs.CD_void, ClassDesc.ofInternalName("net/minecraft/client/Minecraft")),
                            ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC,
                            code -> code.new_(screen)
                                    .pop()
                                    .invokestatic(main, "lambda$use$0", none)
                                    .return_());
                    cb.withMethodBody(
                            "lambda$use$0",
                            none,
                            ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC | (nestedHelper ? 0 : ClassFile.ACC_SYNTHETIC),
                            code -> code.new_(other).pop().return_());
                    if (serverMethod) {
                        cb.withMethodBody(
                                "run",
                                // A primitive parameter is not a class: Engination's server code takes ints.
                                MethodTypeDesc.of(
                                        ConstantDescs.CD_void, ConstantDescs.CD_int, ConstantDescs.CD_int.arrayType()),
                                ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC,
                                code -> code.new_(screen).pop().return_());
                    }
                    if (nestedHelper) {
                        cb.with(NestMembersAttribute.ofSymbols(ClassDesc.ofInternalName("mod/Main$Helper")));
                    }
                    cb.with(InnerClassesAttribute.of(InnerClassInfo.of(
                            screen,
                            Optional.of(ClassDesc.ofInternalName("mod/Gui")),
                            Optional.of("Screen"),
                            ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC)));
                });
        Map<String, byte[]> classes = new LinkedHashMap<>();
        classes.put("mod/Main", mainBytes);
        classes.put("mod/Gui", type("mod/Gui", "lib/Gui"));
        classes.put("mod/Gui$Screen", type("mod/Gui$Screen", null));
        classes.put("mod/Other", type("mod/Other", "lib/Other"));
        return jar("mod.jar", classes);
    }

    /**
     * Scattered Shards 1.3.0 on a dedicated server: every path from its init entrypoint to its nested LibGui 8.0.1 runs
     * through a method that takes a client class (ShardTablet's {@code lambda$use$0(Minecraft, ...)}) or a private lambda
     * only such methods call ({@code registerClient}'s, which call the client_init class). LibGui is not loaded there
     * (it requires Fabric API's client rendering module), and the mod starts: it loaded with 124 before 146
     * (corpusQuilt and corpusQuiltServer 1.20.1, 2026-12-10, baseline 99f6c65e).
     */
    @Test
    void codeOnlyClientMethodsReachIsNotUsedOnAServer() throws IOException {
        Path mod = modWithClientMethod(false);
        Path lib = library();

        assertEquals(Map.of(), ON_A_SERVER.usedClasses(mod, List.of("mod.Main"), List.of(lib), List.of()));
    }

    @Test
    void codeOnlyClientMethodsReachIsUsedOnTheClient() throws IOException {
        Path mod = modWithClientMethod(false);
        Path lib = library();

        assertEquals(
                Map.of(lib, Set.of("lib.Gui", "lib.Other")),
                new NestedLibraryUse().usedClasses(mod, List.of("mod.Main"), List.of(lib), List.of()));
    }

    /** Engination 2.1.3's way: its init entrypoint reaches LibGui from code a server runs, so it stays blocked. */
    @Test
    void codeAServerMethodReachesIsStillUsedOnAServer() throws IOException {
        Path mod = modWithClientMethod(true);
        Path lib = library();

        assertEquals(
                Map.of(lib, Set.of("lib.Gui")),
                ON_A_SERVER.usedClasses(mod, List.of("mod.Main"), List.of(lib), List.of()));
    }

    /** A nestmate could call the private helper from code a server runs, so what the helper reaches still counts. */
    @Test
    void aPrivateHelperANestmateMayCallStillCountsOnAServer() throws IOException {
        Path mod = modWithClientMethod(false, true);
        Path lib = library();

        assertEquals(
                Map.of(lib, Set.of("lib.Other")),
                ON_A_SERVER.usedClasses(mod, List.of("mod.Main"), List.of(lib), List.of()));
    }
}
