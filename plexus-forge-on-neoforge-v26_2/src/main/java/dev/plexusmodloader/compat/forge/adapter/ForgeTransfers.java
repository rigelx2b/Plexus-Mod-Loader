package dev.plexusmodloader.compat.forge.adapter;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.IntUnaryOperator;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.items.IItemHandler;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

/**
 * Forge's item, fluid and energy handlers as NeoForge's, and NeoForge's as Forge's (ADR-0051 170).
 *
 * <p>Forge's handlers simulate or execute one call; NeoForge's take part in a transaction that may be rolled back. A
 * Forge handler seen through NeoForge's interface therefore only simulates inside a transaction and keeps what was agreed
 * ({@link Agreements}); the calls are made when the outermost transaction commits.
 *
 * <p>A simulated answer holds only for a handler nothing else was agreed with, since Forge's interfaces do not say whether
 * slots, sides or directions share one room. So a transaction agrees one call with each Forge handler, and with each block
 * for each kind (items, fluids, energy) whatever handlers it answers with; asking for more of that same call asks the
 * handler again for the whole amount. Every other call moves nothing until the next transaction.
 *
 * <p>A NeoForge handler seen through Forge's interface runs each call in its own transaction and commits it unless the call
 * is simulated. While another transaction is open a call that is not simulated moves nothing: its caller would keep what
 * a later roll back takes away.
 *
 * <p>Thread: the handler's own, the server thread for a block's.
 */
final class ForgeTransfers {

    private static final System.Logger LOG = System.getLogger(ForgeTransfers.class.getName());

    private ForgeTransfers() {}

    /**
     * The one call a transaction agreed with a Forge handler: how much of what goes in (positive) or comes out (negative).
     */
    private record Agreed(View<?> view, int slot, Object resource, int amount) {}

    /** What a call moves: the kind (items, fluids or energy) and the resource. */
    private record Moved(Class<?> kind, Object resource) {
        static Moved by(Agreed call) {
            return new Moved(call.view().getClass(), call.resource());
        }
    }

    /**
     * What a thread's open transaction agreed with all Forge handlers, made on them when the outermost transaction commits.
     * One journal for all, so that two views of a handler see the same agreements whoever made them, and none outlives the
     * transaction.
     */
    private static final class Agreements extends SnapshotJournal<List<Agreed>> {

        private static final ThreadLocal<Agreements> OF_THREAD = ThreadLocal.withInitial(Agreements::new);

        private List<Agreed> agreed = List.of();
        /**
         * Calls of a committed transaction that are still to be made, the one being made first. A mod may open a
         * transaction while they are made; it must not be promised what one of them is about to move.
         */
        private final Deque<Agreed> unmade = new ArrayDeque<>();

        @Override
        protected List<Agreed> createSnapshot() {
            return agreed;
        }

        @Override
        protected void revertToSnapshot(List<Agreed> snapshot) {
            agreed = snapshot;
        }

        /** Not called again before it returns: NeoForge queues a transaction that is committed meanwhile. */
        @Override
        protected void onRootCommit(List<Agreed> original) {
            // What comes out first: two handlers of one store have the room again for what goes in.
            agreed.stream().filter(call -> call.amount() < 0).forEach(unmade::add);
            agreed.stream().filter(call -> call.amount() > 0).forEach(unmade::add);
            agreed = List.of();
            List<RuntimeException> failures = new ArrayList<>();
            // What did not come out although it was agreed. As much less goes in, or it would be doubled.
            Map<Moved, Integer> missing = new HashMap<>();
            try {
                while (!unmade.isEmpty()) {
                    Agreed call = unmade.element();
                    if (call.amount() < 0) {
                        missing.merge(Moved.by(call), -call.amount() - make(call, failures), Integer::sum);
                    } else {
                        int less = Math.clamp(missing.getOrDefault(Moved.by(call), 0), 0, call.amount());
                        missing.merge(Moved.by(call), -less, Integer::sum);
                        if (less < call.amount()) {
                            make(
                                    new Agreed(call.view(), call.slot(), call.resource(), call.amount() - less),
                                    failures);
                        }
                    }
                    unmade.remove();
                }
            } finally {
                unmade.clear();
            }
            if (!failures.isEmpty()) {
                RuntimeException first = failures.removeFirst();
                failures.forEach(first::addSuppressed);
                throw first;
            }
        }

