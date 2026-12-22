package biotech.content.plan;

import java.util.Locale;

import biotech.core.campaign.Progression;

/** GTNH content, including the 2.9.3 terminal voltage. MAX+ is a GT error sentinel, never a playable tier. */
public enum Era {

    ULV("ULV", 8, "roots", "seed_catalogued", "seed_atlas"),
    LV("LV", 32, "roots", "first_harvest", "sprout_pot"),
    MV("MV", 128, "roots", "harvest_group", "nursery"),
    HV("HV", 512, "green", "eden_delivery", "eden"),
    EV("EV", 2048, "green", "salt_recovered", "platinum_flytrap"),
    IV("IV", 8192, "industry", "garden_delivery", "metal_garden"),
    LUV("LuV", 32768, "industry", "loop_balanced", "platinum_colony"),
    ZPM("ZPM", 131072, "ascent", "stations_reserved", "swarm_dispatcher"),
    UV("UV", 524288, "ascent", "line_delivered", "platinum_devourer"),
    UHV("UHV", 2097152, "planet", "homeworld_harvest", "planet_array"),
    UEV("UEV", 8388608, "planet", "planet_order", "golden_realm"),
    UIV("UIV", 33554432, "genesis", "first_sail", "star_loom"),
    UMV("UMV", 134217728, "genesis", "launch_rehearsed", "myriad_brain"),
    UXV("UXV", 536870912, "genesis", "ark_ignited", "life_ark"),
    MAX("MAX", 2147483640L, "genesis", "universe_created", "cosmic_dish");

    public final String label, key, chapter, goal, machine;
    public final long voltage;

    Era(String label, long voltage, String chapter, String goal, String machine) {
        this.label = label;
        this.voltage = voltage;
        key = "biotech:" + label.toLowerCase(Locale.ROOT);
        this.chapter = "biotech:" + chapter;
        this.goal = "biotech:" + goal;
        this.machine = "biotech:" + machine;
    }

    /** Extra history can precede its chapter, but never counts towards the fifteen goals. */
    public String aside() {
        switch (this) {
            case LV:
            case IV:
            case LUV:
            case UHV:
            case UEV:
            case UMV:
                return "biotech:aside/" + goal.substring(goal.indexOf(':') + 1);
            default:
                return null;
        }
    }

    public static Era byKey(String key) {
        for (Era era : values()) if (era.key.equals(key)) return era;
        return null;
    }

    /** The next recorded objective is guidance. Catch-up histories do not require redoing an earlier machine. */
    public static Era next(Progression history) {
        for (Era era : values()) if (!history.has(era.goal)) return era;
        return null;
    }

    public static int achieved(Progression history) {
        int count = 0;
        for (Era era : values()) if (history.has(era.goal)) count++;
        return count;
    }
}
