package dev.plexusmodloader.compat.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.plexusmodloader.internal.transform.TransformRuleDefinition;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/** ADR-0051 84: the order of the entity capability rules, and the Forge mods' calls the adapter answers. */
class ForgeEntityCapabilityRulesTest {

    @Test
    void savingAndLoadingAreOrderedAfterPlexusOwnRulesOnTheSameMethods() {
        Map<String, List<String>> after = ForgeEntityCapabilityRules.rules("26.2").stream()
                .collect(Collectors.toMap(TransformRuleDefinition::ruleId, rule -> List.copyOf(rule.after())));
        assertEquals(List.of("plexus:entity_data_save"), after.get("plexus:forge_entity_capabilities_save"));
        assertEquals(List.of("plexus:entity_data_load"), after.get("plexus:forge_entity_capabilities_load"));
        assertEquals(5, after.size());
    }

    @Test
    void aCapabilityCallThroughPlayerGoesToTheAdapter() {
        String called = calls(ForgeFluidRenames.apply(caller("net/minecraft/world/entity/player/Player")));
        assertTrue(
                called.contains("EntityCapabilitiesAdapter.reviveCaps(Lnet/minecraft/world/entity/Entity;)V"), called);
        assertFalse(called.contains("Player.reviveCaps"), called);
    }

    @Test
    void aMethodOfThatNameOnAnotherClassStays() {
        String called = calls(ForgeFluidRenames.apply(caller("com/example/Own")));
        assertEquals("com/example/Own.reviveCaps()V", called);
    }

    private static byte[] caller(String owner) {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, "com/example/Caller", null, "java/lang/Object", null);
        MethodVisitor method = writer.visitMethod(Opcodes.ACC_STATIC, "call", "(L" + owner + ";)V", null, null);
        method.visitCode();
        method.visitVarInsn(Opcodes.ALOAD, 0);
        method.visitMethodInsn(Opcodes.INVOKEVIRTUAL, owner, "reviveCaps", "()V", false);
        method.visitInsn(Opcodes.RETURN);
        method.visitMaxs(1, 1);
        method.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }

    private static String calls(byte[] bytes) {
        StringBuilder calls = new StringBuilder();
        new ClassReader(bytes)
                .accept(
                        new ClassVisitor(Opcodes.ASM9) {
                            @Override
                            public MethodVisitor visitMethod(
                                    int access, String name, String type, String s, String[] e) {
                                return new MethodVisitor(Opcodes.ASM9) {
                                    @Override
                                    public void visitMethodInsn(
                                            int opcode, String owner, String name, String type, boolean isInterface) {
                                        calls.append(owner)
                                                .append('.')
                                                .append(name)
                                                .append(type);
                                    }
                                };
                            }
                        },
                        0);
        return calls.toString();
    }
}
