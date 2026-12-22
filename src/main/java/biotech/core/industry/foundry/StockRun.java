package biotech.core.industry.foundry;

/** A single loading of a serial machine. Only whole operations fit, including the last rounded-up output. */
public final class StockRun {

    public static final class Supply {

        private final int perRun, usable, limit;

        public Supply(int perRun, int stored, int reserve, int limit) {
            if (perRun <= 0 || stored < 0 || reserve < 0 || limit < 0)
                throw new IllegalArgumentException("Invalid stock reading");
            this.perRun = perRun;
            this.usable = stored - reserve;
            this.limit = limit;
        }

        // Compare coverage in runs, not absolute counts of unlike items or fluids. Ties follow recipe order.
        private boolean scarcerThan(Supply other) {
            return (long) usable * other.perRun < (long) other.usable * perRun;
        }
    }

    /** Number of runs required, runnable now, and the first raw shortage for the whole request. */
    public final int needed, runs, limiting;
    public final long shortfall;

    public StockRun(int missing, int perRun, int outputLimit, Supply... stock) {
        if (missing < 0 || perRun < 1 || outputLimit < 0 || stock.length == 0)
            throw new IllegalArgumentException("Invalid production request");
        needed = missing == 0 ? 0 : 1 + (missing - 1) / perRun;
        int possible = Math.min(needed, outputLimit / perRun);
        int least = -1;
        for (int i = 0; i < stock.length; i++) {
            Supply source = stock[i];
            int available = Math.max(0, Math.min(source.usable, source.limit));
            possible = Math.min(possible, available / source.perRun);
            if (needed > 0 && source.usable < (long) needed * source.perRun
                && (least < 0 || source.scarcerThan(stock[least]))) least = i;
        }
        runs = possible;
        limiting = least;
        shortfall = least < 0 ? 0 : (long) needed * stock[least].perRun - stock[least].usable;
    }
}
