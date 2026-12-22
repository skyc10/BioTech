package biotech.content.plan;

import java.util.UUID;

import biotech.core.batch.BatchPlan;
import biotech.core.progress.MachineRegistry;
import biotech.core.progress.MachineRegistry.Plate;
import biotech.core.symbiosis.OrganGrowth;
import biotech.core.symbiosis.OrganRules.Frame;

/** One in-service sifter. Only completed work on its world-owned plate contributes to the first growth stage. */
public final class SifterGrowth {

    public static final String FAMILY = "biotech:sifter";
    public static final String REGISTERED = "biotech:registered";
    public static final int UNITS_PER_PERCENT = 64;
    public static final int CAP_PERCENT = 10;

    private SifterGrowth() {}

    /** Read the existing registry entry without rebuilding an OrganGrowth index for each panel update. */
    public static Plate active(MachineRegistry machines, OrganGrowth.State state, UUID team, UUID plate, UUID host,
        String location, Frame frame) {
        if (!matches(state, plate, frame) || !machines.bound(plate, team, host, location)) return null;
        return machines.plate(plate);
    }

    /** A recognised physical frame. The caller still verifies ownership and active or detached status. */
    public static boolean matches(OrganGrowth.State state, UUID plate, Frame frame) {
        return state != null && state.display == null
            && state.plate.equals(plate)
            && FAMILY.equals(state.family)
            && REGISTERED.equals(state.stage)
            && frame != null
            && frame.id.equals(state.frame);
    }

    /** The first stage uses delivered work alone. Server plans and read-only previews share this curve. */
    public static int bonusPercent(long deliveredUnits) {
        if (deliveredUnits < 0) throw new IllegalArgumentException("Negative delivered work");
        return (int) Math.min(CAP_PERCENT, deliveredUnits / UNITS_PER_PERCENT);
    }

    public static int nextUnits(long deliveredUnits) {
        return bonusPercent(deliveredUnits) == CAP_PERCENT ? 0
            : UNITS_PER_PERCENT - (int) (deliveredUnits % UNITS_PER_PERCENT);
    }

    /** Whole paid ticks after the leaf adjustment. A speed increase divides work by the new rate. */
    public static int duration(int originalTicks, int bonusPercent) {
        if (originalTicks < 1 || bonusPercent < 0 || bonusPercent > CAP_PERCENT)
            throw new IllegalArgumentException("Invalid sifter duration or speed");
        int rate = 100 + bonusPercent;
        return (int) ((100L * originalTicks + rate - 1) / rate);
    }

    public static BatchPlan apply(BatchPlan plan, int bonusPercent) {
        if (bonusPercent == 0) return plan;
        if (!plan.hasOrgan) throw new IllegalArgumentException("Sifter speed requires a fitted organ");
        return BatchPlan.restore(
            plan.units,
            plan.parallel,
            plan.additives,
            duration(plan.ticks, bonusPercent),
            plan.power,
            plan.savingPercent,
            plan.talent.id,
            true);
    }
}
