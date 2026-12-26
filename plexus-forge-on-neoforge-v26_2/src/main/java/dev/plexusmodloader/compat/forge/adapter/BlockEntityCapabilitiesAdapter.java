package dev.plexusmodloader.compat.forge.adapter;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityDispatcher;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.event.ForgeEventFactory;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

/**
 * Forge's capabilities on block entities (ADR-0051 170), kept as {@link EntityCapabilitiesAdapter} keeps an entity's. The
 * Forge mods' calls of {@code BlockEntity.getCapability}, {@code invalidateCaps} and {@code reviveCaps} come here ({@code
 * ForgeMemberCalls}), and {@code ForgeBlockEntityCapabilityRules} calls this class where MinecraftForge's patched {@code
 * BlockEntity} saves, loads and invalidates them.
 *
 * <p>Items, fluids and energy cross between the loaders ({@link ForgeTransfers}):
 *
 * <ul>
 *   <li>a Forge mod that asks any block entity for one of Forge's three capabilities gets what a Forge mod attached, or
 *       else what NeoForge's lookup answers for that block, vanilla's containers among them;
 *   <li>NeoForge's lookup of a block entity finds what a Forge mod attached to it, or its class's own Forge {@code
 *       getCapability} answers, when no NeoForge provider answered before.
 * </ul>
 *
 * <p>Thread: the block entity's own.
 */
public final class BlockEntityCapabilitiesAdapter implements ForgeAdapter {

    private static final String KEY = "ForgeCaps";

    private static final AttachmentType<Attached> ATTACHMENT =
            AttachmentType.builder(holder -> new Attached()).build();

    /**
     * The methods a Forge mod's block entity class overrides, or null for each it does not. NeoForge's {@code BlockEntity}
     * has none of them, so whichever is there is the mod's.
     */
    private record Overrides(Method getCapability, Method invalidateCaps, Method reviveCaps) {
        static Overrides of(Class<?> type) {
            return new Overrides(
                    method(type, "getCapability", Capability.class, Direction.class),
                    method(type, "invalidateCaps"),
                    method(type, "reviveCaps"));
        }

        private static Method method(Class<?> type, String name, Class<?>... parameters) {
            try {
                Method method = type.getMethod(name, parameters);
                // Many mods' block entity classes are not public. FML opens every package of a mod.
                method.setAccessible(true);
                return method;
            } catch (NoSuchMethodException e) {
                return null;
            }
        }
    }

    private static final ClassValue<Overrides> OVERRIDES = new ClassValue<>() {
        @Override
        protected Overrides computeValue(Class<?> type) {
            return Overrides.of(type);
        }
    };

    /** A lookup's side: Forge and NeoForge both take null for none. */
    private record Asked(Object capability, Direction side) {}

    /** What was handed out for one capability and side, kept while the other loader's handler stays the same. */
    private record Handed(Object from, Object view) {}

    /** A block entity's capabilities, and whether they are valid, as in Forge's {@code CapabilityProvider}. */
    private static final class Attached {
        /** Whether the attach event was sent. */
        private boolean gathered;

        private CapabilityDispatcher capabilities;
        private boolean valid = true;
        /**
         * The mod's overrides that run now. A mod's {@code super} call and its call of another block entity both come to
         * this class; inside the override it is the {@code super} call, which must not run the override again.
         */
        private final Set<Object> running = new HashSet<>();

        private final Map<Asked, Handed> toForge = new HashMap<>();
        private final Map<Asked, Handed> toNeoForge = new HashMap<>();
    }

    @Override
    public void install(AdapterHost host) {
        // Last, so that a NeoForge provider of the same block answers first.
        host.mod().addListener(EventPriority.LOWEST, false, RegisterCapabilitiesEvent.class, event -> {
            for (BlockEntityType<?> type : BuiltInRegistries.BLOCK_ENTITY_TYPE) {
                register(event, type);
            }
        });
    }

