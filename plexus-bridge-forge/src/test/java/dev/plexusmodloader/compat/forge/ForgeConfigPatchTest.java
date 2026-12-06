package dev.plexusmodloader.compat.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import java.util.List;
import java.util.Map;
import java.util.jar.JarFile;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Forge on NeoForge, F-N6: the host's patch of Forge's config classes ({@code IConfigEvent}, {@code
 * ConfigFileTypeHandler}) in the {@code fmlcore} jars, and of {@code FMLConfig.defaultConfigPath()} in the {@code
 * fmlloader} jars (ADR-0051 60), of the Forge releases Plexus Mod Loader pins for Minecraft 26.2 and
 * 26.3 ({@code plexus.forgeEnvironment262}, {@code plexus.forgeEnvironment263}).
 */
class ForgeConfigPatchTest {

    @ParameterizedTest
    @ValueSource(strings = {"plexus.forgeEnvironment262", "plexus.forgeEnvironment263"})
    void eachLaunchStateCallGoesToTheHostAndNothingElseChanges(String property) throws IOException {
        List<Path> libraries = libraries(property);
        Map<ForgeConfigPatch.Redirect, Integer> calls = ForgeConfigPatch.calls(libraries);
        assertEquals(ForgeConfigPatch.REDIRECTS.size(), calls.size());
        calls.forEach((redirect, count) -> assertEquals(1, count, redirect::classFile));
        for (ForgeConfigPatch.Redirect redirect : ForgeConfigPatch.REDIRECTS) {
            byte[] original = classFile(library(libraries, redirect.library()), redirect.classFile());

            byte[] patched = ForgeConfigPatch.apply(original, redirect);

            assertEquals(0, ForgeConfigPatch.calls(patched, redirect));
            ClassModel before = ClassFile.of().parse(original);
            ClassModel after = ClassFile.of().parse(patched);
            long hooks = after.methods().stream()
                    .flatMap(method -> method.code().stream())
                    .flatMap(code -> code.elementStream())
                    .filter(element -> element instanceof InvokeInstruction invoke
                            && invoke.owner().asInternalName().equals(ForgeConfigPatch.HOOKS)
                            && invoke.name().equalsString(redirect.hook())
                            && invoke.type().equalsString(redirect.hookDescriptor()))
                    .count();
            assertEquals(1, hooks, redirect::classFile);
            assertEquals(before.methods().size(), after.methods().size());
            for (int i = 0; i < before.methods().size(); i++) {
                int index = i;
                assertEquals(
                        codeLength(before.methods().get(i)),
                        codeLength(after.methods().get(i)),
                        () -> redirect.classFile() + " "
                                + before.methods().get(index).methodName().stringValue());
            }
            IllegalStateException refused =
                    assertThrows(IllegalStateException.class, () -> ForgeConfigPatch.apply(patched, redirect));
            assertTrue(refused.getMessage().contains("0 call(s)"), refused::getMessage);
        }
    }

    private static int codeLength(MethodModel method) {
        return method.findAttribute(Attributes.code())
                .map(CodeAttribute::codeLength)
                .orElse(0);
    }

    private static byte[] classFile(Path fmlcore, String name) throws IOException {
        try (JarFile jar = new JarFile(fmlcore.toFile());
                InputStream input = jar.getInputStream(jar.getJarEntry(name))) {
            return input.readAllBytes();
        }
    }

    private static List<Path> libraries(String property) {
        String jars = System.getProperty(property);
        assertNotNull(jars, "the build names Forge's fmlloader and fmlcore jars in " + property);
        return Arrays.stream(jars.split(File.pathSeparator)).map(Path::of).toList();
    }

    private static Path library(List<Path> libraries, String prefix) {
        return libraries.stream()
                .filter(jar -> jar.getFileName().toString().startsWith(prefix))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No " + prefix + "* in " + libraries));
    }
}
