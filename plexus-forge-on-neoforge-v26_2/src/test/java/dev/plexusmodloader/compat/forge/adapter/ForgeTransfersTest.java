package dev.plexusmodloader.compat.forge.adapter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import net.minecraftforge.energy.EnergyStorage;
import net.minecraftforge.energy.IEnergyStorage;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.junit.jupiter.api.Test;

/** ADR-0051 170: a Forge handler in NeoForge's transactions. Energy, since items and fluids need the game's registries. */
class ForgeTransfersTest {

    private final EnergyStorage storage = new EnergyStorage(100, 100, 100, 10);
    private final EnergyHandler handler = ForgeTransfers.energy(storage);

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
