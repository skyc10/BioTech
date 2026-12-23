package biotech.platform.gtnh.farm;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Stable first-chapter species and lookup used by the field guide and optional CropsNH bridge. */
public final class WildPlants {

    public static final String SILVERTHREAD = "biotech:silverthread";
    public static final String AMBERVINE = "biotech:ambervine";
    public static final String LANTERN_MOSS = "biotech:lantern_moss";
    public static final String SALT_REED = "biotech:salt_reed";
    private static final List<WildPlant> PLANTS = new ArrayList<>();

    private WildPlants() {}

    static void add(WildPlant plant) {
        if (!PLANTS.contains(plant)) PLANTS.add(plant);
    }

    public static List<WildPlant> all() {
        return Collections.unmodifiableList(PLANTS);
    }

    public static WildPlant bySpecies(String species) {
        for (WildPlant plant : PLANTS) if (plant.species.equals(species)) return plant;
        return null;
    }

    public static WildPlant byItem(net.minecraft.item.Item item) {
        for (WildPlant plant : PLANTS) if (plant.seed == item || plant.product == item) return plant;
        return null;
    }
}
