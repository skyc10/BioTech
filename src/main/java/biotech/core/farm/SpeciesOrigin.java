package biotech.core.farm;

import java.util.Collections;
import java.util.UUID;

import biotech.core.farm.FarmPlan.Status;
import biotech.core.farm.FarmPlan.Supply;

/** A one-time compression unlock. Each future compact order still pays the full calibrated operating costs. */
public final class SpeciesOrigin {

    public final Crop crop;
    public final String recipe;
    public final long required, ticks, power;

    public SpeciesOrigin(Crop crop, String recipe, long required, long ticks, long power) {
        if (crop == null || required < 1 || ticks < 1 || power < 1) {
            throw new IllegalArgumentException("Invalid origin contract");
        }
        this.crop = crop;
        this.recipe = Crop.key(recipe);
        this.required = required;
        this.ticks = ticks;
        this.power = power;
    }

    public FarmPlan plan(SeedAtlas atlas, Supply supply) {
        if (!atlas.harvested(crop)) return FarmPlan.stopped(Status.MISSING, Collections.singleton(crop.species));
        if (atlas.hasOrigin(crop)) return FarmPlan.stopped(Status.RECORDED);
        try {
            return FarmPlan.check(
                supply,
                recipe,
                Collections.emptySet(),
                Collections.singletonMap(crop.produce, required),
                Collections.emptyMap(),
                Collections.emptyMap(),
                ticks,
                power);
        } catch (ArithmeticException tooLarge) {
            return FarmPlan.stopped(Status.OVERFLOW);
        }
    }

    /** Commit only after the server finishes a paid order for this exact recipe. */
    public boolean confirm(SeedAtlas atlas, UUID owner, UUID batch, String consumedItem, long consumed) {
        return crop.produce.equals(consumedItem) && required == consumed
            && atlas.recordOrigin(crop, owner, batch, consumed);
    }
}
