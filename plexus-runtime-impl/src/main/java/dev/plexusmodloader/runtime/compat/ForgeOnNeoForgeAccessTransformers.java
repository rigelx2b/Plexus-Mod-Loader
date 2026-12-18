package dev.plexusmodloader.runtime.compat;

import dev.plexusmodloader.api.runtime.GameSide;
import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.regex.Pattern;

/**
 * Forge on NeoForge (ADR-0051): whether a MinecraftForge mod's access transformer ({@code META-INF/accesstransformer.cfg})
 * fits NeoForge's game. NeoForge's FML reads that file as it reads a NeoForge mod's (its default access transformer
 * path when {@code mods.toml} names none) into its own access transformer processor, so the lines are applied by
 * NeoForge's engine to the classes of FML's game layer. This check, run before launch, leaves out a mod with a line that
 * would not apply as written: a line that is not {@code <access> <class> [<member>]} with {@code public} or {@code
 * protected} and an optional {@code -f} ({@code +f} is in no corpus line and not checked); a class that is not in the classes FML transforms (NeoForge's
 * patched game, the other mods, the mod itself), or is only in the loader libraries; a field, method or constructor the
 * class does not declare (such as a member only MinecraftForge's patches add). On a dedicated server, a class of the
 * game's client-only packages is not there and its lines are not checked: the class never loads, as on MinecraftForge.
 *
 * <p>A member line that MinecraftForge's game could not match either is not checked (ADR-0051 40): one whose member has
 * an SRG name ({@code f_64606_}, {@code m_64674_}), which these Forge releases' games no longer use, or a method whose
 * descriptor names a game class ({@code net.minecraft}, {@code com.mojang}) that is not in the game. Both engines skip a
 * line no member matches, NeoForge's as MinecraftForge's, so on both the line does nothing (TerraBlender's lines for
 * {@code Beardifier(StructureFeatureManager, ChunkAccess)} and {@code WorldGenSettings.f_64606_}, which Forge 26.2's game
 * does not have, are such lines).
 * Access transformers named in {@code mods.toml} ({@code [[accessTransformers]]}) are not read, so a mod with them is
 * left out too.
 *
 * <p>ADR-0051 51 (owner decision, 2026-11-27): a well-formed line whose class or member the game does not have is no
 * longer a reason to leave the mod out either. Both engines apply it to nothing, as they do the lines of decision 40;
 * every such line is skipped and reported ({@link #lines}), so that the log names the mod and the line. A mod that then
 * uses such a member directly is still left out by the link check; only a use by name through reflection is not caught.
 *
 * <p>Thread: stateless.
 */
public final class ForgeOnNeoForgeAccessTransformers {

    static final String FILE = "META-INF/accesstransformer.cfg";

