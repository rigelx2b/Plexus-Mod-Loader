package dev.plexusmodloader.compat.forge.adapter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import net.minecraftforge.energy.EnergyStorage;
import net.minecraftforge.energy.IEnergyStorage;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.energy.SimpleEnergyHandler;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.junit.jupiter.api.Test;

/** ADR-0051 170: a Forge handler in NeoForge's transactions. Energy, since items and fluids need the game's
 * registries; the scenario forgeOnNeoForgeCapabilities moves items. */
class ForgeTransfersTest {

    private final EnergyStorage storage = new EnergyStorage(100, 100, 100, 10);
    private final EnergyHandler handler = ForgeTransfers.energy(storage, null);

    @Test
    void aRolledBackTransactionLeavesTheForgeStorageAlone() {
        try (Transaction transaction = Transaction.openRoot()) {
            assertEquals(50, handler.insert(50, transaction));
            assertEquals(60, handler.getAmountAsLong());
            assertEquals(10, storage.getEnergyStored());
        }
        assertEquals(10, storage.getEnergyStored());
        assertEquals(10, handler.getAmountAsLong());
    }

    @Test
    void aCommittedTransactionFillsIt() {
        try (Transaction transaction = Transaction.openRoot()) {
            assertEquals(50, handler.insert(50, transaction));
            transaction.commit();
        }
        assertEquals(60, storage.getEnergyStored());
        assertEquals(60, handler.getAmountAsLong());
    }

    @Test
    void twoInsertsAreNotPromisedTheSameRoom() {
        try (Transaction transaction = Transaction.openRoot()) {
            assertEquals(60, handler.insert(60, transaction));
            assertEquals(30, handler.insert(60, transaction));
            assertEquals(0, handler.insert(1, transaction));
            transaction.commit();
        }
        assertEquals(100, storage.getEnergyStored());
    }

    @Test
    void aNestedRollbackKeepsWhatTheOuterTransactionAgreed() {
        try (Transaction outer = Transaction.openRoot()) {
            assertEquals(20, handler.insert(20, outer));
            try (Transaction inner = Transaction.open(outer)) {
                assertEquals(40, handler.insert(40, inner));
            }
            assertEquals(30, handler.getAmountAsLong());
            outer.commit();
        }
        assertEquals(30, storage.getEnergyStored());
    }

    @Test
    void aNeoForgeHandlerSeenByForgeSimulatesAndExecutes() {
        // A view of a view is the first handler itself; a handler of NeoForge's own is wrapped.
        assertSame(storage, ForgeTransfers.energy(handler));
        IEnergyStorage forge = ForgeTransfers.energy(new Delegating(handler));
        assertEquals(40, forge.receiveEnergy(40, true));
        assertEquals(10, storage.getEnergyStored());
        assertEquals(40, forge.receiveEnergy(40, false));
        assertEquals(50, storage.getEnergyStored());
        assertEquals(50, forge.extractEnergy(80, false));
        assertEquals(0, storage.getEnergyStored());
    }

    @Test
    void twoViewsOfOneStorageShareWhatIsAgreed() {
        EnergyHandler otherSide = ForgeTransfers.energy(storage, null);
        try (Transaction transaction = Transaction.openRoot()) {
            assertEquals(60, handler.insert(60, transaction));
            assertEquals(70, otherSide.getAmountAsLong());
            assertEquals(30, otherSide.insert(60, transaction));
            assertEquals(0, otherSide.extract(1, transaction));
            transaction.commit();
        }
        assertEquals(100, storage.getEnergyStored());
    }

    @Test
    void twoStoragesOfOneBlockAreNotBothAsked() {
        // As a block's own wrapper for each side, around one store.
        Object block = new Object();
        EnergyHandler top = ForgeTransfers.energy(new Side(storage), block);
        EnergyHandler bottom = ForgeTransfers.energy(new Side(storage), block);
        try (Transaction transaction = Transaction.openRoot()) {
            assertEquals(90, top.insert(100, transaction));
            assertEquals(0, bottom.insert(100, transaction));
            transaction.commit();
        }
        assertEquals(100, storage.getEnergyStored());
        try (Transaction transaction = Transaction.openRoot()) {
            assertEquals(100, bottom.extract(100, transaction));
            assertEquals(0, top.extract(100, transaction));
            transaction.commit();
        }
        assertEquals(0, storage.getEnergyStored());
    }

    @Test
    void aStorageGivesAgainOnceTheTransactionThatAskedItIsRolledBack() {
        try (Transaction outer = Transaction.openRoot()) {
            try (Transaction inner = Transaction.open(outer)) {
                assertEquals(10, handler.extract(10, inner));
            }
            assertEquals(5, handler.insert(5, outer));
        }
        try (Transaction transaction = Transaction.openRoot()) {
            assertEquals(10, handler.extract(10, transaction));
        }
        assertEquals(10, storage.getEnergyStored());
    }

