package biotech.presentation;

import java.util.Locale;

import biotech.core.batch.BatchPlan;
import biotech.core.batch.BatchRules;
import biotech.core.batch.Talent;

/**
 * Read-only snapshot for a machine panel or a standalone preview. The current plan and next selection
 * are intentionally separate. The view never predicts output or modifies an order.
 */
public final class FlytrapView {

    public static final FlytrapView EMPTY = new FlytrapView();

    public final String status;
    public final String detail;
    public final String facing;
    public final String batchId;
    /** Absent while idle. The immutable plan already contains the charged costs. */
    public final BatchPlan plan;
    public final int progress;
    public final int pending;
    /** The last completed delivery, including zero. A negative value means there is no recent event. */
    public final int lastDelivered;
    /** Counts have only been measured when this is true. An empty bus is distinct from an unknown one. */
    public final boolean stockKnown;
    public final int inputs;
    public final int leaves;
    public final boolean leafAvailable;
    public final boolean paused;
    public final boolean leavesEnabled;
    public final boolean sparePartial;
    public final int ep;
    public final boolean growthKnown;
    public final boolean efficiencyKnown;
    public final Talent selected;
    public final String organName;
    public final long work;
    /** Absent until the server supplies its balance settings. */
    public final BatchRules rules;
    public final int capacity;
    public final int talentCost;
    public final int epCost;

    /** Keep builder defaults when a snapshot reader receives a frame without the optional event. */
    private FlytrapView() {
        this(new Builder());
    }

    private FlytrapView(Builder b) {
        status = b.status;
        detail = b.detail;
        facing = b.facing;
        batchId = b.batchId;
        plan = b.plan;
        progress = b.progress;
        pending = b.pending;
        lastDelivered = b.lastDelivered;
        stockKnown = b.stockKnown;
        inputs = b.inputs;
        leaves = b.leaves;
        leafAvailable = b.leafAvailable;
        paused = b.paused;
        leavesEnabled = b.leavesEnabled;
        sparePartial = b.sparePartial;
        ep = b.ep;
        growthKnown = b.growthKnown;
        efficiencyKnown = b.efficiencyKnown;
        selected = b.selected;
        organName = b.organName;
        work = b.work;
        rules = b.rules;
        capacity = b.capacity;
        talentCost = b.talentCost;
        epCost = b.epCost;
    }

    /** Fraction for a progress bar. No extrapolation while paused or waiting for power. */
    public double progressFraction() {
        if (plan == null || plan.ticks <= 0) return 0;
        return Math.max(0, Math.min(1, (double) progress / plan.ticks));
    }

    /** Unfinished work on an interrupted order, measured in recipe ticks. */
    public int stoppedWorkTicks() {
        if (plan == null || progress < 0 || progress >= plan.ticks) return 0;
        return paused || "paused".equals(status) || "power".equals(status) ? plan.ticks - progress : 0;
    }

    /** Only the server's undelivered balance is visible once processing has finished. */
    public int pendingDelivery() {
        return plan != null && progress == plan.ticks && pending > 0 ? pending : 0;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {

        private String status = "syncing";
        private String detail = "";
        private String facing = "unknown";
        private String batchId = "";
        private BatchPlan plan;
        private int progress;
        private int pending;
        private int lastDelivered = -1;
        private boolean stockKnown;
        private int inputs;
        private int leaves;
        private boolean leafAvailable;
        private boolean paused;
        private boolean leavesEnabled;
        private boolean sparePartial;
        private int ep;
        private boolean growthKnown;
        private boolean efficiencyKnown;
        private Talent selected = Talent.NONE;
        private String organName = "";
        private long work;
        private BatchRules rules;
        private int capacity;
        private int talentCost;
        private int epCost;

        private Builder() {}

        public Builder state(String status, String detail, String facing) {
            this.status = label(status).toLowerCase(Locale.ROOT);
            this.detail = label(detail);
            this.facing = label(facing).toLowerCase(Locale.ROOT);
            return this;
        }

        public Builder batch(String id, BatchPlan plan, int progress, int pending) {
            batchId = label(id);
            this.plan = plan;
            this.progress = progress;
            this.pending = pending;
            return this;
        }

        public Builder delivered(int count) {
            lastDelivered = count;
            return this;
        }

        public Builder stock(int inputs, int leaves, boolean leafAvailable) {
            return stock(inputs, leaves, leafAvailable, true);
        }

        public Builder stock(int inputs, int leaves, boolean leafAvailable, boolean known) {
            this.inputs = inputs;
            this.leaves = leaves;
            this.leafAvailable = leafAvailable;
            stockKnown = known;
            return this;
        }

        public Builder options(boolean paused, boolean leavesEnabled, boolean sparePartial) {
            this.paused = paused;
            this.leavesEnabled = leavesEnabled;
            this.sparePartial = sparePartial;
            return this;
        }

        public Builder talents(int ep, boolean growthKnown, boolean efficiencyKnown, Talent selected) {
            this.ep = ep;
            this.growthKnown = growthKnown;
            this.efficiencyKnown = efficiencyKnown;
            this.selected = selected == null ? Talent.NONE : selected;
            return this;
        }

        public Builder organ(String name, long work) {
            organName = label(name);
            this.work = work;
            return this;
        }

        public Builder rules(BatchRules rules, int capacity, int talentCost, int epCost) {
            this.rules = rules;
            this.capacity = capacity;
            this.talentCost = talentCost;
            this.epCost = epCost;
            return this;
        }

        public FlytrapView build() {
            return new FlytrapView(this);
        }

        private static String label(String value) {
            if (value == null) return "";
            // Bound display strings only. Keep the original name and diagnostic in the owner's records.
            int end = value.length();
            if (end > 128) end = value.offsetByCodePoints(0, Math.min(128, value.codePointCount(0, end)));
            return value.substring(0, end)
                .replace('\n', ' ')
                .replace('\r', ' ')
                .trim();
        }
    }
}
