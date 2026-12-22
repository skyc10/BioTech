package biotech.core.stellar;

/** One local dispatch, in whole units. Index zero is the primary, followed by north and south companions. */
public final class StellarPlan {

    public static final int BANKS = 3;

    private StellarPlan() {}

    /** A fruit cannot be split. Among chambers with enough room, fill the least charged one first. */
    public static int charge(long[] stored, long[] room, long fruit) {
        check(stored);
        check(room);
        if (fruit <= 0) throw new IllegalArgumentException("Invalid charge");
        int selected = -1;
        for (int i = 0; i < BANKS; i++) {
            if (room[i] >= fruit && stored[i] <= Long.MAX_VALUE - fruit
                && (selected < 0 || stored[i] < stored[selected])) selected = i;
        }
        return selected;
    }

    public static final class Move {

        public final int source;
        public final boolean backup;
        public final long amount;

        private Move(int source, boolean backup, long amount) {
            this.source = source;
            this.backup = backup;
            this.amount = amount;
        }

        /** Round up without overflowing or charging for the unused part of a dispatch. */
        public long fee(long units) {
            if (units <= 0) throw new IllegalArgumentException("Invalid dispatch price");
            return 1 + (amount - 1) / units;
        }
    }

    /** Never draw from the two protected launch balances. One click supplies one gap from one real donor. */
    public static Move dispatch(long[] stored, long main, long backup, long ignition, long reserve, long limit) {
        check(stored);
        if (main < 0 || backup < 0 || ignition <= 0 || reserve <= 0 || limit <= 0)
            throw new IllegalArgumentException("Invalid launch balances");
        boolean protect = backup < reserve;
        if (!protect && main >= ignition) return null;
        int donor = 0;
        for (int i = 1; i < BANKS; i++) if (stored[i] > stored[donor]) donor = i;
        if (stored[donor] == 0) return null;
        long gap = protect ? reserve - backup : ignition - main;
        return new Move(donor, protect, Math.min(gap, Math.min(limit, stored[donor])));
    }

    private static void check(long[] amounts) {
        if (amounts == null || amounts.length != BANKS) throw new IllegalArgumentException("Incomplete garden");
        for (long amount : amounts) if (amount < 0) throw new IllegalArgumentException("Negative balance");
    }
}
