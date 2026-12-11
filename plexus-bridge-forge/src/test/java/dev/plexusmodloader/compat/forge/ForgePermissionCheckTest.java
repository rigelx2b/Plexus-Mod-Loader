package dev.plexusmodloader.compat.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.classfile.ClassFile;
import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Forge on NeoForge (ADR-0051 43): which members answering Forge's permission API with NeoForge's needs. */
class ForgePermissionCheckTest {

    @TempDir
    Path directory;

    /** Jars with every member the host uses, as javap shows them in Forge 62 to 66 and NeoForge 26.1 to 26.3. */
    @Test
    void jarsWithEveryMemberFit() throws IOException {
        Path forge = jar("forge.jar", ForgePermissionCheck.FORGE_MEMBERS);
        Path neoForge = jar("neoforge.jar", ForgePermissionCheck.NEOFORGE_MEMBERS);
        assertEquals(List.of(), ForgePermissionCheck.missing(forge, neoForge));
    }

    /** A member another release lacks is named, with its class and descriptor; a class that is not there by its name. */
    @Test
    void missingMembersAndClassesAreNamed() throws IOException {
        List<String> forgeMembers = ForgePermissionCheck.FORGE_MEMBERS.stream()
                .filter(member -> !member.contains(" getDescription "))
                .toList();
        Path forge = jar("forge.jar", forgeMembers);
        List<String> neoForgeMembers = ForgePermissionCheck.NEOFORGE_MEMBERS.stream()
                .filter(member -> !member.contains("PermissionTypes "))
                .toList();
        Path neoForge = jar("neoforge.jar", neoForgeMembers);
        assertEquals(
                List.of(
                        "net.minecraftforge.server.permission.nodes.PermissionNode.getDescription()"
                                + "Lnet/minecraft/network/chat/Component;",
                        "net.neoforged.neoforge.server.permission.nodes.PermissionTypes"),
                ForgePermissionCheck.missing(forge, neoForge));
    }

    /** The classes Forge mods may name are those of Forge's own members, not its handler choice. */
    @Test
    void theAllowedClassesAreNotTheHandlerChoice() {
        assertTrue(ForgePermissionCheck.FORGE_CLASSES.stream()
                .noneMatch(name -> name.contains("$Handler") || name.contains("/handler/")));
        assertEquals(9, ForgePermissionCheck.FORGE_CLASSES.size());
    }

    /** A jar with one class per owner in {@code members}, each with those of its fields and methods. */
    private Path jar(String name, List<String> members) throws IOException {
        Map<String, List<String[]>> byOwner = new LinkedHashMap<>();
        for (String member : members) {
            String[] parts = member.split(" ");
            byOwner.computeIfAbsent(parts[0], owner -> new ArrayList<>()).add(parts);
        }
        Path jar = directory.resolve(name);
        try (OutputStream out = Files.newOutputStream(jar);
                JarOutputStream output = new JarOutputStream(out)) {
            for (Map.Entry<String, List<String[]>> owner : byOwner.entrySet()) {
                byte[] bytes = ClassFile.of().build(ClassDesc.ofInternalName(owner.getKey()), type -> {
                    for (String[] parts : owner.getValue()) {
                        if (parts[2].startsWith("(")) {
                            type.withMethodBody(
                                    parts[1],
                                    MethodTypeDesc.ofDescriptor(parts[2]),
                                    ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC,
                                    code -> code.aconst_null().athrow());
                        } else {
                            type.withField(
                                    parts[1],
                                    ClassDesc.ofDescriptor(parts[2]),
                                    ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC);
                        }
                    }
                });
                output.putNextEntry(new JarEntry(owner.getKey() + ".class"));
                output.write(bytes);
                output.closeEntry();
            }
        }
        return jar;
    }
}