        /**
         * Makes one call and answers how much it moved. When it throws, the other handlers' calls are still made, as they
         * were agreed to as well; it counts as having moved nothing, since nothing says how far it got.
         */
        private static int make(Agreed call, List<RuntimeException> failures) {
            try {
                return call.view().make(call);
            } catch (RuntimeException e) {
                failures.add(e);
                return 0;
            }
        }

        private void replace(Agreed before, Agreed now, TransactionContext transaction) {
            updateSnapshots(transaction);
            List<Agreed> next = new ArrayList<>(agreed);
            next.remove(before);
            next.add(now);
            agreed = List.copyOf(next);
        }
    }

    /** A Forge handler seen through NeoForge's interface; {@code R} is what its calls move. */
    private abstract static class View<R> {

        /** Answer of {@link #execute}: another resource came out, went back in, and is logged. */
        static final int PUT_BACK = -1;

        /** The Forge handler. */
        private final Object from;
        /** The block that answered with it, or null: a block's handlers for its sides may share one store. */
        private final Object owner;

        View(Object from, Object owner) {
            this.from = Objects.requireNonNull(from, "from");
            this.owner = owner;
        }

        /**
         * The transaction is closed, so a handler that now moves less than it agreed to cannot take the rest back; that is
         * logged, not hidden. Answers how much it moved.
         */
        private int make(Agreed call) {
            int agreedAmount = Math.abs(call.amount());
            int moved = execute(call.slot(), resource(call), call.amount());
            if (moved == PUT_BACK) {
                return 0;
            }
            if (moved != agreedAmount) {
                LOG.log(
                        System.Logger.Level.WARNING,
                        "Forge on NeoForge: {0} agreed to {1} {2} of {3} in slot {4} and moved {5} (ADR-0051 170)",
                        from,
                        call.amount() > 0 ? "take" : "give",
                        agreedAmount,
                        call.resource(),
                        call.slot(),
                        moved);
            }
            return moved;
        }

        /** Logs that the handler gave something else than agreed, and answers {@link #PUT_BACK}. */
        final int gaveAnother(R resource, Object given, int amount, int lost) {
            LOG.log(
                    System.Logger.Level.WARNING,
                    "Forge on NeoForge: {0} gave {1} of {2} instead of {3}; put back all but {4} (ADR-0051 173)",
                    from,
                    amount,
                    given,
                    resource,
                    lost);
            return PUT_BACK;
        }

        /**
         * Moves {@code amount} in (positive) or out (negative) of the Forge handler; how much it moved, or {@link
         * #PUT_BACK}.
         */
        abstract int execute(int slot, R resource, int amount);

        @SuppressWarnings("unchecked")
        final R resource(Agreed call) {
            return (R) call.resource(); // only agree() of a view of the same handler and kind makes it
        }

        /** The amount agreed with {@code slot} of this handler, or 0. */
        final int amount(int slot) {
            Agreed call = at(slot);
            return call == null ? 0 : call.amount();
        }

        final Agreed at(int slot) {
            Agreements all = Agreements.OF_THREAD.get();
            Agreed call = inTheWay(all.agreed);
            if (call == null) {
                call = inTheWay(all.unmade);
                if (call == all.unmade.peek()) {
                    return null; // being made: the handler itself knows how far it is
                }
            }
            return call != null && call.view().from == from && call.slot() == slot ? call : null;
        }

        /** The one of {@code calls} that is with this handler or its block, or null. */
        private Agreed inTheWay(Collection<Agreed> calls) {
            for (Agreed call : calls) {
                View<?> other = call.view();
                if (other.getClass() == getClass() && (other.from == from || owner != null && other.owner == owner)) {
                    return call;
                }
            }
            return null;
        }

        /**
         * Agrees up to {@code amount} more of {@code resource} with {@code slot}, in the direction of {@code sign};
         * {@code simulate} answers how much of a whole amount the handler takes or gives.
         */
        final int agree(
                int slot, R resource, int amount, int sign, TransactionContext transaction, IntUnaryOperator simulate) {
            Agreements all = Agreements.OF_THREAD.get();
            Agreed before = inTheWay(all.agreed);
            if (amount <= 0
                    || inTheWay(all.unmade) != null
                    || before != null
                            && (before.view().from != from
                                    || before.slot() != slot
                                    || Integer.signum(before.amount()) != sign
                                    || !before.resource().equals(resource))) {
                return 0;
            }
            int already = before == null ? 0 : Math.abs(before.amount());
            int whole = (int) Math.min(Integer.MAX_VALUE, (long) already + amount);
            int more = Math.min(amount, simulate.applyAsInt(whole) - already);
            // A mod that opened a transaction while it simulated may have been promised the same with this handler.
            if (more <= 0 || inTheWay(all.agreed) != before) {
                return 0;
            }
            all.replace(before, new Agreed(this, slot, resource, sign * (already + more)), transaction);
            return more;
        }
    }

