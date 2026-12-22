package biotech.core.industry.archipelago;

/** Split four support batches across two independent workers. Only material is dispatched, never a receipt. */
public final class ReefSplit {

    public static final int BATCHES = 4;
    public static final int RESERVE = 2;

    public final int west, east;

    private ReefSplit(int west) {
        this.west = west;
        this.east = BATCHES - west;
    }

    public static boolean supplied(long stock, int perBatch) {
        return perBatch > 0 && stock / perBatch >= BATCHES + RESERVE;
    }

    /** A worker needs both its startup charge and enough energy to finish each successive batch. */
    public static final class Lane {

        private final int ticks;
        private final int capacity;

        public Lane(int ticks, int power, long startup, long stored) {
            if (ticks <= 0 || power <= 0 || startup < 0 || stored < 0)
                throw new IllegalArgumentException("Invalid worker capability");
            this.ticks = ticks;
            long cost = (long) ticks * power;
            long first = Math.max(startup, cost);
            capacity = stored < first ? 0 : 1 + (int) Math.min(BATCHES - 2, (stored - first) / cost);
        }
    }

    /** Minimize the longer processing time. Favor an even split for a tie, and never strand either branch. */
    public static ReefSplit choose(Lane west, Lane east) {
        long best = Long.MAX_VALUE;
        ReefSplit result = null;
        for (int w = 1; w < BATCHES; w++) {
            int e = BATCHES - w;
            if (w > west.capacity || e > east.capacity) continue;
            long ticks = Math.max((long) w * west.ticks, (long) e * east.ticks);
            if (ticks < best || ticks == best && w == e) {
                best = ticks;
                result = new ReefSplit(w);
            }
        }
        return result;
    }
}
