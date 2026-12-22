package biotech.content.plan;

import biotech.core.batch.BatchCalculator;
import biotech.core.batch.BatchPlan;
import biotech.core.batch.BatchRules;
import biotech.core.batch.Talent;

/** A dry run with enough power for full parallelism. Only full batches receive leaves. */
public final class SiftingEstimate {

    public final int parallel, batches, boosted, usedLeaves, tail;
    public final int startSpeed, nextSpeed;
    public final long ticks, energy, peakPower, batchSpace, totalSpace;

    /** Baseline without an installed sifter or talent. */
    public SiftingEstimate(BatchRules rules, int baseTicks, long basePower, int maximumPerUnit, int units, int leaves) {
        this(rules, baseTicks, basePower, maximumPerUnit, units, leaves, Talent.NONE, 0, false);
    }

    /** Simulate fitting the held sifter. Its existing plate history is never modified. */
    public SiftingEstimate(BatchRules rules, int baseTicks, long basePower, int maximumPerUnit, int units, int leaves,
        Talent talent, long priorUnits) {
        this(rules, baseTicks, basePower, maximumPerUnit, units, leaves, talent, priorUnits, true);
    }

    private SiftingEstimate(BatchRules rules, int baseTicks, long basePower, int maximumPerUnit, int units, int leaves,
        Talent talent, long priorUnits, boolean fitted) {
        if (rules == null || baseTicks < 1
            || basePower < 1
            || maximumPerUnit < 1
            || units < 0
            || leaves < 0
            || talent == null
            || priorUnits < 0) throw new IllegalArgumentException("Invalid sifting supplies or recipe");
        parallel = talent == Talent.GROWTH ? rules.expandedParallel : rules.baseParallel;
        long work = priorUnits;
        startSpeed = fitted ? SifterGrowth.bonusPercent(work) : 0;
        int remaining = units, available = leaves;
        int orders = 0, enhanced = 0, partial = 0;
        long duration = 0, bill = 0, peak = 0, space = 0;
        while (remaining > 0) {
            BatchPlan plan = BatchCalculator
                .plan(rules, baseTicks, basePower, remaining, available, parallel, talent, fitted, true);
            // Group identical full batches. The order crossing a threshold still runs at the old rate.
            int repeat = remaining / plan.units;
            if (fitted) {
                plan = SifterGrowth.apply(plan, SifterGrowth.bonusPercent(work));
                int until = SifterGrowth.nextUnits(work);
                if (until > 0) repeat = Math.min(repeat, 1 + (until - 1) / plan.units);
            }
            if (plan.additives > 0) {
                repeat = Math.min(repeat, available / plan.additives);
                enhanced += repeat;
            }
            if (plan.units < plan.parallel) partial = plan.units;
            orders += repeat;
            remaining -= repeat * plan.units;
            available -= repeat * plan.additives;
            if (fitted) work = Math.addExact(work, (long) repeat * plan.units);
            long time = (long) repeat * plan.ticks;
            duration = Math.addExact(duration, time);
            bill = Math.addExact(bill, Math.multiplyExact(time, plan.power));
            peak = Math.max(peak, plan.power);
            space = Math.max(space, (long) plan.units * maximumPerUnit);
        }
        nextSpeed = fitted ? SifterGrowth.bonusPercent(work) : 0;
        batches = orders;
        boosted = enhanced;
        usedLeaves = leaves - available;
        tail = partial;
        ticks = duration;
        energy = bill;
        peakPower = peak;
        batchSpace = space;
        totalSpace = (long) units * maximumPerUnit;
    }
}
