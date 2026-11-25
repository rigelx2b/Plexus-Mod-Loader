package dev.plexusmodloader.compat.forge;

import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeElement;
import java.lang.classfile.FieldModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.Opcode;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.reflect.AccessFlag;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Forge on NeoForge (ADR-0051): whether Forge's {@code ModList} and {@code ModLoadingContext} can be set up as the host
 * sets them ({@code ForgeModList} in the host). Forge's {@code ModList} reads Forge's loading mod list when it is
 * initialised, which Forge's launch fills and which does not run on NeoForge; the host fills it as Forge's launch
 * would ({@code LoadingModListImpl.temp}, a {@code ModSorter.State}) with Forge's own records of the Forge mods' files,
 * built with Forge's {@code ModFile} constructor, its {@code mods.toml} parser ({@code ModFileParser.modsTomlParser})
 * and its scan ({@code compileContent}, {@code setFutureScanResult}, {@code setScanResult}; ADR-0051 38), and hands it
 * the Forge mods' own containers ({@code setLoadedMods}). The members Forge mods may use must read only what those set:
 * {@link #ANSWERED} what {@code setLoadedMods} sets, {@link #FILES_ANSWERED} what {@code ModList} reads from the
 * loading mod list. Forge's {@code ModLoadingContext} must let the host set the container a mod's code runs for ({@code
 * setActiveContainer}). When any of it differs (another Forge release), every Forge mod is left out ({@code
 * PLEXUS-COMPAT-229}).
 *
 * <p>Thread: stateless.
 */
final class ForgeModListCheck {

    static final String MOD_LIST = "net/minecraftforge/fml/ModList";
    static final String MOD_LOADING_CONTEXT = "net/minecraftforge/fml/ModLoadingContext";
    static final String LOADING_MOD_LIST_IMPL = "net/minecraftforge/fml/loading/LoadingModListImpl";
    static final String SORTER_STATE = "net/minecraftforge/fml/loading/ModSorter$State";

    /** The members of Forge's {@code ModList} that Forge mods may use ({@code ForgeOnNeoForgeScope}). */
    static final List<String> ANSWERED = List.of(
            "isLoaded",
            "getModContainerById",
            "getModObjectById",
            "getModContainerByObject",
            "getLoadedMods",
            "forEachModContainer",
            "forEachModInOrder",
            "applyForEachModContainer",
            "size");

    /** The fields of Forge's {@code ModList} that {@code setLoadedMods} sets. */
    static final Set<String> SET_BY_LOADED_MODS = Set.of("mods", "indexedMods", "sortedContainers");

    /**
     * The mod file members of Forge's {@code ModList} that Forge mods may use (ADR-0051 38); {@code getAllScanData} reads
     * a field of {@code ModList}'s own nested class, set from the mod infos.
     */
    static final List<String> FILES_ANSWERED =
            List.of("getModFiles", "getModFileById", "getAllScanData", "forEachModFile", "applyForEachModFile");

    /** The fields of Forge's {@code ModList} that its initialisation sets from Forge's loading mod list. */
    static final Set<String> SET_FROM_LOADING_MOD_LIST = Set.of("MOD_FILES", "FILE_BY_ID");

    static final String MOD_FILE = "net/minecraftforge/fml/loading/moddiscovery/ModFile";
    static final String MOD_FILE_PARSER = "net/minecraftforge/fml/loading/moddiscovery/ModFileParser";
    private static final String SCAN_DATA = "Lnet/minecraftforge/forgespi/language/ModFileScanData;";

    /** The public members of Forge's {@code ModFile} the host builds Forge's records of the files with (ADR-0051 38). */
    static final List<String> MOD_FILE_MEMBERS = List.of(
            "<init>(Lcpw/mods/jarhandling/SecureJar;Lnet/minecraftforge/forgespi/locating/IModProvider;"
                    + "Lnet/minecraftforge/forgespi/locating/ModFileFactory$ModFileInfoParser;)V",
            "compileContent()" + SCAN_DATA,
            "setFutureScanResult(Ljava/util/concurrent/CompletableFuture;)V",
            "setScanResult(" + SCAN_DATA + "Ljava/lang/Throwable;)V");

    /** Forge's {@code mods.toml} parser, a public static method of {@code ModFileParser}. */
    static final String MODS_TOML_PARSER =
            "modsTomlParser(Lnet/minecraftforge/forgespi/locating/IModFile;)Lnet/minecraftforge/forgespi/language/IModFileInfo;";

    private static final String LOADING_MOD_LIST = "net/minecraftforge/fml/loading/LoadingModList";
    private static final String MOD_CONTAINER = "Lnet/minecraftforge/fml/ModContainer;";

    private ForgeModListCheck() {}

    /**
     * What of the above Forge's {@code fmlcore} jar and {@code fmlloader} jar do not have; empty when the host can set
     * up Forge's {@code ModList} and {@code ModLoadingContext}.
     *
     * @throws IOException when a jar or one of its classes cannot be read
     */
    static List<String> missing(Path fmlcore, Path fmlloader) throws IOException {
        List<String> missing = new ArrayList<>();
        try (JarFile core = new JarFile(fmlcore.toFile());
                JarFile loader = new JarFile(fmlloader.toFile())) {
            Optional<ClassModel> modList = read(core, MOD_LIST);
            if (modList.isEmpty()) {
                missing.add("missing class " + MOD_LIST);
            } else {
                if (method(modList.get(), "setLoadedMods", "(Ljava/util/List;)V", Set.of(AccessFlag.STATIC))
                        .isEmpty()) {
                    missing.add(MOD_LIST + ": missing static method setLoadedMods(Ljava/util/List;)V");
                }
                answered(modList.get(), ANSWERED, SET_BY_LOADED_MODS, missing);
                answered(modList.get(), FILES_ANSWERED, SET_FROM_LOADING_MOD_LIST, missing);
            }
            Optional<ClassModel> context = read(core, MOD_LOADING_CONTEXT);
            if (context.isEmpty()) {
                missing.add("missing class " + MOD_LOADING_CONTEXT);
            } else {
                String self = "()L" + MOD_LOADING_CONTEXT + ";";
                if (method(context.get(), "get", self, Set.of(AccessFlag.PUBLIC, AccessFlag.STATIC))
                        .isEmpty()) {
                    missing.add(MOD_LOADING_CONTEXT + ": missing public static method get" + self);
                }
                Optional<MethodModel> setActive =
                        method(context.get(), "setActiveContainer", "(" + MOD_CONTAINER + ")V", Set.of());
                if (setActive.isEmpty() || setActive.get().flags().has(AccessFlag.STATIC)) {
                    missing.add(MOD_LOADING_CONTEXT + ": missing instance method setActiveContainer(" + MOD_CONTAINER
                            + ")V");
                }
            }
            Optional<ClassModel> impl = read(loader, LOADING_MOD_LIST_IMPL);
            if (impl.isEmpty()) {
                missing.add("missing class " + LOADING_MOD_LIST_IMPL);
            } else if (!privateStaticField(impl.get(), "temp", "L" + SORTER_STATE + ";")) {
                missing.add(
                        LOADING_MOD_LIST_IMPL + ": missing private static non-final field temp L" + SORTER_STATE + ";");
            }
            Optional<ClassModel> state = read(loader, SORTER_STATE);
            if (state.isEmpty()) {
                missing.add("missing class " + SORTER_STATE);
            } else if (method(state.get(), "<init>", "(Ljava/util/List;Ljava/util/List;)V", Set.of())
                    .isEmpty()) {
                missing.add(SORTER_STATE + ": missing constructor (Ljava/util/List;Ljava/util/List;)V");
            }
            Optional<ClassModel> modFile = read(loader, MOD_FILE);
            if (modFile.isEmpty()) {
                missing.add("missing class " + MOD_FILE);
            } else {
                for (String member : MOD_FILE_MEMBERS) {
                    if (method(modFile.get(), name(member), descriptor(member), Set.of(AccessFlag.PUBLIC))
                            .isEmpty()) {
                        missing.add(MOD_FILE + ": missing public method " + member);
                    }
                }
            }
            Optional<ClassModel> parser = read(loader, MOD_FILE_PARSER);
            if (parser.isEmpty()) {
                missing.add("missing class " + MOD_FILE_PARSER);
            } else if (method(
                            parser.get(),
                            name(MODS_TOML_PARSER),
                            descriptor(MODS_TOML_PARSER),
                            Set.of(AccessFlag.PUBLIC, AccessFlag.STATIC))
                    .isEmpty()) {
                missing.add(MOD_FILE_PARSER + ": missing public static method " + MODS_TOML_PARSER);
            }
        } catch (IllegalArgumentException e) {
            throw new IOException("Cannot parse class file in Forge's fmlcore or fmlloader jar: " + e, e);
        }
        return List.copyOf(missing);
    }

    /**
     * Adds to {@code missing} each of {@code names} that {@code modList} lacks as a public static method, and what each
     * reads beyond its static fields {@code set}.
     */
    private static void answered(ClassModel modList, List<String> names, Set<String> set, List<String> missing) {
        for (String name : names) {
            Optional<MethodModel> method = modList.methods().stream()
                    .filter(candidate -> candidate.methodName().equalsString(name)
                            && candidate.flags().flags().containsAll(Set.of(AccessFlag.PUBLIC, AccessFlag.STATIC)))
                    .findFirst();
            if (method.isEmpty()) {
                missing.add(MOD_LIST + ": missing public static method " + name);
            } else {
                for (String read : unanswered(method.get(), set)) {
                    missing.add(MOD_LIST + ": " + name + "() " + read);
                }
            }
        }
    }

    /**
     * What {@code method} of Forge's {@code ModList} reads that is not set: another of its static fields than {@code
     * set}, Forge's loading mod list, or a member of {@code ModList} outside {@link #ANSWERED} and {@link
     * #FILES_ANSWERED}.
     */
    private static Set<String> unanswered(MethodModel method, Set<String> set) {
        Set<String> found = new LinkedHashSet<>();
        method.code().ifPresent(code -> {
            for (CodeElement element : code) {
                if (element instanceof FieldInstruction field
                        && field.owner().asInternalName().equals(MOD_LIST)
                        && (field.opcode() == Opcode.GETSTATIC || field.opcode() == Opcode.PUTSTATIC)
                        && !set.contains(field.name().stringValue())) {
                    found.add("reads static field " + field.name().stringValue() + ", which is not set");
                } else if (element instanceof InvokeInstruction invoke) {
                    String owner = invoke.owner().asInternalName();
                    String name = invoke.name().stringValue();
                    if (owner.equals(LOADING_MOD_LIST)
                            || owner.equals(LOADING_MOD_LIST_IMPL)
                            || (owner.equals(MOD_LIST) && !ANSWERED.contains(name) && !FILES_ANSWERED.contains(name))) {
                        found.add("calls " + owner + "." + name + ", which is not set up");
                    }
                }
            }
        });
        return found;
    }

    private static String name(String member) {
        return member.substring(0, member.indexOf('('));
    }

    private static String descriptor(String member) {
        return member.substring(member.indexOf('('));
    }

    private static Optional<ClassModel> read(JarFile jar, String internalName) throws IOException {
        JarEntry entry = jar.getJarEntry(internalName + ".class");
        if (entry == null) {
            return Optional.empty();
        }
        try (InputStream input = jar.getInputStream(entry)) {
            return Optional.of(ClassFile.of().parse(input.readAllBytes()));
        }
    }

    private static Optional<MethodModel> method(
            ClassModel model, String name, String descriptor, Set<AccessFlag> flags) {
        return model.methods().stream()
                .filter(method -> method.methodName().equalsString(name)
                        && method.methodType().equalsString(descriptor)
                        && method.flags().flags().containsAll(flags))
                .findFirst();
    }

    private static boolean privateStaticField(ClassModel model, String name, String descriptor) {
        for (FieldModel field : model.fields()) {
            if (field.fieldName().equalsString(name)
                    && field.fieldType().equalsString(descriptor)
                    && field.flags().has(AccessFlag.PRIVATE)
                    && field.flags().has(AccessFlag.STATIC)
                    && !field.flags().has(AccessFlag.FINAL)) {
                return true;
            }
        }
        return false;
    }
}
