package biotech.core.power;

import java.util.UUID;

import biotech.core.power.PowerGrid.Flow;
import biotech.core.power.PowerGrid.Transfer;

/**
 * Evidence of one manual load cut on a single bank. The observer never moves power. A switch-off, broken path
 * or reload loses the observation, just like the physical switch. A low balance alone proves nothing.
 */
public final class TidalRecovery {

    private final PowerGrid grid;
    private final UUID bank;
    private final boolean main;
    private final long lowAt;
    public final long resumeAt;
    private long sequence, balance;
    private boolean low, protectedByOperator;

    public TidalRecovery(PowerGrid grid, UUID bank, ResonanceGuard guard) {
        this.grid = grid;
        this.bank = bank;
        PowerGrid.Balance storage = grid.snapshot().banks.get(bank);
        main = !storage.backup;
        ResonanceGuard.Snapshot limits = guard.snapshot();
        // Round up to the first whole EU at each threshold, including for large non-integral capacities.
        lowAt = Conversion.output(storage.capacity, limits.stopPermille, 999);
        resumeAt = Conversion.output(storage.capacity, limits.resumePermille, 999);
        reset();
    }

    public void reset() {
        low = protectedByOperator = false;
        sequence = grid.lastSequence();
        balance = grid.stored(bank);
    }

    public boolean canProtect() {
        return low && !protectedByOperator
            && grid.connected(bank)
            && grid.pending(bank) == null
            && sequence == grid.lastSequence()
            && balance == grid.stored(bank);
    }

    /** The caller must enforce charging only after this explicit intervention, or reset the observation. */
    public boolean protect() {
        if (!canProtect()) return false;
        protectedByOperator = true;
        return true;
    }

    public boolean protecting() {
        return protectedByOperator;
    }

    /** Call once per verified, settled receipt. Only the first real upward crossing after a cut succeeds. */
    public boolean settled(Transfer transfer) {
        if (!main || !grid.network.equals(transfer.network)
            || !bank.equals(transfer.bank)
            || !grid.connected(bank)
            || grid.pending(bank) != null
            || transfer.sequence != grid.lastSequence()
            || transfer.sequence != sequence + 1) {
            reset();
            return false;
        }
        long before = balance;
        balance = grid.stored(bank);
        sequence = transfer.sequence;
        if (transfer.flow == Flow.SUPPLY && !protectedByOperator && balance > 0) {
            if (transfer.offered > 0 && before >= lowAt && balance < lowAt) low = true;
            return false;
        }
        if (transfer.flow == Flow.CHARGE && protectedByOperator) {
            if (before >= resumeAt || balance < resumeAt) return false;
            reset();
            return true;
        }
        reset();
        return false;
    }
}
