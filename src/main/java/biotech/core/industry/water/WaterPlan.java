package biotech.core.industry.water;

/** Inventory is measured in mB. A transfer always contains an integral number of the selected cutter's charges. */
public final class WaterPlan {

    public static final int DEFAULT_TARGET = 8, MAX_TARGET = 64, BUDGET = 8, RESERVE = 1;

    private WaterPlan() {}

    public static final class Pool {

        public final int unit, source, stock, capacity;

        public Pool(int unit, int source, int stock, int capacity) {
            if (unit <= 0 || source < 0 || stock < 0 || stock > capacity)
                throw new IllegalArgumentException("Invalid water inventory");
            this.unit = unit;
            this.source = source;
            this.stock = stock;
            this.capacity = capacity;
        }

        public int cuts() {
            return stock / unit;
        }

        /** A local request spends one charge, even if it is the last one. */
        public int store() {
            return source >= unit && capacity - stock >= unit ? unit : 0;
        }

        /** An empty external machine takes exactly one charge, independently of other branches. */
        public int feed(boolean paired) {
            return cuts() > (paired ? RESERVE : 0) ? unit : 0;
        }

        private long gap(int requested, int planned) {
            if (source / unit - planned / unit <= RESERVE || capacity - stock - planned < unit) return 0;
            long missing = (long) requested * unit - stock - planned;
            return missing < unit ? 0 : missing;
        }
    }

    /** Null denotes an unavailable lane. Never substitute one water grade for the other. */
    public static int[] balance(int target, Pool west, Pool east) {
        if (target < 1 || target > MAX_TARGET) throw new IllegalArgumentException("Invalid water target");
        int[] planned = new int[2];
        for (int n = 0; n < BUDGET; n++) {
            long left = west == null ? 0 : west.gap(target, planned[0]);
            long right = east == null ? 0 : east.gap(target, planned[1]);
            if (left == 0 && right == 0) break;
            if (left >= right) planned[0] += west.unit;
            else planned[1] += east.unit;
        }
        return planned;
    }
}
