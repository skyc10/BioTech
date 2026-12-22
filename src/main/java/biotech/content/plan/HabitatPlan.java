package biotech.content.plan;

import biotech.core.campaign.Progression.Proof;

/** Local repeat orders and one moonlit visit to a four-plant Eden bed. */
public final class HabitatPlan {

    public static final String CHAMBER = "lunar_chamber";
    public static final String CRADLE = "gaia_cradle";
    public static final String CATHEDRAL = "lunar_cathedral";
    public static final int LIMIT = 4;
    public static final int DUSK = 13000, DAWN = 23000;
    public static final int BED_NORTH = -1;

    private HabitatPlan() {}

    /** Only the paid array can establish the first lot. Neither a seed nor a specimen is a receipt. */
    public static boolean repeat(Proof receipt, long now) {
        return receipt != null && Era.UHV.goal.equals(receipt.milestone)
            && Era.UHV.machine.equals(receipt.source)
            && receipt.at <= now;
    }

    /** The platform supplies the actual surface phase and the local daytime clock, never elapsed server ticks. */
    public static int sowingLimit(int phase, long time, boolean clearSky) {
        if (!clearSky || time < 0 || phase < 0 || phase > 7) return 0;
        long day = time % 24000L;
        return day >= DUSK && day < DAWN ? Math.abs(phase - 4) : 0;
    }

    public static int east(int index) {
        return 1 + index % 2;
    }

    public static int south(int index) {
        return BED_NORTH + index / 2;
    }
}
