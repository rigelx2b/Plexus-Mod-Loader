package dev.plexusmodloader.compat.forge.adapter;

import java.util.ArrayList;
import java.util.List;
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
 * ({@link Pending}); the calls are made when the outermost transaction commits. What one slot or tank agreed to is asked
 * again as a whole with each further call, so two calls cannot be promised the same room. A slot that was filled in a
 * transaction gives nothing back in the same one, and the other way round: the handler cannot simulate that.
 *
 * <p>A NeoForge handler seen through Forge's interface runs each call in its own transaction, nested in the open one if
 * there is one, and commits it unless the call is simulated.
 *
 * <p>Thread: the handler's own, the server thread for a block's.
 */
final class ForgeTransfers {

    private static final System.Logger LOG = System.getLogger(ForgeTransfers.class.getName());

    private ForgeTransfers() {}

    /** The one call a transaction agreed with a slot: how much of what goes in (positive) or comes out (negative). */
    private record Agreed<R>(int slot, R resource, int amount) {}

    /** What the open transaction agreed with a Forge handler, made on it when the outermost transaction commits. */
    private abstract static class Pending<R> extends SnapshotJournal<List<Agreed<R>>> {

        private List<Agreed<R>> agreed = List.of();

        @Override
        protected List<Agreed<R>> createSnapshot() {
            return agreed;
        }

        @Override
        protected void revertToSnapshot(List<Agreed<R>> snapshot) {
            agreed = snapshot;
        }

        @Override
        protected void onRootCommit(List<Agreed<R>> original) {
            List<Agreed<R>> calls = agreed;
            agreed = List.of();
            // What comes out first: a handler with one room for all slots has the room again for what goes in.
            calls.stream().filter(call -> call.amount() < 0).forEach(this::make);
            calls.stream().filter(call -> call.amount() > 0).forEach(this::make);
        }

        /**
         * The transaction is closed, so a handler that now moves less than it agreed to (slots that share one room) cannot
         * take the rest back; that is logged, not hidden.
         */
        private void make(Agreed<R> call) {
            int agreedAmount = Math.abs(call.amount());
            int moved = execute(call);
            if (moved != agreedAmount) {
                LOG.log(
                        System.Logger.Level.WARNING,
                        "Forge on NeoForge: {0} agreed to {1} {2} of {3} in slot {4} and moved {5} (ADR-0051 170)",
                        this,
                        call.amount() > 0 ? "take" : "give",
                        agreedAmount,
                        call.resource(),
                        call.slot(),
                        moved);
            }
        }

        /** Makes {@code call} on the Forge handler; how much it moved. */
        abstract int execute(Agreed<R> call);

        /** The amount agreed with {@code slot}, or 0. */
        int amount(int slot) {
            Agreed<R> call = at(slot);
            return call == null ? 0 : call.amount();
        }

        Agreed<R> at(int slot) {
            for (Agreed<R> call : agreed) {
                if (call.slot() == slot) {
                    return call;
                }
            }
            return null;
        }

        /**
         * Agrees up to {@code amount} more of {@code resource} with {@code slot}, in the direction of {@code sign};
         * {@code simulate} answers how much of a whole amount the handler takes or gives.
         */
        int agree(
                int slot, R resource, int amount, int sign, TransactionContext transaction, IntUnaryOperator simulate) {
            Agreed<R> before = at(slot);
            if (amount <= 0
                    || before != null
                            && (Integer.signum(before.amount()) != sign
                                    || !before.resource().equals(resource))) {
                return 0;
            }
            int already = before == null ? 0 : Math.abs(before.amount());
            int whole = (int) Math.min(Integer.MAX_VALUE, (long) already + amount);
            int more = Math.min(amount, simulate.applyAsInt(whole) - already);
            if (more <= 0) {
                return 0;
            }
            updateSnapshots(transaction);
            List<Agreed<R>> next = new ArrayList<>(agreed);
            next.remove(before);
            next.add(new Agreed<>(slot, resource, sign * (already + more)));
            agreed = List.copyOf(next);
            return more;
        }
    }

    /** {@code handler} for NeoForge. */
    static ResourceHandler<ItemResource> items(IItemHandler handler) {
        return handler instanceof ItemsForForge view ? view.handler : new ItemsForNeoForge(handler);
    }

    /** {@code handler} for NeoForge. */
    static ResourceHandler<FluidResource> fluids(ForgeFluidHandler handler) {
        return handler instanceof FluidsForForge view ? view.handler : new FluidsForNeoForge(handler);
    }

    /** {@code storage} for NeoForge. */
    static EnergyHandler energy(IEnergyStorage storage) {
        return storage instanceof EnergyForForge view ? view.handler : new EnergyForNeoForge(storage);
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

    private static final class ItemsForNeoForge extends Pending<ItemResource> implements ResourceHandler<ItemResource> {

        private final IItemHandler handler;

        ItemsForNeoForge(IItemHandler handler) {
            this.handler = handler;
        }

        @Override
        int execute(Agreed<ItemResource> call) {
            return call.amount() > 0
                    ? call.amount()
                            - handler.insertItem(call.slot(), call.resource().toStack(call.amount()), false)
                                    .getCount()
                    : handler.extractItem(call.slot(), -call.amount(), false).getCount();
        }

        @Override
        public int size() {
            return handler.getSlots();
        }

        @Override
        public ItemResource getResource(int slot) {
            ItemStack stack = handler.getStackInSlot(slot);
            Agreed<ItemResource> call = at(slot);
            if (stack.isEmpty()) {
                return call == null ? ItemResource.EMPTY : call.resource();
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
    private static final class FluidsForNeoForge extends Pending<FluidResource>
            implements ResourceHandler<FluidResource> {

        private final ForgeFluidHandler handler;

        FluidsForNeoForge(ForgeFluidHandler handler) {
            this.handler = handler;
        }

        @Override
        int execute(Agreed<FluidResource> call) {
            FluidStack stack = call.resource().toStack(Math.abs(call.amount()));
            return call.amount() > 0
                    ? handler.fill(stack, ForgeFluidHandler.FluidAction.EXECUTE)
                    : handler.drain(stack, ForgeFluidHandler.FluidAction.EXECUTE)
                            .getAmount();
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
            return agree(
                    0,
                    resource,
                    amount,
                    -1,
                    transaction,
                    whole -> handler.drain(resource.toStack(whole), ForgeFluidHandler.FluidAction.SIMULATE)
                            .getAmount());
        }
    }

    private static final class EnergyForNeoForge extends Pending<Boolean> implements EnergyHandler {

        private final IEnergyStorage storage;

        EnergyForNeoForge(IEnergyStorage storage) {
            this.storage = storage;
        }

        @Override
        int execute(Agreed<Boolean> call) {
            return call.amount() > 0
                    ? storage.receiveEnergy(call.amount(), false)
                    : storage.extractEnergy(-call.amount(), false);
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
        try (Transaction transaction = Transaction.open(Transaction.getCurrentOpenedTransaction())) {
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