    /** {@code handler} for NeoForge; {@code owner} is the block that answered with it, or null. */
    static ResourceHandler<ItemResource> items(IItemHandler handler, Object owner) {
        return handler instanceof ItemsForForge view ? view.handler : new ItemsForNeoForge(handler, owner);
    }

    /** {@code handler} for NeoForge; {@code owner} is the block that answered with it, or null. */
    static ResourceHandler<FluidResource> fluids(ForgeFluidHandler handler, Object owner) {
        return handler instanceof FluidsForForge view ? view.handler : new FluidsForNeoForge(handler, owner);
    }

    /** {@code storage} for NeoForge; {@code owner} is the block that answered with it, or null. */
    static EnergyHandler energy(IEnergyStorage storage, Object owner) {
        return storage instanceof EnergyForForge view ? view.handler : new EnergyForNeoForge(storage, owner);
    }

    /** {@code handler} for Forge. */
    static IItemHandler items(ResourceHandler<ItemResource> handler) {
        return handler instanceof ItemsForNeoForge view ? view.handler : new ItemsForForge(handler);
    }

    /** {@code handler} for Forge. */
    static ForgeFluidHandler fluids(ResourceHandler<FluidResource> handler) {
        return handler instanceof FluidsForNeoForge view ? view.handler : new FluidsForForge(handler);
    }

    /** {@code handler} for Forge. */
    static IEnergyStorage energy(EnergyHandler handler) {
        return handler instanceof EnergyForNeoForge view ? view.storage : new EnergyForForge(handler);
    }

    private static final class ItemsForNeoForge extends View<ItemResource> implements ResourceHandler<ItemResource> {

        private final IItemHandler handler;

        ItemsForNeoForge(IItemHandler handler, Object owner) {
            super(handler, owner);
            this.handler = handler;
        }

        @Override
        int execute(int slot, ItemResource resource, int amount) {
            if (amount > 0) {
                return amount
                        - handler.insertItem(slot, resource.toStack(amount), false)
                                .getCount();
            }
            ItemStack out = handler.extractItem(slot, -amount, false);
            if (out.isEmpty() || resource.matches(out)) {
                return out.getCount();
            }
            ItemResource given = ItemResource.of(out);
            int count = out.getCount();
            ItemStack left = handler.insertItem(slot, out, false);
            for (int other = 0; other < handler.getSlots() && !left.isEmpty(); other++) {
                left = handler.insertItem(other, left, false);
            }
            return gaveAnother(resource, given, count, left.getCount());
        }

        @Override
        public int size() {
            return handler.getSlots();
        }

        @Override
        public ItemResource getResource(int slot) {
            ItemStack stack = handler.getStackInSlot(slot);
            Agreed call = at(slot);
            if (stack.isEmpty()) {
                return call == null ? ItemResource.EMPTY : resource(call);
            }
            return getAmountAsLong(slot) == 0 ? ItemResource.EMPTY : ItemResource.of(stack);
        }

        @Override
        public long getAmountAsLong(int slot) {
            return (long) handler.getStackInSlot(slot).getCount() + amount(slot);
        }

        @Override
        public long getCapacityAsLong(int slot, ItemResource resource) {
            int limit = handler.getSlotLimit(slot);
            return resource.isEmpty()
                    ? limit
                    : Math.min(limit, resource.toStack(1).getMaxStackSize());
        }

        @Override
        public boolean isValid(int slot, ItemResource resource) {
            return handler.isItemValid(slot, resource.toStack(1));
        }

        @Override
        public int insert(int slot, ItemResource resource, int amount, TransactionContext transaction) {
            return agree(
                    slot,
                    resource,
                    amount,
                    1,
                    transaction,
                    whole -> whole
                            - handler.insertItem(slot, resource.toStack(whole), true)
                                    .getCount());
        }

