package biotech.core.farm;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import biotech.core.farm.FarmPlan.Status;
import biotech.core.farm.FarmPlan.Supply;
import biotech.core.farm.HangingGarden.Layer;

/** Bulk game production using measured group rates. No interpolation or bonus for unverified traits. */
public final class Eden {

    private final Map<String, Crop> catalog = new HashMap<>();
    private final Map<Group, Calibration> rates = new HashMap<>();

    public static final class Group {

        public final Crop crop;
        public final int growth, harvest, resistance;
        public final String substrate, environment;

        public Group(Crop crop, int growth, int harvest, int resistance, String substrate, String environment) {
            if (crop == null || growth < 0 || harvest < 0 || resistance < 0) {
                throw new IllegalArgumentException("Invalid seed group");
            }
            this.crop = crop;
            this.growth = growth;
            this.harvest = harvest;
            this.resistance = resistance;
            this.substrate = Crop.key(substrate);
            this.environment = Crop.key(environment);
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Group)) return false;
            Group group = (Group) other;
            return growth == group.growth && harvest == group.harvest
                && resistance == group.resistance
                && crop.equals(group.crop)
                && substrate.equals(group.substrate)
                && environment.equals(group.environment);
        }

        @Override
        public int hashCode() {
            return Objects.hash(crop, growth, harvest, resistance, substrate, environment);
        }
    }

    /** One exact profile per adapter-confirmed group. All costs and outputs are per plant per cycle. */
    public static final class Calibration {

        public final Group group;
        public final String recipe;
        public final long ticks, power, amount, compactDensity;
        public final Map<String, Long> consumables;

        public Calibration(Group group, String recipe, long ticks, long power, long amount, long compactDensity,
            Map<String, Long> consumables) {
            if (group == null || ticks <= 0 || power <= 0 || amount <= 0 || compactDensity < 1) {
                throw new IllegalArgumentException("Invalid rate");
            }
            this.group = group;
            this.recipe = Crop.key(recipe);
            this.ticks = ticks;
            this.power = power;
            this.amount = amount;
            this.compactDensity = compactDensity;
            this.consumables = FarmPlan.amounts(consumables, 1);
            if (this.consumables.containsKey(group.crop.seed)) {
                throw new IllegalArgumentException("A retained seed cannot be a consumable");
            }
        }
    }

    public Eden(Collection<Crop> crops, Collection<Calibration> profiles) {
        Set<String> seeds = new LinkedHashSet<>();
        for (Crop crop : crops) {
            if (crop == null || !seeds.add(crop.seed) || catalog.put(crop.species, crop) != null) {
                throw new IllegalArgumentException("Ambiguous crop or seed");
            }
        }
        for (Calibration rate : profiles) {
            Crop crop = rate.group.crop;
            if (!crop.equals(catalog.get(crop.species)) || rates.put(rate.group, rate) != null) {
                throw new IllegalArgumentException("Unknown crop or duplicate calibration");
            }
        }
    }

    /** Combine whole lots without visiting individual seeds. A failed addition leaves the old count untouched. */
    public static void group(Map<Group, Long> lots, Group group, long count) {
        if (group == null || count <= 0) throw new IllegalArgumentException("Invalid seed lot");
        lots.merge(group, count, Math::addExact);
    }

    /** Count only this group's seeds in the supply. Compact slots reduce space only, never seed or supply costs. */
    public FarmPlan plan(Group group, long plants, Layer layer, SeedAtlas atlas, boolean compact, Supply supply) {
        if (plants < 1) throw new IllegalArgumentException("Empty order");
        if (group == null || !group.crop.equals(catalog.get(group.crop.species))) {
            return FarmPlan.stopped(Status.UNKNOWN_CROP);
        }
        Calibration rate = rates.get(group);
        if (rate == null || (compact && (rate.compactDensity == 1 || rate.consumables.isEmpty()))) {
            return FarmPlan.stopped(Status.UNCALIBRATED);
        }
        Set<String> missing = new LinkedHashSet<>();
        if (compact && (atlas == null || !atlas.hasOrigin(group.crop))) missing.add(group.crop.species);
        if (layer == null || !group.environment.equals(layer.environment)
            || !supply.unlocked.contains(group.environment)) {
            missing.add(group.environment);
        }
        long slots = compact ? 1 + (plants - 1) / rate.compactDensity : plants;
        if (layer != null && slots > layer.slots) {
            return FarmPlan.stopped(Status.NO_SPACE, Collections.singleton(layer.id));
        }
        try {
            Map<String, Long> held = new LinkedHashMap<>();
            held.put(group.crop.seed, plants);
            held.merge(group.substrate, slots, Math::addExact);
            return FarmPlan.check(
                supply,
                rate.recipe,
                missing,
                FarmPlan.scale(rate.consumables, plants),
                held,
                Collections.singletonMap(group.crop.produce, Math.multiplyExact(rate.amount, plants)),
                rate.ticks,
                Math.multiplyExact(rate.power, plants));
        } catch (ArithmeticException tooLarge) {
            return FarmPlan.stopped(Status.OVERFLOW);
        }
    }
}