    @Test
    void energyBetweenTwoStoragesIsNeitherLostNorMade() {
        EnergyStorage to = new EnergyStorage(7, 7, 7, 0);
        try (Transaction transaction = Transaction.openRoot()) {
            int moved = ForgeTransfers.energy(to, null).insert(handler.extract(5, transaction), transaction);
            assertEquals(5, moved);
            transaction.commit();
        }
        assertEquals(5, storage.getEnergyStored());
        assertEquals(5, to.getEnergyStored());
    }

    @Test
    void aStorageThatThrowsDoesNotStopTheOthersAgreedCalls() {
        IEnergyStorage broken = new EnergyStorage(100) {
            @Override
            public int receiveEnergy(int amount, boolean simulate) {
                if (!simulate) {
                    throw new IllegalStateException("broken");
                }
                return amount;
            }
        };
        RuntimeException thrown;
        try (Transaction transaction = Transaction.openRoot()) {
            assertEquals(5, ForgeTransfers.energy(broken, null).insert(5, transaction));
            assertEquals(20, handler.insert(20, transaction));
            thrown = assertThrows(RuntimeException.class, transaction::commit);
        }
        assertEquals("broken", thrown.getCause().getMessage());
        assertEquals(30, storage.getEnergyStored());
    }

    @Test
    void aForgeCallInAnOpenTransactionOnlySimulates() {
        SimpleEnergyHandler neoForge = new SimpleEnergyHandler(100, 100, 100, 50);
        IEnergyStorage forge = ForgeTransfers.energy(neoForge);
        try (Transaction transaction = Transaction.openRoot()) {
            assertEquals(20, neoForge.insert(20, transaction));
            assertEquals(30, forge.receiveEnergy(40, true));
            assertEquals(0, forge.receiveEnergy(40, false), "a roll back would take back what the caller gave away");
            assertEquals(0, forge.extractEnergy(40, false), "a roll back would put back what the caller keeps");
        }
        assertEquals(50, neoForge.getAmountAsLong());
        assertEquals(40, forge.receiveEnergy(40, false));
        assertEquals(90, neoForge.getAmountAsLong());
    }

    @Test
    void aTransactionOpenedWhileTheCallsAreMadeIsNotPromisedWhatTheyAreAboutToMove() {
        EnergyStorage to = new EnergyStorage(100);
        EnergyHandler target = ForgeTransfers.energy(to, null);
        int[] again = {-1, -1};
        // As a machine that passes energy on as soon as its own store changes.
        IEnergyStorage from = new Changing(new EnergyStorage(100, 100, 100, 80), () -> {
            try (Transaction transaction = Transaction.openRoot()) {
                again[0] = (int) target.getAmountAsLong();
                again[1] = target.insert(80, transaction);
                transaction.commit();
            }
        });
        try (Transaction transaction = Transaction.openRoot()) {
            assertEquals(80, target.insert(ForgeTransfers.energy(from, null).extract(80, transaction), transaction));
            transaction.commit();
        }
        assertEquals(80, again[0], "what is about to go in is shown");
        assertEquals(0, again[1], "and its room is not promised again");
        assertEquals(80, to.getEnergyStored());
        try (Transaction transaction = Transaction.openRoot()) {
            assertEquals(20, target.insert(80, transaction));
        }
    }

    @Test
    void whatATransactionOpenedWhileTheCallsAreMadeAgreesIsMadeAfterThem() {
        EnergyStorage other = new EnergyStorage(100);
        IEnergyStorage first = new Changing(new EnergyStorage(100), () -> {
            try (Transaction transaction = Transaction.openRoot()) {
                assertEquals(7, ForgeTransfers.energy(other, null).insert(7, transaction));
                transaction.commit();
            }
        });
        try (Transaction transaction = Transaction.openRoot()) {
            assertEquals(5, ForgeTransfers.energy(first, null).insert(5, transaction));
            transaction.commit();
        }
        assertEquals(5, first.getEnergyStored());
        assertEquals(7, other.getEnergyStored());
    }

    /** Runs {@code change} each time energy went in or out. */
    private record Changing(IEnergyStorage of, Runnable change) implements IEnergyStorage {
        @Override
        public int receiveEnergy(int amount, boolean simulate) {
            int moved = of.receiveEnergy(amount, simulate);
            if (!simulate) {
                change.run();
            }
            return moved;
        }

        @Override
        public int extractEnergy(int amount, boolean simulate) {
            int moved = of.extractEnergy(amount, simulate);
            if (!simulate) {
                change.run();
            }
            return moved;
        }

