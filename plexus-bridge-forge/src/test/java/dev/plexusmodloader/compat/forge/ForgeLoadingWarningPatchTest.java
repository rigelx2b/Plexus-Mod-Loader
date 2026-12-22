package dev.plexusmodloader.compat.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.attribute.CodeAttribute;
import java.lang.classfile.instruction.InvokeInstruction;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.jar.JarFile;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Forge on NeoForge (ADR-0051 M2): the host's patch of Forge's {@code ModLoader.addWarning} in the {@code fmlcore} jars
 * of the Forge releases Plexus Mod Loader pins for Minecraft 26.2 and 26.3.
 */
class ForgeLoadingWarningPatchTest {

    @ParameterizedTest
    @ValueSource(strings = {"plexus.forgeEnvironment262", "plexus.forgeEnvironment263"})
    void addWarningTellsTheHostFirstAndNothingElseChanges(String property) throws IOException {
        byte[] original = classFile(fmlcore(property));

        byte[] patched = ForgeLoadingWarningPatch.apply(original);

        ClassModel before = ClassFile.of().parse(original);
        ClassModel after = ClassFile.of().parse(patched);
        InvokeInstruction first = method(after, ForgeLoadingWarningPatch.METHOD)
                .code()
                .orElseThrow()
                .elementStream()
                .filter(InvokeInstruction.class::isInstance)
                .map(InvokeInstruction.class::cast)
                .findFirst()
                .orElseThrow();
        assertEquals(ForgeLoadingWarningPatch.HOOKS, first.owner().asInternalName());
        assertEquals(ForgeLoadingWarningPatch.HOOK, first.name().stringValue());
        assertEquals(ForgeLoadingWarningPatch.DESCRIPTOR, first.type().stringValue());
        assertEquals(before.methods().size(), after.methods().size());
        for (int i = 0; i < before.methods().size(); i++) {
            String name = before.methods().get(i).methodName().stringValue();
            int added = name.equals(ForgeLoadingWarningPatch.METHOD) ? 4 : 0;
            assertEquals(
                    codeLength(before.methods().get(i)) + added,
                    codeLength(after.methods().get(i)),
                    name);
        }
    }

    private static MethodModel method(ClassModel model, String name) {
        return model.methods().stream()
                .filter(method -> method.methodName().equalsString(name))
                .findFirst()
                .orElseThrow();
    }

    private static int codeLength(MethodModel method) {
        return method.findAttribute(Attributes.code())
                .map(CodeAttribute::codeLength)
                .orElse(0);
    }

    private static byte[] classFile(Path fmlcore) throws IOException {
        try (JarFile jar = new JarFile(fmlcore.toFile());
                InputStream input = jar.getInputStream(jar.getJarEntry(ForgeLoadingWarningPatch.CLASS_FILE))) {
            return input.readAllBytes();
        }
    }

    private static Path fmlcore(String property) {
        String jars = System.getProperty(property);
        assertNotNull(jars, "the build names Forge's fmlcore jar in " + property);
        return Arrays.stream(jars.split(File.pathSeparator))
                .map(Path::of)
                .filter(jar -> jar.getFileName().toString().startsWith("fmlcore-"))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No fmlcore-* in " + jars));
    }
}