    private static <T extends BlockEntity> void register(RegisterCapabilitiesEvent event, BlockEntityType<T> type) {
        event.registerBlockEntity(
                Capabilities.Item.BLOCK,
                type,
                (block, side) -> toNeoForge(block, ForgeCapabilities.ITEM_HANDLER, side, ForgeTransfers::items));
        event.registerBlockEntity(
                Capabilities.Fluid.BLOCK,
                type,
                (block, side) -> toNeoForge(block, fluidCapability(), side, ForgeTransfers::fluids));
        event.registerBlockEntity(
                Capabilities.Energy.BLOCK,
                type,
                (block, side) -> toNeoForge(block, ForgeCapabilities.ENERGY, side, ForgeTransfers::energy));
    }

    /** Forge's fluid capability; Forge mods attach {@link ForgeFluidHandler}s to it, not Forge's own interface. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Capability<ForgeFluidHandler> fluidCapability() {
        return (Capability) ForgeCapabilities.FLUID_HANDLER;
    }

    /**
     * What Forge mods answer for {@code block}: its class's own {@code getCapability}, or, without one and inside it, what
     * they attached. Never NeoForge's lookup, which asks this.
     */
    @SuppressWarnings("unchecked")
    private static <T> LazyOptional<T> own(BlockEntity block, Capability<T> capability, Direction side) {
        Method override = OVERRIDES.get(block.getClass()).getCapability();
        Set<Object> running = data(block).running;
        Asked asked = new Asked(capability, side);
        if (override == null || !running.add(asked)) {
            return attached(block, capability, side);
        }
        try {
            return (LazyOptional<T>) call(override, block, capability, side);
        } finally {
            running.remove(asked);
        }
    }

    private static Object call(Method method, BlockEntity block, Object... arguments) {
        try {
            return method.invoke(block, arguments);
        } catch (InvocationTargetException e) {
            switch (e.getCause()) {
                case RuntimeException unchecked -> throw unchecked;
                case Error error -> throw error;
                default ->
                    throw new IllegalStateException(
                            block.getClass().getName() + "." + method.getName() + " failed", e.getCause());
            }
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(
                    block.getClass().getName() + "." + method.getName() + " cannot be called", e);
        }
    }

    @SuppressWarnings("unchecked")
    private static <F, N> N toNeoForge(
            BlockEntity block, Capability<F> capability, Direction side, BiFunction<F, Object, N> view) {
        if (OVERRIDES.get(block.getClass()).getCapability() == null
                && !AttachCapabilitiesEvent.BlockEntities.BUS.hasListeners()) {
            return null;
        }
        LazyOptional<F> found = own(block, capability, side);
        F handler = found.orElse(null);
        if (handler == null) {
            return null;
        }
        // The block goes with its handlers: those of its sides may share one store (ForgeTransfers).
        Handed handed = data(block)
                .toNeoForge
                .compute(
                        new Asked(capability, side),
                        (asked, before) -> before != null && before.from() == handler
                                ? before
                                : new Handed(handler, view.apply(handler, block)));
        return (N) handed.view();
    }

    /**
     * What is attached to {@code block}. The event that asks mods for their capabilities is sent at the first use, after
     * the empty data is stored: a listener that asks {@code block} for a capability is told there is none yet, as on
     * MinecraftForge. Sent while the data is made, the event would start again at every such question.
     */
    private static Attached data(BlockEntity block) {
        Attached attached = block.getData(ATTACHMENT);
        if (!attached.gathered) {
            attached.gathered = true;
            if (AttachCapabilitiesEvent.BlockEntities.BUS.hasListeners()) {
                attached.capabilities = ForgeEventFactory.gatherCapabilities(
                        AttachCapabilitiesEvent.BlockEntities.BUS.fire(
                                new AttachCapabilitiesEvent.BlockEntities(block)),
                        null);
            }
        }
        return attached;
    }

    /** What Forge mods attached to {@code block}. */
    private static <T> LazyOptional<T> attached(BlockEntity block, Capability<T> capability, Direction side) {
        Attached attached = data(block);
        return attached.valid && attached.capabilities != null
                ? attached.capabilities.getCapability(capability, side)
                : LazyOptional.empty();
    }

    public static <T> LazyOptional<T> getCapability(BlockEntity block, Capability<T> capability) {
        return getCapability(block, capability, null);
    }