        @Override
        public int getEnergyStored() {
            return of.getEnergyStored();
        }

        @Override
        public int getMaxEnergyStored() {
            return of.getMaxEnergyStored();
        }

        @Override
        public boolean canExtract() {
            return of.canExtract();
        }

        @Override
        public boolean canReceive() {
            return of.canReceive();
        }
    }

    @Test
    void whatDoesNotComeOutDoesNotGoInEither() {
        IEnergyStorage promisesTooMuch = new EnergyStorage(100, 100, 100, 50) {
            @Override
            public int extractEnergy(int amount, boolean simulate) {
                return super.extractEnergy(simulate ? amount : Math.min(amount, 20), simulate);
            }
        };
        EnergyStorage to = new EnergyStorage(100);
        try (Transaction transaction = Transaction.openRoot()) {
            // Put in before it is taken out: the order in the transaction does not matter.
            assertEquals(50, ForgeTransfers.energy(to, null).insert(50, transaction));
            assertEquals(50, ForgeTransfers.energy(promisesTooMuch, null).extract(50, transaction));
            transaction.commit();
        }
        assertEquals(30, promisesTooMuch.getEnergyStored());
        assertEquals(20, to.getEnergyStored());
    }

    @Test
    void aStorageThatThrowsInsteadOfGivingDoublesNothing() {
        IEnergyStorage broken = new EnergyStorage(100, 100, 100, 50) {
            @Override
            public int extractEnergy(int amount, boolean simulate) {
                if (!simulate) {
                    throw new IllegalStateException("broken");
                }
                return super.extractEnergy(amount, true);
            }
        };
        EnergyStorage to = new EnergyStorage(100);
        try (Transaction transaction = Transaction.openRoot()) {
            assertEquals(50, ForgeTransfers.energy(broken, null).extract(50, transaction));
            assertEquals(10, handler.extract(10, transaction));
            assertEquals(60, ForgeTransfers.energy(to, null).insert(60, transaction));
            assertThrows(RuntimeException.class, transaction::commit);
        }
        assertEquals(50, broken.getEnergyStored());
        assertEquals(0, storage.getEnergyStored());
        assertEquals(10, to.getEnergyStored(), "only what the other storage gave");
    }

    @Test
    void aTransactionOpenedWhileAStorageSimulatesIsNotPromisedTheSameRoom() {
        EnergyStorage real = new EnergyStorage(100);
        EnergyHandler[] view = new EnergyHandler[1];
        int[] inner = {0};
        IEnergyStorage asking = new Side(real) {
            private boolean asked;

            @Override
            public int receiveEnergy(int amount, boolean simulate) {
                int answer = super.receiveEnergy(amount, simulate);
                if (simulate && !asked) {
                    asked = true;
                    try (Transaction transaction = Transaction.open(Transaction.getCurrentOpenedTransaction())) {
                        inner[0] = view[0].insert(100, transaction);
                        transaction.commit();
                    }
                }
                return answer;
            }
        };
        view[0] = ForgeTransfers.energy(asking, null);
        int outer;
        try (Transaction transaction = Transaction.openRoot()) {
            outer = view[0].insert(100, transaction);
            transaction.commit();
        }
        assertEquals(100, real.getEnergyStored());
        assertEquals(100, inner[0] + outer);
    }

    private static class Side implements IEnergyStorage {

        private final IEnergyStorage of;

        Side(IEnergyStorage of) {
            this.of = of;
        }

        @Override
        public int receiveEnergy(int amount, boolean simulate) {
            return of.receiveEnergy(amount, simulate);
        }

        @Override
        public int extractEnergy(int amount, boolean simulate) {
            return of.extractEnergy(amount, simulate);
        }

        @Override
        public int getEnergyStored() {
            return of.getEnergyStored();
        }

        @Override
        public int getMaxEnergyStored() {
            return of.getMaxEnergyStored();
        }

        @Override
        public boolean canExtract() {
            return of.canExtract();
        }

        @Override
        public boolean canReceive() {
            return of.canReceive();
        }
    }

    private record Delegating(EnergyHandler to) implements EnergyHandler {
        @Override
        public long getAmountAsLong() {
            return to.getAmountAsLong();
        }

        @Override
        public long getCapacityAsLong() {
            return to.getCapacityAsLong();
        }

        @Override
        public int insert(int amount, net.neoforged.neoforge.transfer.transaction.TransactionContext transaction) {
            return to.insert(amount, transaction);
        }

        @Override
        public int extract(int amount, net.neoforged.neoforge.transfer.transaction.TransactionContext transaction) {
            return to.extract(amount, transaction);
        }
    }
}
