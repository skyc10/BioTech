package biotech.core.industry.archipelago;

/** One local queue. The two real supply inventories are the backlog; a turn only reserves the receiving port. */
public final class MedusaPool {

    public static final int VERSION = 1;
    public static final MedusaPool EMPTY = new MedusaPool(0, false);

    public enum Choice {
        DENIED,
        WAITING,
        RESERVE,
        EMPTY,
        ORDINARY,
        URGENT
    }

    public final int ordinaryDue;
    public final boolean pending;

    private MedusaPool(int ordinaryDue, boolean pending) {
        this.ordinaryDue = ordinaryDue;
        this.pending = pending;
    }

    public static MedusaPool restore(int version, int ordinaryDue, boolean pending) {
        if (version != VERSION || ordinaryDue < 0 || ordinaryDue > 2)
            throw new IllegalArgumentException("Invalid medusa turn");
        return new MedusaPool(ordinaryDue, pending);
    }

    /** A successful split at the reef opens the port again. It proves nothing about completed machine work. */
    public MedusaPool received() {
        if (!pending) return this;
        return new MedusaPool(ordinaryDue, false);
    }

    public static final class Plan {

        public final Choice choice;
        public final long ordinary, urgent;
        public final int amount;
        public final MedusaPool after;

        private Plan(Choice choice, long ordinary, long urgent, int amount, MedusaPool after) {
            this.choice = choice;
            this.ordinary = ordinary;
            this.urgent = urgent;
            this.amount = amount;
            this.after = after;
        }
    }

    public Plan plan(long ordinaryStock, long urgentStock, long receiver, int perBatch, boolean authorized) {
        if (!authorized) return new Plan(Choice.DENIED, 0, 0, 0, this);
        if (ordinaryStock < 0 || urgentStock < 0
            || receiver < 0
            || perBatch < 1
            || perBatch > Integer.MAX_VALUE / (ReefSplit.BATCHES + ReefSplit.RESERVE))
            throw new IllegalArgumentException("Invalid medusa supply");
        int floor = perBatch * ReefSplit.RESERVE;
        int amount = perBatch * ReefSplit.BATCHES;
        long ordinary = Math.max(0, ordinaryStock - floor) / amount;
        long urgent = Math.max(0, urgentStock - floor) / amount;
        if (pending || receiver > floor) return new Plan(Choice.WAITING, ordinary, urgent, 0, this);
        if (receiver < floor) return new Plan(Choice.RESERVE, ordinary, urgent, 0, this);
        if (ordinary == 0 && urgent == 0) return new Plan(Choice.EMPTY, 0, 0, 0, this);
        // The same fairness rule as DispatchQueue. Here no virtual recipe or production receipt is needed.
        if (urgent > 0 && (ordinaryDue == 0 || ordinary == 0))
            return new Plan(Choice.URGENT, ordinary, urgent, amount, new MedusaPool(2, true));
        return new Plan(Choice.ORDINARY, ordinary, urgent, amount, new MedusaPool(Math.max(0, ordinaryDue - 1), true));
    }
}
