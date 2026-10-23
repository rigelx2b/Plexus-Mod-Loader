package dev.polymodloader.compat.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.polymodloader.api.runtime.GameSide;
import dev.polymodloader.internal.transform.MethodTarget;
import dev.polymodloader.internal.transform.RedirectCall;
import dev.polymodloader.internal.transform.TransformFailurePolicy;
import dev.polymodloader.internal.transform.TransformProblem;
import dev.polymodloader.internal.transform.TransformProblemCode;
import dev.polymodloader.internal.transform.TransformRuleDefinition;
import dev.polymodloader.internal.transform.engine.ClassTransformExecutor;
import dev.polymodloader.internal.transform.engine.ClassTransformPlanner;
import dev.polymodloader.internal.transform.engine.TransformPlan;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.util.CheckClassAdapter;

/** ADR-0026: the title screen's mod counts above NeoForge's branding. */
class NeoForgeTitleBrandingTest {

    private static final String FOR_EACH_LINE = "(ZZLjava/util/function/BiConsumer;)V";

    private record Drawn(int index, String text) {}

    /** Poly Mod Loader's lines take the indexes after NeoForge's, bottom one first, so they sit above NeoForge's. */
    @Test
    void polyLinesAreDrawnAboveNeoForgesLines() {
        NeoForgeTitleBranding.install(List::of, message -> {});
        List<Drawn> drawn = new ArrayList<>();

        NeoForgeTitleBranding.drawAbove(
                List.of("Poly mods: 2", "NeoForge mods: 40"), 3, (index, text) -> drawn.add(new Drawn(index, text)));

        assertEquals(List.of(new Drawn(3, "NeoForge mods: 40"), new Drawn(4, "Poly mods: 2")), drawn);
    }

    @Test
    void ruleRedirectsNeoForgesBrandingCallToThePublicStaticHook() throws NoSuchMethodException {
        TransformRuleDefinition rule = NeoForgeTitleBranding.rule("26.2");
        RedirectCall redirect = (RedirectCall) rule.action();

        assertEquals("poly", rule.ownerModId());
        assertEquals(Set.of(GameSide.CLIENT), rule.sides());
        assertEquals(TransformFailurePolicy.DISABLE_RULE, rule.failurePolicy());
        assertEquals(List.of(ForgeTitleBranding.VANILLA_RULE_ID), rule.after());
        assertEquals(
                new MethodTarget("net/neoforged/neoforge/internal/BrandingControl", "forEachLine", FOR_EACH_LINE),
                redirect.invoked());
        Method hook = NeoForgeTitleBranding.class.getMethod(
                redirect.hookMethodName(), boolean.class, boolean.class, BiConsumer.class);
        assertEquals(redirect.hookOwnerInternalName(), Type.getInternalName(hook.getDeclaringClass()));
        assertEquals(FOR_EACH_LINE, Type.getMethodDescriptor(hook));
        assertTrue(Modifier.isStatic(hook.getModifiers()) && Modifier.isPublic(hook.getModifiers()));
    }

    /**
     * Against the client jar NeoForge's installer patched ({@code
     * -PneoForgePatchedClient=<minecraft-client-patched-<version>.jar>}): the version adapter's rule on the same method
     * (its call is not in NeoForge's patch) is off, this rule applies, and the patched title screen then calls the hook
     * instead of NeoForge.
     */
    @Test
    @EnabledIfSystemProperty(named = "poly.neoForgePatchedClient", matches = ".+")
    void ruleAppliesToNeoForgesPatchedClient() throws IOException {
        Path patchedClient = Path.of(System.getProperty("poly.neoForgePatchedClient"));
        String gameVersion = "test";
        TransformRuleDefinition neoForge = NeoForgeTitleBranding.rule(gameVersion);
        // The version adapter's rule, as Minecraft26_2Adapter and Minecraft26_1Adapter declare it.
        TransformRuleDefinition vanilla = new TransformRuleDefinition(
                ForgeTitleBranding.VANILLA_RULE_ID,
                "poly",
                gameVersion,
                Set.of(GameSide.CLIENT),
                neoForge.target(),
                new RedirectCall(
                        new MethodTarget(
                                "net/minecraft/client/gui/GuiGraphicsExtractor",
                                "text",
                                "(Lnet/minecraft/client/gui/Font;Ljava/lang/String;III)V"),
                        0,
                        "dev/polymodloader/game/layer/v26_2/client/TitleScreenModCounts",
                        "onVersionText"),
                TransformFailurePolicy.DISABLE_RULE);
        try (JarFile jar = new JarFile(patchedClient.toFile())) {
            TransformPlan plan = new ClassTransformPlanner()
                    .plan(List.of(vanilla, neoForge), gameVersion, GameSide.CLIENT, name -> read(jar, name));

            assertEquals(1, plan.acceptedRuleCount(), plan.rejected().toString());
            List<TransformProblem> rejected = plan.rejected();
            assertEquals(1, rejected.size());
            assertEquals(
                    ForgeTitleBranding.VANILLA_RULE_ID,
                    rejected.getFirst().rule().ruleId());
            assertEquals(
                    TransformProblemCode.PRECONDITION_FAILED,
                    rejected.getFirst().code());

            byte[] original = read(jar, NeoForgeTitleBranding.TITLE_SCREEN).orElseThrow();
            byte[] transformed = new ClassTransformExecutor(plan, Optional.empty(), entry -> {})
                    .transform(NeoForgeTitleBranding.TITLE_SCREEN, original);
            new ClassReader(transformed).accept(new CheckClassAdapter(new ClassWriter(0), false), 0);
            MethodNode method = parse(transformed).methods.stream()
                    .filter(candidate -> candidate.name.equals("extractRenderState"))
                    .findFirst()
                    .orElseThrow();
            List<String> calls = new ArrayList<>();
            for (AbstractInsnNode instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode call && call.name.equals("forEachLine")) {
                    calls.add(call.owner + "." + call.name + call.desc);
                }
            }
            assertEquals(
                    List.of(Type.getInternalName(NeoForgeTitleBranding.class) + ".forEachLine" + FOR_EACH_LINE), calls);
        }
    }

    /** NeoForge's universal jar has the method the hook calls ({@code -PneoForgeUniversal=<universal jar>}). */
    @Test
    @EnabledIfSystemProperty(named = "poly.neoForgeUniversal", matches = ".+")
    void neoForgesBrandingControlHasTheMethodTheHookCalls() throws IOException {
        try (JarFile universal = new JarFile(System.getProperty("poly.neoForgeUniversal"))) {
            ClassNode node = parse(
                    read(universal, NeoForgeTitleBranding.BRANDING_CONTROL).orElseThrow());
            assertTrue((node.access & Opcodes.ACC_PUBLIC) != 0, "BrandingControl is public");
            assertTrue(
                    node.methods.stream()
                            .anyMatch(method -> method.name.equals("forEachLine")
                                    && method.desc.equals(FOR_EACH_LINE)
                                    && (method.access & Opcodes.ACC_PUBLIC) != 0
                                    && (method.access & Opcodes.ACC_STATIC) != 0),
                    "public static forEachLine" + FOR_EACH_LINE);
        }
    }

    private static Optional<byte[]> read(JarFile jar, String internalName) {
        ZipEntry entry = jar.getEntry(internalName + ".class");
        if (entry == null) {
            return Optional.empty();
        }
        try (InputStream in = jar.getInputStream(entry)) {
            return Optional.of(in.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static ClassNode parse(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        return node;
    }
}