        @Override
        public int extract(int slot, ItemResource resource, int amount, TransactionContext transaction) {
            if (!resource.matches(handler.getStackInSlot(slot))) {
                return 0;
            }
            return agree(slot, resource, amount, -1, transaction, whole -> {
                ItemStack out = handler.extractItem(slot, whole, true);
                return resource.matches(out) ? out.getCount() : 0;
            });
        }
    }

    /** Forge's fluid handler chooses the tank itself, so everything agreed counts as one slot. */
    private static final class FluidsForNeoForge extends View<FluidResource> implements ResourceHandler<FluidResource> {

        private final ForgeFluidHandler handler;

        FluidsForNeoForge(ForgeFluidHandler handler, Object owner) {
            super(handler, owner);
            this.handler = handler;
        }

        @Override
        int execute(int slot, FluidResource resource, int amount) {
            FluidStack stack = resource.toStack(Math.abs(amount));
            if (amount > 0) {
                return handler.fill(stack, ForgeFluidHandler.FluidAction.EXECUTE);
            }
            FluidStack out = handler.drain(stack, ForgeFluidHandler.FluidAction.EXECUTE);
            if (out.isEmpty() || resource.matches(out)) {
                return out.getAmount();
            }
            FluidResource given = FluidResource.of(out);
            int drained = out.getAmount();
            return gaveAnother(
                    resource, given, drained, drained - handler.fill(out, ForgeFluidHandler.FluidAction.EXECUTE));
        }

        @Override
        public int size() {
            return handler.getTanks();
        }

        @Override
        public FluidResource getResource(int tank) {
            return FluidResource.of(handler.getFluidInTank(tank));
        }

        @Override
        public long getAmountAsLong(int tank) {
            return handler.getFluidInTank(tank).getAmount();
        }

        @Override
        public long getCapacityAsLong(int tank, FluidResource resource) {
            return handler.getTankCapacity(tank);
        }

        @Override
        public boolean isValid(int tank, FluidResource resource) {
            return handler.isFluidValid(tank, resource.toStack(1));
        }

        @Override
        public int insert(int tank, FluidResource resource, int amount, TransactionContext transaction) {
            return isValid(tank, resource) ? insert(resource, amount, transaction) : 0;
        }

        @Override
        public int insert(FluidResource resource, int amount, TransactionContext transaction) {
            return agree(
                    0,
                    resource,
                    amount,
                    1,
                    transaction,
                    whole -> handler.fill(resource.toStack(whole), ForgeFluidHandler.FluidAction.SIMULATE));
        }

        @Override
        public int extract(int tank, FluidResource resource, int amount, TransactionContext transaction) {
            return resource.matches(handler.getFluidInTank(tank)) ? extract(resource, amount, transaction) : 0;
        }

        @Override
        public int extract(FluidResource resource, int amount, TransactionContext transaction) {
            return agree(0, resource, amount, -1, transaction, whole -> {
                FluidStack out = handler.drain(resource.toStack(whole), ForgeFluidHandler.FluidAction.SIMULATE);
                return resource.matches(out) ? out.getAmount() : 0;
            });
        }
    }

    private static final class EnergyForNeoForge extends View<Boolean> implements EnergyHandler {

        private final IEnergyStorage storage;

        EnergyForNeoForge(IEnergyStorage storage, Object owner) {
            super(storage, owner);
            this.storage = storage;
        }

        @Override
        int execute(int slot, Boolean resource, int amount) {
            return amount > 0 ? storage.receiveEnergy(amount, false) : storage.extractEnergy(-amount, false);
        }

        @Override
        public long getAmountAsLong() {
            return (long) storage.getEnergyStored() + amount(0);
        }

        @Override
        public long getCapacityAsLong() {
            return storage.getMaxEnergyStored();
        }

        @Override
        public int insert(int amount, TransactionContext transaction) {
            return storage.canReceive()
                    ? agree(0, true, amount, 1, transaction, whole -> storage.receiveEnergy(whole, true))
                    : 0;
        }

        @Override
        public int extract(int amount, TransactionContext transaction) {
            return storage.canExtract()
                    ? agree(0, true, amount, -1, transaction, whole -> storage.extractEnergy(whole, true))
                    : 0;
        }
    }

    /** One call of a NeoForge handler in its own transaction. */
    private interface Call {
        int run(TransactionContext transaction);
    }

