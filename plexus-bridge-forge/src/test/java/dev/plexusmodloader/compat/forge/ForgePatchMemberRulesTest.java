package dev.plexusmodloader.compat.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.plexusmodloader.compat.bridge.ForgePatchMembers;
import dev.plexusmodloader.internal.transform.MethodTarget;
import dev.plexusmodloader.internal.transform.RedirectCall;
import dev.plexusmodloader.internal.transform.TransformRuleDefinition;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.classfile.ClassFile;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** ADR-0051 50: the Forge patch member table's call sites in a Forge mod, and the rules that rewrite them. */
class ForgePatchMemberRulesTest {

    private static final ClassDesc REGISTRY = ClassDesc.of("net.minecraft.core.MappedRegistry");

    @TempDir
    Path directory;

    /**
     * As TerraBlender's {@code InitializationHandler$1.create}: each method that calls {@code MappedRegistry.unfreeze()}
     * is one call site, however many calls it has; a call of another member, or through {@code invokespecial}, is not.
     */
    @Test
    void eachMethodCallingATableMemberIsOneCallSite() throws IOException {
        Path jar = jar(ClassFile.of(ClassFile.StackMapsOption.DROP_STACK_MAPS)
                .build(ClassDesc.of("com.example.Handler"), type -> {
                    type.withMethodBody(
                            "create",
                            MethodTypeDesc.of(ConstantDescs.CD_void, REGISTRY),
                            ClassFile.ACC_STATIC,
                            code -> {
                                code.aload(0);
                                code.invokevirtual(REGISTRY, "unfreeze", MethodTypeDesc.of(ConstantDescs.CD_void));
                                code.aload(0);
                                code.invokevirtual(REGISTRY, "unfreeze", MethodTypeDesc.of(ConstantDescs.CD_void));
                                code.return_();
                            });
                    type.withMethodBody(
                            "other", MethodTypeDesc.of(ConstantDescs.CD_void, REGISTRY), ClassFile.ACC_STATIC, code -> {
                                code.aload(0);
                                code.iconst_1();
                                code.invokevirtual(
                                        REGISTRY,
                                        "unfreeze",
                                        MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_boolean));
                                code.return_();
                            });
                }));
        List<ForgePatchMembers.CallSite> sites = ForgePatchMemberRules.callSites(List.of(jar));
        assertEquals(1, sites.size());
        assertEquals("com/example/Handler", sites.getFirst().className());
        assertEquals("create", sites.getFirst().methodName());

        List<TransformRuleDefinition> rules =
                ForgePatchMemberRules.rules("26.2", "dev/plexusmodloader/game/layer/v26_2", sites);
        assertEquals(1, rules.size());
        TransformRuleDefinition rule = rules.getFirst();
        assertEquals("plexus:forge_patch_member/1/unfreeze", rule.ruleId());
        assertEquals(
                new MethodTarget("com/example/Handler", "create", "(Lnet/minecraft/core/MappedRegistry;)V"),
                rule.target());
        assertEquals(
                new RedirectCall(
                        new MethodTarget("net/minecraft/core/MappedRegistry", "unfreeze", "()V"),
                        RedirectCall.ALL,
                        "dev/plexusmodloader/game/layer/v26_2/ForgePatchMemberHooks",
                        "unfreeze"),
                rule.action());
    }

    /**
     * ADR-0051 138, as Forge's own {@code ChunkEvent.getLevel()}: a default method of an interface that calls {@code
     * ChunkAccess.getWorldForge()} is a call site, rewritten to the hook of the same name.
     */
    @Test
    void forgesChunkEventLevelIsACallSite() throws IOException {
        ClassDesc chunk = ClassDesc.of("net.minecraft.world.level.chunk.ChunkAccess");
        ClassDesc levelAccessor = ClassDesc.of("net.minecraft.world.level.LevelAccessor");
        ClassDesc event = ClassDesc.of("com.example.Handler");
        Path jar = jar(ClassFile.of(ClassFile.StackMapsOption.DROP_STACK_MAPS).build(event, type -> {
            type.withFlags(ClassFile.ACC_PUBLIC | ClassFile.ACC_INTERFACE | ClassFile.ACC_ABSTRACT);
            type.withMethod(
                    "getChunk", MethodTypeDesc.of(chunk), ClassFile.ACC_PUBLIC | ClassFile.ACC_ABSTRACT, method -> {});
            type.withMethodBody("getLevel", MethodTypeDesc.of(levelAccessor), ClassFile.ACC_PUBLIC, code -> {
                code.aload(0);
                code.invokeinterface(event, "getChunk", MethodTypeDesc.of(chunk));
                code.invokevirtual(chunk, "getWorldForge", MethodTypeDesc.of(levelAccessor));
                code.areturn();
            });
        }));
        List<ForgePatchMembers.CallSite> sites = ForgePatchMemberRules.callSites(List.of(jar));
        assertEquals(1, sites.size());
        assertEquals("getLevel", sites.getFirst().methodName());

        TransformRuleDefinition rule = ForgePatchMemberRules.rules(
                        "26.2", "dev/plexusmodloader/game/layer/v26_2", sites)
                .getFirst();
        assertEquals("plexus:forge_patch_member/1/getworldforge", rule.ruleId());
        assertEquals(
                new RedirectCall(
                        new MethodTarget(
                                "net/minecraft/world/level/chunk/ChunkAccess",
                                "getWorldForge",
                                "()Lnet/minecraft/world/level/LevelAccessor;"),
                        RedirectCall.ALL,
                        "dev/plexusmodloader/game/layer/v26_2/ForgePatchMemberHooks",
                        "getWorldForge"),
                rule.action());
    }

    private Path jar(byte[] handler) throws IOException {
        Path path = directory.resolve("forge-mod.jar");
        try (OutputStream file = Files.newOutputStream(path);
                JarOutputStream jar = new JarOutputStream(file)) {
            jar.putNextEntry(new JarEntry("com/example/Handler.class"));
            jar.write(handler);
            jar.closeEntry();
        }
        return path;
    }
}
