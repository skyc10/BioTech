package biotech.core.industry.bridge;

/** Replenish a two-set downstream buffer in whole sets while retaining one set at the source. */
public final class GraftOrder {

    public enum Status {
        START,
        REFILL,
        WAITING,
        PARTIAL,
        RESERVE
    }

    public final Status status;
    public final int quantity;

    private GraftOrder(Status status, int quantity) {
        this.status = status;
        this.quantity = quantity;
    }

    /** Values count only the verified intermediate, after checking the dedicated ports for unrelated cargo. */
    public static GraftOrder plan(long source, long staged, long waiting, long setSize) {
        if (source < 0 || staged < 0 || waiting < 0 || setSize < 1 || setSize > Integer.MAX_VALUE / 2)
            throw new IllegalArgumentException("Invalid graft stock or set size");
        long full = 2 * setSize;
        if (waiting > 0 || staged >= full) return new GraftOrder(Status.WAITING, 0);
        if (staged != 0 && staged != setSize) return new GraftOrder(Status.PARTIAL, 0);
        int quantity = (int) (full - staged);
        if (source - setSize < quantity) return new GraftOrder(Status.RESERVE, 0);
        return new GraftOrder(staged == 0 ? Status.START : Status.REFILL, quantity);
    }
}
