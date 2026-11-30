package dev.plexusmodloader.compat.forge;

import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.internal.transform.InvokeHookAtCall;
import dev.plexusmodloader.internal.transform.MethodTarget;
import dev.plexusmodloader.internal.transform.TransformFailurePolicy;
import dev.plexusmodloader.internal.transform.TransformRuleDefinition;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Forge on NeoForge, ADR-0051 decision 54: where a NeoForge client constructs the Forge mods whose construction reads
 * the client's {@code Minecraft}. NeoForge constructs its mods in {@code ClientModLoader.begin()}, before {@code Main}
 * makes the {@code Minecraft}; MinecraftForge constructs them in {@code Minecraft}'s constructor, right after it sets the
 * resource manager. The host holds those Forge mods back and constructs them at the same place in NeoForge's patched
 * constructor: right before its first call into NeoForge's {@code ClientModLoader} after the resource manager, which is
 * {@code setupModResourcePacks(PackRepository)} on NeoForge 26.1.2, 26.2 and 26.3 and {@code finish(PackRepository,
 * ReloadableResourceManager)} on NeoForge 26.1 and 26.1.1 (checked with {@code javap} on 26.1.0.19-beta, 26.1.1.15-beta,
 * 26.1.2.122, 26.2.0.93 and 26.3.0.98: each constructor calls one of the two, once, right after {@code putfield
 * resourceManager}).
 *
 * <p>{@link #anchor} finds which call a patched game has, before launch; without exactly one, the host does not use the
 * late path and the runtime leaves such mods out as decision 53 does. {@link #rule} is the transform rule that calls
 * the game layer's {@code ForgeLateConstructionHooks} before that call; it stops the launch when it does not apply
 * ({@link TransformFailurePolicy#ABORT_STARTUP}), because the held-back mods would otherwise never be constructed. The
 * host adds it only when it holds mods back.
 *
 * <p>Thread: any; stateless.
 */
public final class ForgeLateConstruction {

    /** The rule that calls the game layer's hook before NeoForge's first {@code ClientModLoader} call after the resources. */
    public static final String RULE_ID = "plexus:forge_on_neoforge_late_construction";

    /**
     * The system property that turns the late path off ({@code -Dplexus.forgeOnNeoForge.lateConstruction=off}): a client
     * then leaves out the Forge mods whose construction reads {@code Minecraft}, as decision 53 does.
     */
    public static final String SWITCH = "plexus.forgeOnNeoForge.lateConstruction";

    static final String MINECRAFT = "net/minecraft/client/Minecraft";
    static final String MINECRAFT_CONSTRUCTOR = "(Lnet/minecraft/client/main/GameConfig;)V";
    static final String CLIENT_MOD_LOADER = "net/neoforged/neoforge/client/loading/ClientModLoader";
    static final String HOOKS = "ForgeLateConstructionHooks";

    /**
     * The version adapter's rule on the same constructor (other loaders' mod initialization); two rules on one method
     * need an order, or the engine rejects both.
     */
    static final String MOD_INITIALIZATION_RULE_ID = "plexus:mod_initialization_client";

    /** The call in {@code Minecraft}'s constructor the hook runs before, and the hook of the same parameters. */
    public enum Anchor {
        /** NeoForge 26.1.2, 26.2 and 26.3. */
        SETUP_MOD_RESOURCE_PACKS(
                "setupModResourcePacks",
                "(Lnet/minecraft/server/packs/repository/PackRepository;)V",
                "beforeModResourcePacks"),
        /** NeoForge 26.1 and 26.1.1. */
        FINISH_WITH_RESOURCES(
                "finish",
                "(Lnet/minecraft/server/packs/repository/PackRepository;"
                        + "Lnet/minecraft/server/packs/resources/ReloadableResourceManager;)V",
                "beforeModLoaderFinish");

        private final String name;
        private final String descriptor;
        private final String hook;

        Anchor(String name, String descriptor, String hook) {
            this.name = name;
            this.descriptor = descriptor;
            this.hook = hook;
        }

        /** {@code ClientModLoader}'s method the hook runs before. */
        public MethodTarget call() {
            return new MethodTarget(CLIENT_MOD_LOADER, name, descriptor);
        }

        /** The game layer hook's name. */
        public String hook() {
            return hook;
        }
    }

    private ForgeLateConstruction() {}

    /** Whether the late path is on: unless {@link #SWITCH} is {@code off}. */
    public static boolean enabled() {
        return !"off".equalsIgnoreCase(System.getProperty(SWITCH, ""));
    }

    /**
     * The anchor of the patched client {@code patchedGame}: the one of {@link Anchor} whose call {@code Minecraft}'s
     * constructor makes exactly once, while it does not call the other.
     *
     * @throws IOException when the jar cannot be read
     */
    public static Optional<Anchor> anchor(Path patchedGame) throws IOException {
        try (JarFile jar = new JarFile(patchedGame.toFile())) {
            ZipEntry entry = jar.getEntry(MINECRAFT + ".class");
            if (entry == null) {
                return Optional.empty();
            }
            try (InputStream in = jar.getInputStream(entry)) {
                return anchor(in.readAllBytes());
            }
        }
    }

    /** {@link #anchor(Path)} for the class file {@code minecraftClass} of {@code net.minecraft.client.Minecraft}. */
    public static Optional<Anchor> anchor(byte[] minecraftClass) {
        int[] counts = new int[Anchor.values().length];
        new ClassReader(minecraftClass)
                .accept(
                        new ClassVisitor(Opcodes.ASM9) {
                            @Override
                            public MethodVisitor visitMethod(
                                    int access, String name, String descriptor, String signature, String[] exceptions) {
                                if (!name.equals("<init>") || !descriptor.equals(MINECRAFT_CONSTRUCTOR)) {
                                    return null;
                                }
                                return new MethodVisitor(Opcodes.ASM9) {
                                    @Override
                                    public void visitMethodInsn(
                                            int opcode,
                                            String owner,
                                            String called,
                                            String calledDescriptor,
                                            boolean isInterface) {
                                        if (opcode != Opcodes.INVOKESTATIC || !owner.equals(CLIENT_MOD_LOADER)) {
                                            return;
                                        }
                                        for (Anchor anchor : Anchor.values()) {
                                            if (anchor.name.equals(called)
                                                    && anchor.descriptor.equals(calledDescriptor)) {
                                                counts[anchor.ordinal()]++;
                                            }
                                        }
                                    }
                                };
                            }
                        },
                        ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        Anchor found = null;
        for (Anchor anchor : Anchor.values()) {
            int count = counts[anchor.ordinal()];
            if (count > 1 || (count == 1 && found != null)) {
                return Optional.empty();
            }
            if (count == 1) {
                found = anchor;
            }
        }
        return Optional.ofNullable(found);
    }

    /**
     * The rule for NeoForge's client of {@code gameVersion}: the hook in {@code gameLayerPackage}'s (internal name)
     * {@code ForgeLateConstructionHooks} before {@code anchor}'s call in {@code Minecraft}'s constructor.
     */
    static TransformRuleDefinition rule(String gameVersion, String gameLayerPackage, Anchor anchor) {
        return new TransformRuleDefinition(
                RULE_ID,
                "plexus",
                gameVersion,
                Set.of(GameSide.CLIENT),
                new MethodTarget(MINECRAFT, "<init>", MINECRAFT_CONSTRUCTOR),
                new InvokeHookAtCall(
                        anchor.call(),
                        0,
                        InvokeHookAtCall.Timing.BEFORE,
                        gameLayerPackage + "/" + HOOKS,
                        anchor.hook()),
                TransformFailurePolicy.ABORT_STARTUP,
                List.of(MOD_INITIALIZATION_RULE_ID));
    }
}
