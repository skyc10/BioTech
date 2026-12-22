package biotech.core.batch;

import java.util.Objects;

public final class BatchCalculator {

    private BatchCalculator() {}

    /**
     * Plan one batch after validating the recipe and its prerequisites. The caller counts complete input
     * units, supplies zero additives when disabled or absent, and checks capacity before committing the plan.
     * No inventory or machine state is modified.
     *
     * @throws IllegalArgumentException if no unit can run or the recipe or counts are invalid
     * @throws ArithmeticException      if the final power demand would exceed a signed long
     */
    public static BatchPlan plan(BatchRules rules, int baseTicks, long basePower, int availableUnits,
        int availableAdditives, int parallelLimit, Talent talent, boolean hasOrgan, boolean sparePartialBatch) {
        Objects.requireNonNull(rules, "rules");
        Objects.requireNonNull(talent, "talent");
        if (baseTicks < 1 || basePower < 1 || availableUnits < 1 || availableAdditives < 0 || parallelLimit < 1) {
            throw new IllegalArgumentException("Expected positive recipe, units and limit, and non-negative additives");
        }

        int parallel = Math.min(parallelLimit, talent == Talent.GROWTH ? rules.expandedParallel : rules.baseParallel);
        int units = Math.min(availableUnits, parallel);
        boolean boost = availableAdditives >= rules.additivesPerBatch && (!sparePartialBatch || units == parallel);
        int additives = boost ? rules.additivesPerBatch : 0;
        int ticks = boost ? (int) ((baseTicks * (long) rules.boostedDurationPercent + 99) / 100) : baseTicks;

        int saving = (hasOrgan ? rules.organSavingPercent : 0)
            + (talent == Talent.EFFICIENCY ? rules.talentSavingPercent : 0);
        saving = Math.min(saving, rules.maxSavingPercent);
        long power = totalPower(basePower, units, saving);
        return new BatchPlan(units, parallel, additives, ticks, power, saving, talent, hasOrgan);
    }

    /** Recheck a charged batch against its recipe using the saved discount, independent of today's settings. */
    public static long totalPower(long basePower, int units, int saving) {
        if (basePower < 1 || units < 1 || saving < 0 || saving > 100) {
            throw new IllegalArgumentException("Expected positive power and units, saving in [0, 100]");
        }
        // Round only the total. Splitting before multiplying keeps a representable discounted total in range.
        long factor = (long) units * (100 - saving);
        long whole = Math.multiplyExact(basePower / 100, factor);
        long remainder = ((basePower % 100) * factor + 99) / 100;
        return Math.max(1L, Math.addExact(whole, remainder));
    }
}
