package biotech.core.industry.lotus;

import java.util.UUID;

import biotech.core.industry.lotus.LotusResearch.Proof;

/**
 * Two individual hot ingots, oldest delivery first. The caller must witness the physical stack in each slot.
 * Nothing in this view grants stock, creates a receipt or reserves a future completion.
 */
public final class LotusBuffer {

    public static final int CAPACITY = 2;

    public final int oldest, vacancy, size;
    private final LotusResearch history;
    private final Proof newest;

    private LotusBuffer(LotusResearch history, Proof[] slots, int oldest, int vacancy, int size) {
        this.history = history;
        this.oldest = oldest;
        this.vacancy = vacancy;
        this.size = size;
        newest = size == 0 ? null : size == 1 ? slots[oldest] : slots[1 - oldest];
    }

    /** The observed counters may be ahead of the buffer when the player took hot stock independently. */
    public static LotusBuffer inspect(LotusResearch history, UUID machine, long count, long clock, Proof... slots) {
        if (history == null || history.cold == null
            || !history.hot.current(machine, count, clock)
            || slots == null
            || slots.length != CAPACITY) return null;
        int oldest = -1, free = -1, size = 0;
        for (int i = 0; i < slots.length; ++i) {
            Proof proof = slots[i];
            if (proof == null) {
                if (free < 0) free = i;
                continue;
            }
            if (!history.canForward(history.team, history.cold.organ.machine, proof)
                || !proof.current(machine, count, clock)) return null;
            size++;
            if (oldest < 0 || proof.count < slots[oldest].count) oldest = i;
        }
        if (size == 2 && !after(slots[oldest], slots[1 - oldest])) return null;
        return new LotusBuffer(history, slots, oldest, free, size);
    }

    /** Even if a slot was just freed the station may accept only the new completion at the current clock. */
    public boolean accepts(Proof delivery, long count, long clock) {
        return vacancy >= 0 && history.canForward(history.team, history.cold.organ.machine, delivery)
            && delivery.count == count
            && delivery.clock == clock
            && (newest == null || after(newest, delivery));
    }

    private static boolean after(Proof prior, Proof next) {
        return next.count > prior.count && next.clock - next.duration >= prior.clock
            && !prior.organ.receipt.equals(next.organ.receipt);
    }
}
