package dev.polymodloader.compat.fabric;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.polymodloader.api.runtime.GameSide;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;

class EnvironmentStripperTest {

    private static final String CLIENT_CLASS = "com.example.common.ClientOnly";

    @Test
    void aClassForTheClientCannotLoadOnAServer() {
        EnvironmentStripper stripper = new EnvironmentStripper(GameSide.DEDICATED_SERVER, Set.of());

        assertThrows(IllegalStateException.class, () -> stripper.apply(CLIENT_CLASS, clientOnlyClass()));
    }

    @Test
    void aClassOfAModTheHostLoaderRunsIsLeftAlone() {
        // A Forge mod built from code shared with its Fabric build keeps Fabric's annotations; Forge ignores them.
        EnvironmentStripper stripper = new EnvironmentStripper(GameSide.DEDICATED_SERVER, Set.of(CLIENT_CLASS));
        byte[] bytes = clientOnlyClass();

        assertSame(bytes, stripper.apply(CLIENT_CLASS, bytes));
    }

    private static byte[] clientOnlyClass() {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, CLIENT_CLASS.replace('.', '/'), null, "java/lang/Object", null);
        AnnotationVisitor environment = writer.visitAnnotation("Lnet/fabricmc/api/Environment;", true);
        environment.visitEnum("value", "Lnet/fabricmc/api/EnvType;", "CLIENT");
        environment.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }
}