    public static <T> LazyOptional<T> getCapability(BlockEntity block, Capability<T> capability, Direction side) {
        Attached attached = data(block);
        if (attached.running.contains(new Asked(capability, side))) {
            return attached(block, capability, side);
        }
        LazyOptional<T> found = own(block, capability, side);
        if (found.isPresent() || block.getLevel() == null || !attached.valid) {
            return found;
        }
        if (capability == ForgeCapabilities.ITEM_HANDLER) {
            return toForge(block, capability, side, Capabilities.Item.BLOCK, ForgeTransfers::items);
        }
        if (capability == ForgeCapabilities.FLUID_HANDLER) {
            return toForge(block, capability, side, Capabilities.Fluid.BLOCK, ForgeTransfers::fluids);
        }
        if (capability == ForgeCapabilities.ENERGY) {
            return toForge(block, capability, side, Capabilities.Energy.BLOCK, ForgeTransfers::energy);
        }
        return found;
    }

    @SuppressWarnings("unchecked")
    private static <T, N> LazyOptional<T> toForge(
            BlockEntity block,
            Capability<T> capability,
            Direction side,
            BlockCapability<N, Direction> neoForge,
            Function<N, Object> view) {
        N handler = block.getLevel().getCapability(neoForge, block.getBlockPos(), block.getBlockState(), block, side);
        Map<Asked, Handed> toForge = data(block).toForge;
        Asked asked = new Asked(capability, side);
        Handed before = toForge.get(asked);
        if (before != null) {
            if (before.from() == handler) {
                return (LazyOptional<T>) before.view();
            }
            toForge.remove(asked);
            ((LazyOptional<?>) before.view()).invalidate();
        }
        if (handler == null) {
            return LazyOptional.empty();
        }
        Object forge = view.apply(handler);
        LazyOptional<Object> optional = LazyOptional.of(() -> forge);
        toForge.put(asked, new Handed(handler, optional));
        return (LazyOptional<T>) optional;
    }

    public static void invalidateCaps(BlockEntity block) {
        Attached attached = data(block);
        if (ranOverride(block, attached, OVERRIDES.get(block.getClass()).invalidateCaps())) {
            return;
        }
        attached.valid = false;
        attached.toForge.values().forEach(handed -> ((LazyOptional<?>) handed.view()).invalidate());
        attached.toForge.clear();
        attached.toNeoForge.clear();
        if (attached.capabilities != null) {
            attached.capabilities.invalidate();
        }
    }

    public static void reviveCaps(BlockEntity block) {
        Attached attached = data(block);
        if (!ranOverride(block, attached, OVERRIDES.get(block.getClass()).reviveCaps())) {
            attached.valid = true;
        }
    }

    /** Runs the mod's {@code override}, unless there is none or this call comes from it. */
    private static boolean ranOverride(BlockEntity block, Attached attached, Method override) {
        if (override == null || !attached.running.add(override.getName())) {
            return false;
        }
        try {
            call(override, block);
            return true;
        } finally {
            attached.running.remove(override.getName());
        }
    }

    /** At the start of {@code BlockEntity.setRemoved()}; one that no Forge mod asked for has nothing to invalidate. */
    public static void removed(BlockEntity block) {
        if (block.hasData(ATTACHMENT) || OVERRIDES.get(block.getClass()).invalidateCaps() != null) {
            invalidateCaps(block);
        }
    }

    /** At the start of {@code BlockEntity.saveAdditional}. */
    public static void save(BlockEntity block, ValueOutput output) {
        if (!AttachCapabilitiesEvent.BlockEntities.BUS.hasListeners() || block.getLevel() == null) {
            return;
        }
        CapabilityDispatcher capabilities = data(block).capabilities;
        if (capabilities != null) {
            CompoundTag saved = capabilities.serializeNBT(block.getLevel().registryAccess());
            if (!saved.isEmpty()) {
                output.store(KEY, CompoundTag.CODEC, saved);
            }
        }
    }

    /** At the start of {@code BlockEntity.loadAdditional}. */
    public static void load(BlockEntity block, ValueInput input) {
        if (!AttachCapabilitiesEvent.BlockEntities.BUS.hasListeners()) {
            return;
        }
        input.read(KEY, CompoundTag.CODEC).ifPresent(saved -> {
            CapabilityDispatcher capabilities = data(block).capabilities;
            if (capabilities != null) {
                capabilities.deserializeNBT(input.lookup(), saved);
            }
        });
    }
}
