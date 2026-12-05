package dev.plexusmodloader.runtime.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.classfile.ClassFile;
import java.lang.constant.ClassDesc;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
}
