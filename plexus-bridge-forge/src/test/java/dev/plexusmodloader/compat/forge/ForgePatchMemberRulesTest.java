package dev.plexusmodloader.compat.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.compat.bridge.ForgeClassRenames;
import dev.plexusmodloader.compat.bridge.ForgePatchMembers;
import dev.plexusmodloader.compat.forge.fml.ForgeFluidTypeNamesTest;
import dev.plexusmodloader.internal.transform.MethodTarget;
import dev.plexusmodloader.internal.transform.RedirectCall;
import dev.plexusmodloader.internal.transform.TransformRuleDefinition;
import dev.plexusmodloader.internal.transform.engine.ClassTransformExecutor;
import dev.plexusmodloader.internal.transform.engine.ClassTransformPlanner;
import dev.plexusmodloader.internal.transform.engine.TransformPlan;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.CodeBuilder;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.DirectMethodHandleDesc;
import java.lang.constant.DynamicCallSiteDesc;
import java.lang.constant.MethodHandleDesc;
import java.lang.constant.MethodTypeDesc;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodNode;

/** ADR-0051 50: the Forge patch member table's call sites in a Forge mod, and the rules that rewrite them. */
class ForgePatchMemberRulesTest {

    private static final ClassDesc REGISTRY = ClassDesc.of("net.minecraft.core.MappedRegistry");
    private static final ClassDesc CHUNK = ClassDesc.of("net.minecraft.world.level.chunk.ChunkAccess");
    private static final ClassDesc LEVEL_ACCESSOR = ClassDesc.of("net.minecraft.world.level.LevelAccessor");
    private static final ClassDesc FUNCTION = ClassDesc.of("java.util.function.Function");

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
                        "unfreeze",
                        true),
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
                        "getWorldForge",
                        true),
                rule.action());
    }

    /**
     * ADR-0051 141: a method whose only use of {@code ChunkAccess.getWorldForge()} is a method reference in a lambda
     * ({@code ChunkAccess::getWorldForge}) is a call site, and its rule redirects method references; a {@code
     * super.getWorldForge()} is no call site and is a use the host does not rewrite.
     */
    @Test
    void aMethodReferenceIsACallSiteAndASuperCallIsNotRewritten() throws IOException {
        byte[] handler = ClassFile.of(ClassFile.StackMapsOption.DROP_STACK_MAPS)
                .build(ClassDesc.of("com.example.Handler"), type -> {
                    type.withSuperclass(CHUNK);
                    type.withMethodBody(
                            "levels", MethodTypeDesc.of(ConstantDescs.CD_Object), ClassFile.ACC_STATIC, code -> {
                                code.invokedynamic(levelReference());
                                code.areturn();
                            });
                    type.withMethodBody("superLevel", MethodTypeDesc.of(LEVEL_ACCESSOR), ClassFile.ACC_PUBLIC, code -> {
                        code.aload(0);
                        code.invokespecial(CHUNK, "getWorldForge", MethodTypeDesc.of(LEVEL_ACCESSOR));
                        code.areturn();
                    });
                });
        List<ForgePatchMembers.CallSite> sites = ForgePatchMemberRules.callSites(List.of(jar(handler)));
        assertEquals(
                List.of("levels"),
                sites.stream().map(ForgePatchMembers.CallSite::methodName).toList());
        RedirectCall redirect =
                (RedirectCall) ForgePatchMemberRules.rules("26.2", "dev/plexusmodloader/game/layer/v26_2", sites)
                        .getFirst()
                        .action();
        assertTrue(redirect.methodReferences());

        assertEquals(
                java.util.Set.of(ForgePatchMembers.MEMBERS.stream()
                        .filter(member -> member.name().equals("getWorldForge"))
                        .findFirst()
                        .orElseThrow()),
                ForgePatchMembers.notRewritten(ClassFile.of().parse(handler)));
    }

    private static DynamicCallSiteDesc levelReference() {
        return DynamicCallSiteDesc.of(
                ConstantDescs.ofCallsiteBootstrap(
                        ClassDesc.of("java.lang.invoke.LambdaMetafactory"),
                        "metafactory",
                        ConstantDescs.CD_CallSite,
                        ConstantDescs.CD_MethodType,
                        ConstantDescs.CD_MethodHandle,
                        ConstantDescs.CD_MethodType),
                "apply",
                MethodTypeDesc.of(FUNCTION),
                MethodTypeDesc.of(ConstantDescs.CD_Object, ConstantDescs.CD_Object),
                MethodHandleDesc.ofMethod(
                        DirectMethodHandleDesc.Kind.VIRTUAL, CHUNK, "getWorldForge", MethodTypeDesc.of(LEVEL_ACCESSOR)),
                MethodTypeDesc.of(LEVEL_ACCESSOR, CHUNK));
    }

    @Test
    void aReferenceInARenamedMethodSurvivesTheHostBetweenTheTwoPasses() throws IOException {
        String owner = "com/example/Handler";
        String layer = "dev/plexusmodloader/game/layer/v26_2";
        ClassDesc data = ClassDesc.ofInternalName(ForgeClassRenames.MODEL_DATA);
        byte[] original = ClassFile.of().build(ClassDesc.ofInternalName(owner), type -> {
            // The first overload must never be selected by name alone.
            type.withMethodBody(
                    "levels", MethodTypeDesc.of(ConstantDescs.CD_void), ClassFile.ACC_STATIC, CodeBuilder::return_);
            type.withMethodBody("levels", MethodTypeDesc.of(FUNCTION, data), ClassFile.ACC_STATIC, code -> {
                code.invokedynamic(levelReference());
                code.areturn();
            });
        });
        List<TransformRuleDefinition> rules =
                ForgePatchMemberRules.rules("26.2", layer, ForgePatchMemberRules.callSites(List.of(jar(original))));
        ClassTransformPlanner planner = new ClassTransformPlanner();
        TransformPlan plan = planner.plan(rules, "26.2", GameSide.CLIENT, name -> Optional.of(original));
        assertEquals(1, plan.acceptedRuleCount(), plan.rejected().toString());

        ClassTransformExecutor executor = new ClassTransformExecutor(plan, Optional.empty(), entry -> {});
        byte[] renamed = ForgeFluidTypeNamesTest.host(executor.transformEarly(owner, original));
        TransformPlan renamedPlan = planner.plan(rules, "26.2", GameSide.CLIENT, name -> Optional.of(renamed));
        assertEquals(1, renamedPlan.acceptedRuleCount(), renamedPlan.rejected().toString());
        List<String> skipped = new ArrayList<>();
        byte[] result = executor.transformLate(owner, renamed, skipped::add);
        assertEquals(List.of(), skipped);

        ClassNode node = new ClassNode();
        new ClassReader(result).accept(node, 0);
        MethodNode method = node.methods.get(1);
        assertEquals("(Lnet/neoforged/neoforge/model/data/ModelData;)Ljava/util/function/Function;", method.desc);
        InvokeDynamicInsnNode lambda = (InvokeDynamicInsnNode) method.instructions.getFirst();
        assertEquals(
                new Handle(
                        Opcodes.H_INVOKESTATIC,
                        layer + "/" + ForgePatchMembers.HOOKS,
                        "getWorldForge",
                        MethodTypeDesc.of(LEVEL_ACCESSOR, CHUNK).descriptorString(),
                        false),
                lambda.bsmArgs[1]);
    }

    /** The rules on one method that calls two table members come one after the other, so the planner combines them. */
    @Test
    void twoMembersInOneMethodAreRulesInOrder() throws IOException {
        ClassDesc screen = ClassDesc.of("net.minecraft.client.gui.screens.inventory.AbstractContainerScreen");
        Path jar = jar(ClassFile.of(ClassFile.StackMapsOption.DROP_STACK_MAPS)
                .build(
                        ClassDesc.of("com.example.Handler"),
                        type -> type.withMethodBody(
                                "corner",
                                MethodTypeDesc.of(ConstantDescs.CD_int, screen),
                                ClassFile.ACC_STATIC,
                                code -> {
                                    code.aload(0);
                                    code.invokevirtual(screen, "getGuiLeft", MethodTypeDesc.of(ConstantDescs.CD_int));
                                    code.aload(0);
                                    code.invokevirtual(screen, "getGuiTop", MethodTypeDesc.of(ConstantDescs.CD_int));
                                    code.iadd();
                                    code.ireturn();
                                })));
        List<TransformRuleDefinition> rules = ForgePatchMemberRules.rules(
                "26.2", "dev/plexusmodloader/game/layer/v26_2", ForgePatchMemberRules.callSites(List.of(jar)));

        assertEquals(2, rules.size());
        assertEquals(List.of(), rules.get(0).after());
        assertEquals(List.of(rules.get(0).ruleId()), rules.get(1).after());
    }

    /** ADR-0051 155: Better Advancements calls the getter through {@code InventoryScreen}. */
    @Test
    void aGetterCalledThroughTheInventoryScreenIsACallSite() throws IOException {
        ClassDesc screen = ClassDesc.of("net.minecraft.client.gui.screens.inventory.InventoryScreen");
        Path jar = jar(ClassFile.of(ClassFile.StackMapsOption.DROP_STACK_MAPS)
                .build(
                        ClassDesc.of("com.example.Handler"),
                        type -> type.withMethodBody(
                                "left", MethodTypeDesc.of(ConstantDescs.CD_int, screen), ClassFile.ACC_STATIC, code -> {
                                    code.aload(0);
                                    code.invokevirtual(screen, "getGuiLeft", MethodTypeDesc.of(ConstantDescs.CD_int));
                                    code.ireturn();
                                })));

        List<ForgePatchMembers.CallSite> sites = ForgePatchMemberRules.callSites(List.of(jar));

        assertEquals(1, sites.size());
        assertEquals(
                "net/minecraft/client/gui/screens/inventory/InventoryScreen",
                sites.getFirst().member().owner());
        assertEquals("getLeftPos", sites.getFirst().member().neoForgeName());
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
