package dev.polymodloader.compat.forge;

import static java.lang.constant.ConstantDescs.CD_Object;
import static java.lang.constant.ConstantDescs.CD_String;
import static java.lang.constant.ConstantDescs.CD_boolean;

import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.ClassTransform;
import java.lang.classfile.CodeBuilder;
import java.lang.classfile.CodeModel;
import java.lang.classfile.Instruction;
import java.lang.classfile.Label;
import java.lang.classfile.MethodModel;
import java.lang.classfile.MethodTransform;
import java.lang.classfile.Opcode;
import java.lang.classfile.TypeKind;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.LoadInstruction;
import java.lang.classfile.instruction.ReturnInstruction;
import java.lang.classfile.instruction.TypeCheckInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.lang.module.ModuleReference;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Lets FML's mod list answer for the mods Poly Mod Loader runs beside Forge (ADR-0025): {@code ModList.getModFileById}
 * and {@code ModList.isLoaded} ask Poly Mod Loader's {@code ForeignModList} (in {@code forge-host.jar}) when FML's own
 * answer is {@code null} or {@code false}. FML's answer comes first, so a Forge mod keeps its ID.
 *
 * <p>Checked with {@code javap} against {@code fmlcore} 26.2-65.1.5 and 26.1-62.0.9 (identical {@code ModList}): every
 * method is static; {@code getModFileById(String)} is {@code return (IModFileInfo) FILE_BY_ID.get(id);} and {@code
 * isLoaded(String)} is {@code return indexedMods.containsKey(id);}. A method is changed only when its body is exactly
 * that; otherwise it is left as it is and named in {@link Result#unchanged()} ({@code POLY-COMPAT-210}).
 *
 * <p>Not changed, on purpose: {@code getModFiles}, {@code getMods}, {@code size}, {@code getAllScanData} and the {@code
 * forEach…}/{@code apply…} methods, which FML and Forge use to load mods ({@code ModLoader}), their resource packs
 * ({@code ResourcePackLoader}) and FML's scan data ({@code CapabilityManager}); other loaders' mods would be loaded
 * twice or asked for a scan FML never did. Nor {@code
 * getModContainerById}: a {@code ModContainer} is FML's lifecycle object (loading stage, mod bus, configs, extension
 * points) and other loaders' mods are not in FML's lifecycle.
 */
final class ForgeModListPatch {

    /** FML's mod list. */
    static final String CLASS_NAME = "net.minecraftforge.fml.ModList";

    private static final String PACKAGE = "net.minecraftforge.fml";
    private static final String CLASS_FILE = "net/minecraftforge/fml/ModList.class";

    /** Poly Mod Loader's answers, in the BOOT layer's {@code cpw.mods.modlauncher} module (exported, ADR-0025). */
    static final ClassDesc FOREIGN_MOD_LIST = ClassDesc.of(ForgeBootModules.HOST_PACKAGE + ".ForeignModList");

    static final String GET_MOD_FILE_BY_ID = "getModFileById";
    static final String IS_LOADED = "isLoaded";

    private static final ClassDesc MOD_LIST = ClassDesc.of(CLASS_NAME);
    private static final ClassDesc MOD_FILE_INFO = ClassDesc.of("net.minecraftforge.forgespi.language.IModFileInfo");
    private static final ClassDesc MAP = ClassDesc.of("java.util.Map");
    private static final MethodTypeDesc BY_ID = MethodTypeDesc.of(MOD_FILE_INFO, CD_String);
    private static final MethodTypeDesc LOADED = MethodTypeDesc.of(CD_boolean, CD_String);
    private static final MethodTypeDesc MAP_GET = MethodTypeDesc.of(CD_Object, CD_Object);
    private static final MethodTypeDesc MAP_CONTAINS_KEY = MethodTypeDesc.of(CD_boolean, CD_Object);
    private static final String FILE_BY_ID = "FILE_BY_ID";
    private static final String INDEXED_MODS = "indexedMods";

    /**
     * The result of {@link #apply}.
     *
     * @param bytes the class file to define ({@code original} when nothing changed)
     * @param changed the methods that now ask {@code ForeignModList}
     * @param unchanged the methods whose body is not the one checked, left as they are
     */
    record Result(byte[] bytes, List<String> changed, List<String> unchanged) {
        Result {
            changed = List.copyOf(changed);
            unchanged = List.copyOf(unchanged);
        }
    }

    private ForgeModListPatch() {}

    /**
     * {@code reference} as it is, or, when it is the module with FML's {@code ModList} ({@code fmlcore}, which FML puts
     * in the untransformed PLUGIN layer as a {@code LIBRARY}), reading {@code ModList} through {@link #apply}.
     *
     * @param report gets each result, for the log
     */
    static ModuleReference patching(ModuleReference reference, ClassDesc foreignModList, Consumer<Result> report) {
        if (!reference.descriptor().packages().contains(PACKAGE)) {
            return reference;
        }
        return PatchedClassReference.of(reference, CLASS_FILE, bytes -> {
            Result result = apply(bytes, foreignModList);
            report.accept(result);
            return result.bytes();
        });
    }

