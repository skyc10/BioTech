package biotech.core.industry.corridor;

import static biotech.core.industry.corridor.BatchPath.logicalId;

import java.util.UUID;
import java.util.function.Supplier;

import biotech.core.industry.IndustryLedger;
import biotech.core.industry.IndustryLedger.Result;

/** A single local valve with two rule keys. The old input buffer is dedicated to this valve. */
public final class SeasonValve {

    public static final int VERSION = 1;

    private String active;
    private String standby;
    private long revision;

    public SeasonValve(String active, String standby) {
        this.active = logicalId(active);
        this.standby = logicalId(standby);
        if (active.equals(standby)) throw new IllegalArgumentException("Identical feed rules");
    }

    public static SeasonValve restore(int version, String active, String standby, long revision) {
        if (version != VERSION || revision < 0) throw new IllegalArgumentException("Invalid valve record");
        SeasonValve restored = new SeasonValve(active, standby);
        restored.revision = revision;
        return restored;
    }

    public String active() {
        return active;
    }

    public String standby() {
        return standby;
    }

    public long revision() {
        return revision;
    }

    /**
     * Run on the owning thread while both buffers are available. Save both ledgers and the valve together.
     * A pending reservation must finish or be cancelled by its owner. A blocked change never releases it.
     */
    public Result flip(long expectedRevision, UUID transfer, IndustryLedger buffer, IndustryLedger returns,
        boolean authorized) {
        if (!authorized) return Result.DENIED;
        return flip(expectedRevision, () -> buffer.returnBuffer(transfer, returns, true));
    }

    /** A local sorter has dedicated feed bins within a larger ledger. Its loop must never be returned. */
    Result flip(long expectedRevision, Supplier<Result> release) {
        if (expectedRevision != revision) return Result.DUPLICATE;
        long next = Math.incrementExact(revision);
        Result result = release.get();
        if (result != Result.OK) return result;
        String previous = active;
        active = standby;
        standby = previous;
        revision = next;
        return Result.OK;
    }
}
