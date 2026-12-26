package dev.plexusmodloader.compat.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.Instruction;
import java.lang.classfile.MethodModel;
import java.lang.classfile.Opcode;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.jar.JarFile;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Forge on NeoForge (ADR-0051 77): the host's patch of Forge's {@code RegisterEvent.getForgeRegistry()} in the {@code
 * universal} jars of the Forge releases Plexus Mod Loader pins for Minecraft 26.2 and 26.3 ({@code plexus.forgeEventJars}).
 */
class ForgeRegisterEventPatchTest {

    @ParameterizedTest
    @ValueSource(strings = {"26.2", "26.3"})
    void theGetterAsksTheHostByKeyAndTheRestStays(String minecraft) throws IOException {
        byte[] original = registerEvent(minecraft);
        ClassModel before = ClassFile.of().parse(original);
        ClassModel after = ClassFile.of().parse(ForgeRegisterEventPatch.apply(original));

        assertEquals(before.methods().size(), after.methods().size());
        for (int i = 0; i < before.methods().size(); i++) {
            MethodModel method = after.methods().get(i);
            if (method.methodName().equalsString("getForgeRegistry")) {
                List<Instruction> code = instructions(method);
                assertEquals(
                        List.of(Opcode.ALOAD_0, Opcode.GETFIELD, Opcode.INVOKESTATIC, Opcode.CHECKCAST, Opcode.ARETURN),
                        code.stream().map(Instruction::opcode).toList());
                assertEquals(
                        "registryKey", ((FieldInstruction) code.get(1)).name().stringValue());
                InvokeInstruction hook = (InvokeInstruction) code.get(2);
                assertEquals(ForgeRegistryObjectPatch.HOOKS, hook.owner().asInternalName());
                assertEquals(ForgeRegisterEventPatch.HOOK, hook.name().stringValue());
            } else {
                assertEquals(
                        instructions(before.methods().get(i)).stream()
                                .map(Instruction::opcode)
                                .toList(),
                        instructions(method).stream().map(Instruction::opcode).toList(),
                        method.methodName().stringValue());
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"26.2"})
    void aPatchedClassIsRefused(String minecraft) throws IOException {
        byte[] patched = ForgeRegisterEventPatch.apply(registerEvent(minecraft));
        IllegalStateException refused =
                assertThrows(IllegalStateException.class, () -> ForgeRegisterEventPatch.apply(patched));
        assertTrue(refused.getMessage().contains("0 time(s)"), refused::getMessage);
    }

    private static List<Instruction> instructions(MethodModel method) {
        return method.code().stream()
                .flatMap(code -> code.elementStream())
                .filter(Instruction.class::isInstance)
                .map(Instruction.class::cast)
                .toList();
    }

    private static byte[] registerEvent(String minecraft) throws IOException {
        String jars = System.getProperty("plexus.forgeEventJars");
        String prefix = "forge-" + minecraft + "-";
        Path forge = Arrays.stream(jars.split(File.pathSeparator))
                .map(Path::of)
                .filter(jar -> jar.getFileName().toString().startsWith(prefix))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No " + prefix + "* in " + jars));
        try (JarFile jar = new JarFile(forge.toFile());
                InputStream input = jar.getInputStream(jar.getJarEntry(ForgeRegisterEventPatch.CLASS_FILE))) {
            return input.readAllBytes();
        }
    }
}
