package biotech.core.batch;

/** Immutable cost snapshot. Changes to a device's settings only affect its next plan. */
public final class BatchPlan {

    /** Actual recipe executions to charge and settle independently. */
    public final int units;
    /** Effective capacity of a full batch, including the platform's limit. */
    public final int parallel;
    public final int additives;
    public final int ticks;
    /** Total power per tick for all units, in the caller's units. */
    public final long power;
    public final int savingPercent;
    public final Talent talent;
    public final boolean hasOrgan;

    BatchPlan(int units, int parallel, int additives, int ticks, long power, int savingPercent, Talent talent,
        boolean hasOrgan) {
        if (units < 1 || units > parallel || additives < 0 || ticks < 1 || power < 1) {
            throw new IllegalArgumentException("Invalid batch size, additives, duration or power");
        }
        if (savingPercent < 0 || savingPercent > 100
            || (savingPercent > 0 && !hasOrgan && talent != Talent.EFFICIENCY)) {
            throw new IllegalArgumentException("Invalid power saving or missing source");
        }
        this.units = units;
        this.parallel = parallel;
        this.additives = additives;
        this.ticks = ticks;
        this.power = power;
        this.savingPercent = savingPercent;
        this.talent = talent;
        this.hasOrgan = hasOrgan;
    }

    /** Restore the charged costs without reapplying current balance settings or substituting an unknown talent. */
    public static BatchPlan restore(int units, int parallel, int additives, int ticks, long power, int savingPercent,
        String talentId, boolean hasOrgan) {
        Talent talent = Talent.fromId(talentId);
        if (!talent.id.equals(talentId)) {
            throw new IllegalArgumentException("Unknown batch talent: " + talentId);
        }
        return new BatchPlan(units, parallel, additives, ticks, power, savingPercent, talent, hasOrgan);
    }
}
