package dev.plexusmodloader.compat.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.classfile.ClassBuilder;
import java.lang.classfile.ClassFile;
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
import java.util.function.Consumer;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * ADR-0051 decision 35: a mod jar's copies of classes in packages the host's loader jars define, as Forge Config API
 * Port carries NeoForge's config API.
 */
class HostClassCopiesTest {

    private static final String SPEC = "net/neoforged/neoforge/common/ModConfigSpec";

    @TempDir
    Path directory;

    @Test
    void aCopyWithTheHostsMembersMatches() throws IOException {
        Path host = jar("host.jar", Map.of(SPEC, spec(builder -> {})));
        // The copy may differ in what only it uses: a private method.
        Path mod = jar(
                "mod.jar",
                Map.of(
                        SPEC,
                        spec(builder -> builder.withMethod(
                                "copyOnly",
                                MethodTypeDesc.of(ConstantDescs.CD_void),
                                ClassFile.ACC_PRIVATE,
                                method -> method.withCode(code -> code.return_()))),
                        "fuzs/forgeconfigapiport/Adapter",
                        type("fuzs/forgeconfigapiport/Adapter", builder -> {})));
        Set<String> packages = HostClassCopies.packages(List.of(host));

        HostClassCopies copies = HostClassCopies.of(mod, packages, read(host));

        assertEquals(List.of(), copies.mismatches());
        assertEquals(Set.of("net/neoforged/neoforge/common"), copies.hiddenPackages());
        assertEquals(Set.of("net/neoforged/neoforge/common"), HostClassCopies.copiedPackages(mod, packages));
    }

    @Test
    void aCopyWithMoreThanTheHostsDoesNotMatch() throws IOException {
        Path host = jar("host.jar", Map.of(SPEC, spec(builder -> {})));
        Path mod = jar(
                "mod.jar",
                Map.of(
                        SPEC,
                        spec(builder -> builder.withMethod(
                                "build",
                                MethodTypeDesc.of(ConstantDescs.CD_void),
                                ClassFile.ACC_PUBLIC,
                                method -> method.withCode(code -> code.return_()))),
                        "net/neoforged/neoforge/common/Extra",
                        type("net/neoforged/neoforge/common/Extra", builder -> {})));

        HostClassCopies copies = HostClassCopies.of(mod, HostClassCopies.packages(List.of(host)), read(host));

        assertEquals(
                List.of("net/neoforged/neoforge/common/Extra (the host has no such class)", SPEC + " (build()V)"),
                copies.mismatches());
    }

    @Test
    void aJarWithoutTheHostsPackagesHasNoCopies() throws IOException {
        Path host = jar("host.jar", Map.of(SPEC, spec(builder -> {})));
        Path mod = jar("mod.jar", Map.of("com/example/Mod", type("com/example/Mod", builder -> {})));
        Set<String> packages = HostClassCopies.packages(List.of(host));

        assertEquals(List.of(), HostClassCopies.of(mod, packages, read(host)).mismatches());
        assertEquals(Set.of(), HostClassCopies.copiedPackages(mod, packages));
    }

    @Test
    void onlyEntriesDirectlyInAPackageAreInIt() {
        Set<String> packages = Set.of("net/neoforged/neoforge/common");
        assertTrue(HostClassCopies.inPackages(SPEC + ".class", packages));
        assertFalse(HostClassCopies.inPackages("net/neoforged/neoforge/common/sub/Other.class", packages));
        assertFalse(HostClassCopies.inPackages("net/neoforged/neoforge/Other.class", packages));
        assertFalse(HostClassCopies.inPackages("Top.class", packages));
    }

    private static byte[] spec(Consumer<ClassBuilder> more) {
        return type(SPEC, builder -> {
            builder.withField("BUILDER", ClassDesc.ofInternalName(SPEC), ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC);
            builder.withField("cache", ConstantDescs.CD_Object, ClassFile.ACC_PRIVATE);
            builder.withMethod(
                    "get",
                    MethodTypeDesc.of(ConstantDescs.CD_Object),
                    ClassFile.ACC_PUBLIC,
                    method -> method.withCode(code -> code.aconst_null().areturn()));
            more.accept(builder);
        });
    }

    private static byte[] type(String name, Consumer<ClassBuilder> members) {
        return ClassFile.of().build(ClassDesc.ofInternalName(name), builder -> {
            builder.withFlags(ClassFile.ACC_PUBLIC);
            members.accept(builder);
        });
    }

    private Path jar(String name, Map<String, byte[]> classes) throws IOException {
        Path jar = Files.createTempDirectory(directory, "jar").resolve(name);
        try (OutputStream out = Files.newOutputStream(jar);
                JarOutputStream output = new JarOutputStream(out)) {
            for (Map.Entry<String, byte[]> entry : new LinkedHashMap<>(classes).entrySet()) {
                output.putNextEntry(new JarEntry(entry.getKey() + ".class"));
                output.write(entry.getValue());
                output.closeEntry();
            }
        }
        return jar;
    }

    private static java.util.function.Function<String, Optional<byte[]>> read(Path jar) {
        return internal -> {
            try (java.util.jar.JarFile file = new java.util.jar.JarFile(jar.toFile())) {
                JarEntry entry = file.getJarEntry(internal + ".class");
                return entry == null
                        ? Optional.empty()
                        : Optional.of(file.getInputStream(entry).readAllBytes());
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        };
    }
}
