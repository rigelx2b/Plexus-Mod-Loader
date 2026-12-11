package dev.plexusmodloader.compat.forge;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.instruction.InvokeInstruction;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.jar.JarFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Forge on NeoForge, ADR-0051 57: the host's patch of Forge's {@code DataPackRegistryEvent.NewRegistry} in the {@code
 * universal} jars of the Forge releases Plexus Mod Loader pins for Minecraft 26.1 to 26.3 ({@code plexus.forgeEventJars}).
 */
class ForgeDataPackRegistryPatchTest {

    @ParameterizedTest
    @ValueSource(strings = {"26.1", "26.1.1", "26.1.2", "26.2", "26.3"})
    void bothMethodsCallOnlyTheHostAndTheRestStays(String minecraft) throws IOException {
        byte[] original = dataPackEvent(minecraft);
        assertTrue(ForgeDataPackRegistryPatch.fits(original));

        byte[] patched = ForgeDataPackRegistryPatch.apply(original);

        ClassModel before = ClassFile.of().parse(original);
        ClassModel after = ClassFile.of().parse(patched);
        assertEquals(names(before), names(after));
        for (MethodModel method : after.methods()) {
            List<String> calls = calls(method);
            if (method.methodName().equalsString(ForgeDataPackRegistryPatch.NAME)) {
                assertEquals(
                        List.of(ForgeRegistryObjectPatch.HOOKS + ".dataPackRegistry"
                                + "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)V"),
                        calls,
                        method.methodType().stringValue());
            } else {
                MethodModel same = before.methods().stream()
                        .filter(other -> other.methodName().equals(method.methodName())
                                && other.methodType().equals(method.methodType()))
                        .findFirst()
                        .orElseThrow();
                assertEquals(calls(same), calls);
            }
        }
        // The patched class still has the two methods, so the pre-launch check reads it the same way.
        assertTrue(ForgeDataPackRegistryPatch.fits(patched));
    }

    /** A class of another shape is left as it is. */
    @Test
    void anotherClassIsLeftAsItIs() throws IOException {
        byte[] other;
        try (JarFile jar = new JarFile(forgeJar("26.2").toFile());
                InputStream input = jar.getInputStream(jar.getJarEntry(ForgeRegistriesPatch.CLASS_FILE))) {
            other = input.readAllBytes();
        }
        assertTrue(!ForgeDataPackRegistryPatch.fits(other));
        assertArrayEquals(other, ForgeDataPackRegistryPatch.apply(other));
    }

    private static List<String> names(ClassModel model) {
        return model.methods().stream()
                .map(method ->
                        method.methodName().stringValue() + method.methodType().stringValue())
                .toList();
    }

    private static List<String> calls(MethodModel method) {
        return method.findAttribute(Attributes.code())
                .map(code -> code.elementList().stream()
                        .filter(InvokeInstruction.class::isInstance)
                        .map(InvokeInstruction.class::cast)
                        .map(call -> call.owner().asInternalName() + "."
                                + call.name().stringValue() + call.type().stringValue())
                        .toList())
                .orElse(List.of());
    }

    private static byte[] dataPackEvent(String minecraft) throws IOException {
        try (JarFile jar = new JarFile(forgeJar(minecraft).toFile());
                InputStream input = jar.getInputStream(jar.getJarEntry(ForgeDataPackRegistryPatch.CLASS_FILE))) {
            return input.readAllBytes();
        }
    }

    private static Path forgeJar(String minecraft) {
        String jars = System.getProperty("plexus.forgeEventJars");
        String prefix = "forge-" + minecraft + "-";
        return Arrays.stream(jars.split(File.pathSeparator))
                .map(Path::of)
                .filter(jar -> jar.getFileName().toString().startsWith(prefix))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No " + prefix + "* in " + jars));
    }
}
