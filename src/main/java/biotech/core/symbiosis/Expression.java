package biotech.core.symbiosis;

import java.util.Objects;
import java.util.function.IntSupplier;

import biotech.core.batch.BatchCalculator;
import biotech.core.batch.BatchPlan;
import biotech.core.batch.BatchRules;
import biotech.core.batch.Talent;
import biotech.core.progress.TeamProgress;

/** Immutable selection for the next order. The running WorkOrder keeps its original BatchPlan. */
public final class Expression {

    public static final String SYMBIOSIS = "biotech:symbiosis";
    public static final int VERSION = 1;
    public static final int EV_CAPACITY = 10;
    public static final int MAIN_COST = 6;
    public static final int SUPPORT_COST = 4;

    public final Talent main;
    public final boolean symbiosis;
    public final int used;
    private final Blueprint settings;

    private Expression(Blueprint settings, Talent main, boolean symbiosis) {
        this.settings = settings;
        this.main = main;
        this.symbiosis = symbiosis;
        used = cost(main, symbiosis);
    }

    static int cost(Talent main, boolean symbiosis) {
        return (main == Talent.NONE ? 0 : MAIN_COST) + (symbiosis ? SUPPORT_COST : 0);
    }

    /** The server supplies learned keys. This selector never purchases a talent or credits the team. */
    public static Expression select(TeamProgress team, Talent main, boolean symbiosis, int capacity) {
        Objects.requireNonNull(main, "main");
        return new Blueprint(main.id, symbiosis ? SYMBIOSIS : Talent.NONE.id).apply(team, capacity);
    }

    public Blueprint blueprint() {
        return settings;
    }

    /** A configuration copy has no source identity, items, history, unlocks, running order or permissions. */
    public static final class Blueprint {

        public final String mainId;
        public final String supportId;

        private Blueprint(String mainId, String supportId) {
            if (mainId == null || mainId.trim()
                .isEmpty()
                || supportId == null
                || supportId.trim()
                    .isEmpty()) {
                throw new IllegalArgumentException("Missing expression keys");
            }
            this.mainId = mainId;
            this.supportId = supportId;
        }

        public static Blueprint restore(int version, String mainId, String supportId) {
            if (version != VERSION) throw new IllegalArgumentException("Unsupported expression version");
            return new Blueprint(mainId, supportId);
        }

        /** Unknown keys are preserved verbatim in the blueprint and have no effect on a new plan. */
        public Expression apply(TeamProgress team, int capacity) {
            Talent primary = Talent.fromId(mainId);
            boolean support = SYMBIOSIS.equals(supportId);
            if (team == null || !team.active()
                || (primary != Talent.NONE && !team.learned(primary))
                || (support && !team.talents()
                    .contains(SYMBIOSIS))
                || cost(primary, support) > capacity) {
                throw new IllegalArgumentException("Unlearned talent or insufficient expression capacity");
            }
            return new Expression(this, primary, support);
        }
    }

    /**
     * Leaves are the server's visible stock at preflight. Pass zero for a disabled or unavailable source.
     * Symbiosis reserves one whole dose for priority work, independently of the ordinary tail-batch switch.
     * The caller still checks and withdraws the plan's actual costs on the server.
     */
    public BatchPlan plan(BatchRules rules, int baseTicks, long basePower, int units, int leaves, int parallelLimit,
        boolean hasOrgan, boolean spareTail, boolean highPriority) {
        return calculate(rules, baseTicks, basePower, units, leaves, parallelLimit, hasOrgan, spareTail, highPriority);
    }

    private BatchPlan calculate(BatchRules rules, int baseTicks, long basePower, int units, long leaves,
        int parallelLimit, boolean hasOrgan, boolean spareTail, boolean highPriority) {
        if (leaves < 0) throw new IllegalArgumentException("Negative leaf stock");
        long available = symbiosis && !highPriority ? Math.max(0, leaves - rules.additivesPerBatch) : leaves;
        return BatchCalculator.plan(
            rules,
            baseTicks,
            basePower,
            units,
            (int) Math.min(Integer.MAX_VALUE, available),
            parallelLimit,
            main,
            hasOrgan,
            spareTail);
    }

    /** A preflight split. Commit both sources together, or discard the plan if either source changed. */
    public static final class Supply {

        public final BatchPlan plan;
        public final int local;
        public final int cached;

        private Supply(BatchPlan plan, int localLeaves) {
            this.plan = plan;
            local = Math.min(localLeaves, plan.additives);
            cached = plan.additives - local;
        }
    }

    /** P1 can continue calling plan directly. Only an expressed symbiosis may consult a separate leaf cache. */
    public Supply planWithCache(BatchRules rules, int baseTicks, long basePower, int units, int localLeaves,
        IntSupplier cache, int parallelLimit, boolean hasOrgan, boolean spareTail, boolean highPriority) {
        if (localLeaves < 0) throw new IllegalArgumentException("Negative local leaf stock");
        int cached = symbiosis && cache != null ? cache.getAsInt() : 0;
        if (cached < 0) throw new IllegalArgumentException("Negative cached leaf stock");
        long stock = (long) localLeaves + cached;
        BatchPlan planned = calculate(
            rules,
            baseTicks,
            basePower,
            units,
            stock,
            parallelLimit,
            hasOrgan,
            spareTail,
            highPriority);
        return new Supply(planned, localLeaves);
    }
}