    private static int run(boolean simulate, Call call) {
        TransactionContext outer = Transaction.getCurrentOpenedTransaction();
        if (outer != null && !simulate) {
            return 0;
        }
        try (Transaction transaction = Transaction.open(outer)) {
            int moved = call.run(transaction);
            if (!simulate) {
                transaction.commit();
            }
            return moved;
        }
    }

    private record ItemsForForge(ResourceHandler<ItemResource> handler) implements IItemHandler {

        @Override
        public int getSlots() {
            return handler.size();
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            ItemResource resource = handler.getResource(slot);
            return resource.isEmpty() ? ItemStack.EMPTY : resource.toStack(handler.getAmountAsInt(slot));
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (stack.isEmpty()) {
                return ItemStack.EMPTY;
            }
            int inserted = run(simulate, open -> handler.insert(slot, ItemResource.of(stack), stack.getCount(), open));
            return inserted == 0 ? stack : stack.copyWithCount(stack.getCount() - inserted);
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            ItemResource resource = handler.getResource(slot);
            if (amount <= 0 || resource.isEmpty()) {
                return ItemStack.EMPTY;
            }
            int most = Math.min(amount, resource.toStack(1).getMaxStackSize());
            int extracted = run(simulate, open -> handler.extract(slot, resource, most, open));
            return extracted == 0 ? ItemStack.EMPTY : resource.toStack(extracted);
        }

        @Override
        public int getSlotLimit(int slot) {
            return handler.getCapacityAsInt(slot, ItemResource.EMPTY);
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return !stack.isEmpty() && handler.isValid(slot, ItemResource.of(stack));
        }
    }

    private record FluidsForForge(ResourceHandler<FluidResource> handler) implements ForgeFluidHandler {

        @Override
        public int getTanks() {
            return handler.size();
        }

        @Override
        public FluidStack getFluidInTank(int tank) {
            FluidResource resource = handler.getResource(tank);
            return resource.isEmpty() ? FluidStack.EMPTY : resource.toStack(handler.getAmountAsInt(tank));
        }

        @Override
        public int getTankCapacity(int tank) {
            return handler.getCapacityAsInt(tank, handler.getResource(tank));
        }

        @Override
        public boolean isFluidValid(int tank, FluidStack stack) {
            return !stack.isEmpty() && handler.isValid(tank, FluidResource.of(stack));
        }

        @Override
        public int fill(FluidStack stack, FluidAction action) {
            return stack.isEmpty()
                    ? 0
                    : run(action.simulate(), open -> handler.insert(FluidResource.of(stack), stack.getAmount(), open));
        }

        @Override
        public FluidStack drain(FluidStack stack, FluidAction action) {
            if (stack.isEmpty()) {
                return FluidStack.EMPTY;
            }
            FluidResource resource = FluidResource.of(stack);
            int drained = run(action.simulate(), open -> handler.extract(resource, stack.getAmount(), open));
            return drained == 0 ? FluidStack.EMPTY : resource.toStack(drained);
        }

        @Override
        public FluidStack drain(int maxDrain, FluidAction action) {
            for (int tank = 0; tank < handler.size(); tank++) {
                FluidResource resource = handler.getResource(tank);
                if (!resource.isEmpty() && maxDrain > 0) {
                    FluidStack drained = drain(resource.toStack(maxDrain), action);
                    if (!drained.isEmpty()) {
                        return drained;
                    }
                }
            }
            return FluidStack.EMPTY;
        }
    }

    private record EnergyForForge(EnergyHandler handler) implements IEnergyStorage {

        @Override
        public int receiveEnergy(int amount, boolean simulate) {
            return amount <= 0 ? 0 : run(simulate, open -> handler.insert(amount, open));
        }

        @Override
        public int extractEnergy(int amount, boolean simulate) {
            return amount <= 0 ? 0 : run(simulate, open -> handler.extract(amount, open));
        }

        @Override
        public int getEnergyStored() {
            return handler.getAmountAsInt();
        }

        @Override
        public int getMaxEnergyStored() {
            return handler.getCapacityAsInt();
        }

        /** NeoForge has no such question: yes when a simulated call moves some, or when there is nothing to move. */
        @Override
        public boolean canExtract() {
            return handler.getAmountAsLong() == 0 || extractEnergy(1, true) > 0;
        }

        @Override
        public boolean canReceive() {
            return handler.getAmountAsLong() >= handler.getCapacityAsLong() || receiveEnergy(1, true) > 0;
        }
    }
}
