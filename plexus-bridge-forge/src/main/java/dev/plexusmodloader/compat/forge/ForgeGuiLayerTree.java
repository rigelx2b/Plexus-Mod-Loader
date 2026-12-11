package dev.plexusmodloader.compat.forge;

import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeElement;
import java.lang.classfile.Instruction;
import java.lang.classfile.MethodModel;
import java.lang.classfile.Opcode;
import java.lang.classfile.PseudoInstruction;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeDynamicInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.LoadInstruction;
import java.lang.classfile.instruction.NewObjectInstruction;
import java.lang.classfile.instruction.StoreInstruction;
import java.lang.classfile.instruction.TypeCheckInstruction;
import java.lang.constant.MethodTypeDesc;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Forge on NeoForge (ADR-0051 decision 52): the shape of MinecraftForge's vanilla HUD layer tree, as {@code
 * ForgeLayeredDraw.init} builds it, read from the bytecode of the release's own class. The host builds a mirror of it
 * with Forge's own {@code ForgeLayeredDraw} and placeholder layers, so that Forge mods add to and move within the same
 * tree as on MinecraftForge ({@code ForgeGuiLayers} in the host).
 *
 * <p>{@code init} is one straight-line method: it makes stacks ({@code new ForgeLayeredDraw(<id>)}), adds layers and
 * stacks to them ({@code add}, {@code addWithCondition}) in chained calls, and adds the outer stacks to the root {@code
 * instance}. The reader follows the operand stack symbolically; any instruction it does not expect (a branch, another
 * call on a stack) makes the shape unknown, and {@link #parse} throws.
 *
 * <p>Thread: immutable.
 */
public final class ForgeGuiLayerTree {

    static final String DRAW = "net/minecraftforge/client/gui/overlay/ForgeLayeredDraw";
    private static final String IDENTIFIER = "Lnet/minecraft/resources/Identifier;";
    private static final String BOOLEAN_SUPPLIER = "Ljava/util/function/BooleanSupplier;";

    /** One entry of a stack, in order: a layer, or a nested stack (added with a condition or not). */
    public sealed interface Entry permits Layer, Stack {}

    /** A layer, named by the {@code ForgeLayeredDraw} field that holds its identifier. */
    public record Layer(String field) implements Entry {}

    /** A stack named by {@code field}, its entries, and whether it was added with a condition. */
    public record Stack(String field, List<Entry> entries, boolean conditional) implements Entry {
        public Stack {
            Objects.requireNonNull(field, "field");
            entries = List.copyOf(entries);
        }
    }

    /** The root's name field, whose stack is {@code instance}. */
    public static final String ROOT = "VANILLA_ROOT";

    private ForgeGuiLayerTree() {}

    /**
     * The tree {@code init} of the {@code ForgeLayeredDraw} class in {@code classBytes} builds, as its root stack.
     *
     * @throws IllegalArgumentException when the class has no {@code init} or the method is not of the expected shape
     */
    public static Stack parse(byte[] classBytes) {
        ClassModel model = ClassFile.of().parse(classBytes);
        MethodModel init = model.methods().stream()
                .filter(method -> method.methodName().equalsString("init")
                        && method.flags().has(java.lang.reflect.AccessFlag.STATIC))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(DRAW + " has no static init"));
        Building root = new Building(ROOT);
        Deque<Object> stack = new ArrayDeque<>();
        Map<Integer, Object> locals = new HashMap<>();
        Object other = new Object();
        for (CodeElement element : init.code().orElseThrow().elementList()) {
            if (element instanceof PseudoInstruction || !(element instanceof Instruction instruction)) {
                continue;
            }
            switch (instruction) {
                case NewObjectInstruction n ->
                    stack.push(n.className().asInternalName().equals(DRAW) ? new Building(null) : other);
                case FieldInstruction f
                when f.opcode() == Opcode.GETSTATIC -> {
                    if (f.owner().asInternalName().equals(DRAW) && f.name().equalsString("instance")) {
                        stack.push(root);
                    } else if (f.owner().asInternalName().equals(DRAW)
                            && f.typeSymbol().descriptorString().equals(IDENTIFIER)) {
                        stack.push(new Id(f.name().stringValue()));
                    } else {
                        stack.push(other);
                    }
                }
                case LoadInstruction load -> stack.push(locals.getOrDefault(load.slot(), other));
                case StoreInstruction store -> locals.put(store.slot(), pop(stack));
                case InvokeDynamicInstruction indy -> {
                    for (int i = 0; i < indy.typeSymbol().parameterCount(); i++) {
                        pop(stack);
                    }
                    stack.push(other);
                }
                case TypeCheckInstruction check when check.opcode() == Opcode.CHECKCAST -> {}
                case InvokeInstruction invoke -> invoke(invoke, stack, other);
                default -> {
                    switch (instruction.opcode()) {
                        case DUP -> stack.push(Objects.requireNonNull(stack.peek(), "dup on an empty stack"));
                        case POP -> pop(stack);
                        case RETURN -> {
                            return root.build(false);
                        }
                        default ->
                            throw new IllegalArgumentException(
                                    "unexpected instruction in " + DRAW + ".init: " + instruction.opcode());
                    }
                }
            }
        }
        throw new IllegalArgumentException(DRAW + ".init does not return");
    }

    private static void invoke(InvokeInstruction invoke, Deque<Object> stack, Object other) {
        String owner = invoke.owner().asInternalName();
        String name = invoke.name().stringValue();
        MethodTypeDesc type = invoke.typeSymbol();
        List<Object> arguments = new ArrayList<>();
        for (int i = 0; i < type.parameterCount(); i++) {
            arguments.addFirst(pop(stack));
        }
        if (invoke.opcode() == Opcode.INVOKESPECIAL && owner.equals(DRAW) && name.equals("<init>")) {
            if (!(pop(stack) instanceof Building made) || !(arguments.getFirst() instanceof Id id)) {
                throw new IllegalArgumentException("a stack made without its name in " + DRAW + ".init");
            }
            made.field = id.field();
            return;
        }
        if (invoke.opcode() == Opcode.INVOKESTATIC
                && owner.equals("java/util/Objects")
                && name.equals("requireNonNull")) {
            stack.push(arguments.getFirst());
            return;
        }
        Object receiver = invoke.opcode() == Opcode.INVOKESTATIC ? null : pop(stack);
        if (owner.equals(DRAW)) {
            if (!(receiver instanceof Building building) || building.field == null) {
                throw new IllegalArgumentException(DRAW + "." + name + " on something not a stack in init");
            }
            String descriptor = type.descriptorString();
            switch (name) {
                case "add", "addWithCondition" -> {
                    if (!(arguments.getFirst() instanceof Id id)) {
                        throw new IllegalArgumentException(DRAW + "." + name + " without a name field in init");
                    }
                    if (arguments.size() > 1 && arguments.get(1) instanceof Building nested) {
                        building.entries.add(new Nested(nested, descriptor.contains(BOOLEAN_SUPPLIER)));
                        if (!id.field().equals(nested.field)) {
                            throw new IllegalArgumentException("stack " + nested.field + " added as " + id.field());
                        }
                    } else {
                        building.entries.add(new Layer(id.field()));
                    }
                }
                case "resolveLayers" -> {}
                default -> throw new IllegalArgumentException("unexpected " + DRAW + "." + name + " in init");
            }
            stack.push(building);
            return;
        }
        if (!type.returnType().descriptorString().equals("V")) {
            stack.push(other);
        }
    }

    private static Object pop(Deque<Object> stack) {
        if (stack.isEmpty()) {
            throw new IllegalArgumentException("operand stack underflow in " + DRAW + ".init");
        }
        return stack.pop();
    }

    private record Id(String field) {}

    /** A stack added to another, resolved when {@code init} returns. */
    private record Nested(Building stack, boolean conditional) {}

    /** A stack while {@code init} fills it; its entries are those of the stack object, which chained calls return. */
    private static final class Building {
        String field;
        final List<Object> entries = new ArrayList<>();

        Building(String field) {
            this.field = field;
        }

        Stack build(boolean conditional) {
            List<Entry> built = new ArrayList<>();
            for (Object entry : entries) {
                built.add(entry instanceof Nested nested ? nested.stack().build(nested.conditional()) : (Entry) entry);
            }
            return new Stack(field, built, conditional);
        }
    }
}