    private static final Pattern ACCESS = Pattern.compile("(public|protected)(-f)?");
    private static final Pattern CLASS_NAME = Pattern.compile("[A-Za-z_$][\\w$]*(\\.[A-Za-z_$][\\w$]*)*");
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_$][\\w$]*");
    private static final Pattern MODS_TOML_ACCESS_TRANSFORMERS =
            Pattern.compile("(?m)^\\s*\\[\\[\\s*accessTransformers\\s*]]");

    /**
     * Packages of the game that only its client has, as the link check knows them (Realms among them); their classes are
     * absent from a dedicated server's game.
     */
    private static final List<String> CLIENT_ONLY_PACKAGES = ModLinkVerifier.CLIENT_PACKAGES;

    /** An SRG member name, which the games of the Forge releases Plexus Mod Loader pins do not use (ADR-0051 40). */
    private static final Pattern SRG_NAME = Pattern.compile("[fm]_\\d+_");

    /** The game's packages, whose classes MinecraftForge's patches do not add to (ADR-0051 40). */
    private static final List<String> GAME_PACKAGES = List.of("net/minecraft/", "com/mojang/");

    private ForgeOnNeoForgeAccessTransformers() {}

    /**
     * What keeps {@code jar}'s access transformer from applying as written on {@code side}, one line per problem
     * ({@code accesstransformer.cfg line <n>: <what>}); empty when it fits or the jar has none.
     *
     * @param transformedClasses the class file of an internal name in the classes FML transforms (the host's patched
     *     game, the other mods), when they have the class; the jar's own classes are looked up after them
     * @param libraryClasses the class file of an internal name in the loader libraries, which FML does not transform
     * @throws IOException when the jar cannot be read
     */
    public static List<String> unfit(
            Path jar,
            GameSide side,
            Function<String, Optional<byte[]>> transformedClasses,
            Function<String, Optional<byte[]>> libraryClasses)
            throws IOException {
        return lines(jar, side, transformedClasses, libraryClasses).unfit();
    }

    /**
     * {@code jar}'s access transformer lines that keep it from running ({@link #unfit}), and the lines that name a
     * class or member the game does not have ({@code skipped}, ADR-0051 51, owner decision of 2026-11-27): MinecraftForge's
     * and NeoForge's engines apply such a line to nothing, so it is skipped here too, and the caller logs each one.
     * Each line is {@code accesstransformer.cfg line <n> '<entry>': <what>}.
     */
    public record Lines(List<String> unfit, List<String> skipped) {
        public Lines {
            unfit = List.copyOf(unfit);
            skipped = List.copyOf(skipped);
        }
    }

    /**
     * As {@link #unfit}, with the lines skipped because they name a class or member the game does not have.
     *
     * @throws IOException when the jar cannot be read
     */
    public static Lines lines(
            Path jar,
            GameSide side,
            Function<String, Optional<byte[]>> transformedClasses,
            Function<String, Optional<byte[]>> libraryClasses)
            throws IOException {
        List<String> problems = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        try (JarFile file = new JarFile(jar.toFile())) {
            Optional<String> modsToml = text(file, "META-INF/mods.toml");
            if (modsToml.isPresent()
                    && MODS_TOML_ACCESS_TRANSFORMERS.matcher(modsToml.get()).find()) {
                problems.add("[[accessTransformers]] in mods.toml is not checked");
            }
            Optional<String> config = text(file, FILE);
            if (config.isEmpty()) {
                return new Lines(problems, skipped);
            }
            String[] lines = config.get().split("\\R", -1);
            for (int i = 0; i < lines.length; i++) {
                Verdict verdict = check(
                        lines[i],
                        side,
                        name -> {
                            Optional<byte[]> game = transformedClasses.apply(name);
                            return game.isPresent() ? game : ownClass(file, name);
                        },
                        libraryClasses);
                if (verdict.problem() != null) {
                    problems.add("accesstransformer.cfg line " + (i + 1) + ": " + verdict.problem());
                } else if (verdict.absent() != null) {
                    skipped.add("accesstransformer.cfg line " + (i + 1) + " '" + entry(lines[i]) + "': "
                            + verdict.absent());
                }
            }
        }
        return new Lines(problems, skipped);
    }

    /**
     * One line's outcome: what keeps it from applying ({@code problem}), or why it names nothing the game has ({@code
     * absent}, skipped), or neither when it applies, is empty, or is a client class's line on a dedicated server.
     */
    record Verdict(String problem, String absent) {
        static final Verdict FITS = new Verdict(null, null);

        static Verdict problem(String problem) {
            return new Verdict(problem, null);
        }

        static Verdict absent(String absent) {
            return new Verdict(null, absent);
        }
    }

    private static String entry(String line) {
        int comment = line.indexOf('#');
        return (comment >= 0 ? line.substring(0, comment) : line).strip();
    }

    /** What keeps one access transformer line from applying, or that it names nothing the game has. */
    static Verdict check(
            String line,
            GameSide side,
            Function<String, Optional<byte[]>> transformedClasses,
            Function<String, Optional<byte[]>> libraryClasses) {
        String entry = entry(line);
        if (entry.isEmpty()) {
            return Verdict.FITS;
        }
        String[] parts = entry.split("\\s+");
        if (parts.length < 2 || parts.length > 3) {
            return Verdict.problem("'" + entry + "' is not <access> <class> [<member>]");
        }
        if (!ACCESS.matcher(parts[0]).matches()) {
            return Verdict.problem(
                    "access '" + parts[0] + "' is not checked (only public or protected, with or without -f)");
        }
        if (!CLASS_NAME.matcher(parts[1]).matches()) {
            return Verdict.problem("'" + parts[1] + "' is not a class name");
        }
        String owner = parts[1].replace('.', '/');
        Optional<byte[]> bytes = transformedClasses.apply(owner);
        if (bytes.isEmpty()) {
            if (libraryClasses.apply(owner).isPresent()) {
                return Verdict.problem("class " + parts[1] + " is in the loader libraries, which FML's access"
                        + " transformers do not transform");
            }
            if (side == GameSide.DEDICATED_SERVER
                    && CLIENT_ONLY_PACKAGES.stream().anyMatch(owner::startsWith)) {
                return Verdict.FITS;
            }
            // ADR-0051 51: both engines apply a line for a class the game does not have to nothing.
            return Verdict.absent("class " + parts[1] + " is not in the game");
        }
        if (parts.length == 2) {
            return Verdict.FITS;
        }
        ClassModel model;
        try {
            model = ClassFile.of().parse(bytes.get());
        } catch (IllegalArgumentException e) {
            return Verdict.problem("class " + parts[1] + " cannot be read: " + e.getMessage());
        }
        String problem = member(model, parts[1], parts[2]);
        // Only a well-formed line whose member the class lacks ("field ..."/"method ... is not in"); a malformed one
        // stays named, as NeoForge's parser may read it differently.
        boolean missing = problem != null && (problem.startsWith("field ") || problem.startsWith("method "));
        if (!missing) {
            return problem == null ? Verdict.FITS : Verdict.problem(problem);
        }
        // ADR-0051 40 and 48: no Forge game could match it either; ADR-0051 51: the game lacks the member, which both
        // engines then match to nothing. Either way the line is skipped and reported.
        return noGameCouldMatch(parts[2], side, transformedClasses, libraryClasses)
                ? Verdict.absent(problem + " (no Forge game has it either)")
                : Verdict.absent(problem);
    }

    /**
     * Whether MinecraftForge's game could not have {@code member} either (ADR-0051 40): an SRG name, or a method
     * descriptor with a game class that is not in the game. On a dedicated server a client-only class does not count,
     * since the server lacks them all; a client has them, so there a missing one counts too (ADR-0051 48).
     */
    static boolean noGameCouldMatch(
            String member,
            GameSide side,
            Function<String, Optional<byte[]>> transformedClasses,
            Function<String, Optional<byte[]>> libraryClasses) {
        int open = member.indexOf('(');
        String name = open < 0 ? member : member.substring(0, open);
        if (SRG_NAME.matcher(name).matches()) {
            return true;
        }
        if (open < 0) {
            return false;
        }
        MethodTypeDesc type;
        try {
            type = MethodTypeDesc.ofDescriptor(member.substring(open).replace('.', '/'));
        } catch (IllegalArgumentException e) {
            return false; // named as a line without a valid descriptor
        }
        List<ClassDesc> types = new ArrayList<>(type.parameterList());
        types.add(type.returnType());
        for (ClassDesc desc : types) {
            while (desc.isArray()) {
                desc = desc.componentType();
            }
            if (desc.isPrimitive()) {
                continue;
            }
            String internal =
                    desc.descriptorString().substring(1, desc.descriptorString().length() - 1);
            if (GAME_PACKAGES.stream().anyMatch(internal::startsWith)
                    && (side == GameSide.CLIENT || CLIENT_ONLY_PACKAGES.stream().noneMatch(internal::startsWith))
                    && transformedClasses.apply(internal).isEmpty()
                    && libraryClasses.apply(internal).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static String member(ClassModel model, String className, String member) {
        if (member.equals("*") || member.equals("*()")) {
            return null;
        }
        int open = member.indexOf('(');
        if (open < 0) {
            if (!IDENTIFIER.matcher(member).matches()) {
                return "'" + member + "' is not a field name";
            }
            boolean declared =
                    model.fields().stream().anyMatch(field -> field.fieldName().equalsString(member));
            return declared ? null : "field " + member + " is not in " + className;
        }
        String name = member.substring(0, open);
        // ADR-0051 101: both engines' parsers (MinecraftForge's AccessTransformerList, NeoForge's AtParser) read a
        // method descriptor with '.' as '/', so Physics Mod's 'getElements()Ljava.util.List;' applies on both.
        String descriptor = member.substring(open).replace('.', '/');
        if (!name.equals("<init>") && !IDENTIFIER.matcher(name).matches()) {
            return "'" + member + "' is not a method";
        }
        try {
            MethodTypeDesc.ofDescriptor(descriptor);
        } catch (IllegalArgumentException e) {
            return "'" + member + "' has no valid descriptor";
        }
        boolean declared = model.methods().stream()
                .anyMatch(method -> method.methodName().equalsString(name)
                        && method.methodType().equalsString(descriptor));
        return declared ? null : "method " + member + " is not in " + className;
    }

    private static Optional<String> text(JarFile file, String name) throws IOException {
        JarEntry entry = file.getJarEntry(name);
        if (entry == null) {
            return Optional.empty();
        }
        try (InputStream input = file.getInputStream(entry)) {
            return Optional.of(new String(input.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private static Optional<byte[]> ownClass(JarFile file, String internalName) {
        JarEntry entry = file.getJarEntry(internalName + ".class");
        if (entry == null) {
            return Optional.empty();
        }
        try (InputStream input = file.getInputStream(entry)) {
            return Optional.of(input.readAllBytes());
        } catch (IOException e) {
            throw new java.io.UncheckedIOException("Failed to read " + internalName + " from " + file.getName(), e);
        }
    }
}