    /**
     * {@code ModList}'s class file with its lookups falling back to {@code foreignModList}'s static {@code
     * getModFileById(String)IModFileInfo} and {@code isLoaded(String)Z}.
     *
     * @param original the class file of {@link #CLASS_NAME}; any other class is returned unchanged
     */
    static Result apply(byte[] original, ClassDesc foreignModList) {
        ClassFile classFile = ClassFile.of();
        ClassModel model = classFile.parse(original);
        if (!model.thisClass().asSymbol().equals(MOD_LIST)) {
            return new Result(original, List.of(), List.of());
        }
        List<String> changed = new ArrayList<>();
        List<String> unchanged = new ArrayList<>();
        check(model, GET_MOD_FILE_BY_ID, BY_ID, ForgeModListPatch::looksUpFile, changed, unchanged);
        check(model, IS_LOADED, LOADED, ForgeModListPatch::looksUpContainer, changed, unchanged);
        if (changed.isEmpty()) {
            return new Result(original, changed, unchanged);
        }
        ClassTransform transform = (builder, element) -> {
            if (element instanceof MethodModel method
                    && changed.contains(method.methodName().stringValue())) {
                boolean byId = method.methodName().equalsString(GET_MOD_FILE_BY_ID);
                MethodTransform body = (methodBuilder, part) -> {
                    if (part instanceof CodeModel) {
                        methodBuilder.withCode(code -> {
                            if (byId) {
                                fileOrForeign(code, foreignModList);
                            } else {
                                loadedOrForeign(code, foreignModList);
                            }
                        });
                    } else {
                        methodBuilder.with(part);
                    }
                };
                builder.transformMethod(method, body);
            } else {
                builder.with(element);
            }
        };
        return new Result(classFile.transformClass(model, transform), changed, unchanged);
    }

    private static void check(
            ClassModel model,
            String name,
            MethodTypeDesc type,
            Predicate<List<Instruction>> shape,
            List<String> changed,
            List<String> unchanged) {
        List<MethodModel> found = model.methods().stream()
                .filter(method -> method.methodName().equalsString(name)
                        && method.methodTypeSymbol().equals(type)
                        && (method.flags().flagsMask() & ClassFile.ACC_STATIC) != 0)
                .toList();
        boolean matches = found.size() == 1
                && found.getFirst()
                        .code()
                        .map(ForgeModListPatch::instructions)
                        .filter(shape)
                        .isPresent();
        (matches ? changed : unchanged).add(name);
    }

    private static List<Instruction> instructions(CodeModel code) {
        return code.elementStream()
                .filter(Instruction.class::isInstance)
                .map(Instruction.class::cast)
                .toList();
    }

    /** {@code return (IModFileInfo) FILE_BY_ID.get(id);} and nothing else. */
    private static boolean looksUpFile(List<Instruction> code) {
        return code.size() == 5
                && readsStaticMap(code.get(0), FILE_BY_ID)
                && code.get(1) instanceof LoadInstruction id
                && id.slot() == 0
                && code.get(2) instanceof InvokeInstruction get
                && get.opcode() == Opcode.INVOKEINTERFACE
                && get.owner().asSymbol().equals(MAP)
                && get.name().equalsString("get")
                && get.typeSymbol().equals(MAP_GET)
                && code.get(3) instanceof TypeCheckInstruction cast
                && cast.opcode() == Opcode.CHECKCAST
                && cast.type().asSymbol().equals(MOD_FILE_INFO)
                && code.get(4) instanceof ReturnInstruction done
                && done.typeKind() == TypeKind.REFERENCE;
    }

    /** {@code return indexedMods.containsKey(id);} and nothing else. */
    private static boolean looksUpContainer(List<Instruction> code) {
        return code.size() == 4
                && readsStaticMap(code.get(0), INDEXED_MODS)
                && code.get(1) instanceof LoadInstruction id
                && id.slot() == 0
                && code.get(2) instanceof InvokeInstruction contains
                && contains.opcode() == Opcode.INVOKEINTERFACE
                && contains.owner().asSymbol().equals(MAP)
                && contains.name().equalsString("containsKey")
                && contains.typeSymbol().equals(MAP_CONTAINS_KEY)
                && code.get(3) instanceof ReturnInstruction done
                && done.typeKind() == TypeKind.INT;
    }

    private static boolean readsStaticMap(Instruction instruction, String field) {
        return instruction instanceof FieldInstruction read
                && read.opcode() == Opcode.GETSTATIC
                && read.owner().asSymbol().equals(MOD_LIST)
                && read.name().equalsString(field)
                && read.typeSymbol().equals(MAP);
    }

    /** {@code IModFileInfo file = (IModFileInfo) FILE_BY_ID.get(id); return file != null ? file : Foreign.get(id);} */
    private static void fileOrForeign(CodeBuilder code, ClassDesc foreignModList) {
        Label answered = code.newLabel();
        code.getstatic(MOD_LIST, FILE_BY_ID, MAP)
                .aload(0)
                .invokeinterface(MAP, "get", MAP_GET)
                .checkcast(MOD_FILE_INFO)
                .dup()
                .ifnonnull(answered)
                .pop()
                .aload(0)
                .invokestatic(foreignModList, GET_MOD_FILE_BY_ID, BY_ID)
                .labelBinding(answered)
                .areturn();
    }

    /** {@code return indexedMods.containsKey(id) || Foreign.isLoaded(id);} */
    private static void loadedOrForeign(CodeBuilder code, ClassDesc foreignModList) {
        Label answered = code.newLabel();
        code.getstatic(MOD_LIST, INDEXED_MODS, MAP)
                .aload(0)
                .invokeinterface(MAP, "containsKey", MAP_CONTAINS_KEY)
                .dup()
                .ifne(answered)
                .pop()
                .aload(0)
                .invokestatic(foreignModList, IS_LOADED, LOADED)
                .labelBinding(answered)
                .ireturn();
    }
}
