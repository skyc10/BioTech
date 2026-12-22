package biotech.content.plan;

import java.util.Collections;
import java.util.Set;

import biotech.core.campaign.Progression.Proof;
import biotech.core.farm.HangingGarden;
import biotech.core.farm.HangingGarden.Layer;

/** Rebuild the pair from the installed beds on every visit. No offline growth or extra harvest entitlement. */
public enum GardenPlan {

    LOWER("biotech:terrace/lower", 0),
    UPPER("biotech:terrace/upper", 4);

    public static final String STATION = "biotech:hanging_gardens";
    public static final String CANOPY = "biotech:city_tree";
    public static final int BRANCH_SPACING = 2;
    private static final String FIELD = "biotech:moist_farmland";

    public final Layer bed;
    public final int rise;

    GardenPlan(String id, int rise) {
        this.bed = new Layer(id, FIELD, 4);
        this.rise = rise;
    }

    public static boolean unlocked(Proof delivery) {
        return delivery != null && Era.HV.goal.equals(delivery.milestone) && Era.HV.machine.equals(delivery.source);
    }

    /** A higher bed depends on the lower console, but not on its crop, energy or inventory. */
    public static HangingGarden survey(Proof delivery, boolean lower, boolean upper) {
        HangingGarden garden = new HangingGarden();
        Set<String> climates = unlocked(delivery) ? Collections.singleton(FIELD) : Collections.emptySet();
        if (lower && garden.add(LOWER.bed, climates) && upper) garden.add(UPPER.bed, climates);
        return garden;
    }
}
