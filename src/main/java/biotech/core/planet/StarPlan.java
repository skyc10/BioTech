package biotech.core.planet;

/**
 * An optional server order policy. Companions only break ties, so a change in the sky cannot duplicate a yield.
 * Pin at most one power and one speed companion. Pick at most one of them for tie-breaking.
 */
public final class StarPlan {

    public static final String FULL_MOON = "biotech:full_moon";
    public static final String HARVEST = "biotech:harvest";
    public static final String VIGIL = "biotech:vigil";

    public final String preset;
    public final String primary;
    public final String target;
    public final String powerCompanion;
    public final String speedCompanion;
    public final String active;

    public StarPlan(String preset, String primary, String target, String powerCompanion, String speedCompanion,
        String active) {
        this.preset = PlanetArchive.key(preset);
        this.primary = PlanetArchive.key(primary);
        this.target = PlanetArchive.key(target);
        this.powerCompanion = powerCompanion == null ? null : PlanetArchive.key(powerCompanion);
        this.speedCompanion = speedCompanion == null ? null : PlanetArchive.key(speedCompanion);
        this.active = active == null ? null : PlanetArchive.key(active);
    }

    boolean available(PlanetArchive archive, PlanetRecipe focus) {
        if (!archive.supports(PlanetArchive.GARDEN) || focus == null
            || !primary.equals(focus.planet)
            || !focus.unlocked(archive)
            || primary.equals(powerCompanion)
            || primary.equals(speedCompanion)) {
            return false;
        }
        if (powerCompanion != null && (powerCompanion.equals(speedCompanion) || !archive.researched(powerCompanion))) {
            return false;
        }
        if (speedCompanion != null && !archive.researched(speedCompanion)) return false;
        if (active != null && !active.equals(powerCompanion) && !active.equals(speedCompanion)) return false;
        if (FULL_MOON.equals(preset)) return PlanetArchive.MOON.equals(primary) && focus.mineral != null;
        return HARVEST.equals(preset) || VIGIL.equals(preset);
    }

    boolean allows(PlanetRecipe recipe, boolean critical) {
        if (FULL_MOON.equals(preset)) return target.equals(recipe.output);
        if (VIGIL.equals(preset) && !critical) return false;
        return primary.equals(recipe.planet) || recipe.planet.equals(powerCompanion)
            || recipe.planet.equals(speedCompanion);
    }

    /** Larger deficits win. Prefer the designated primary product, then a single active companion. */
    boolean prefer(PlanetRecipe next, long deficit, PlanetRecipe selected, long selectedDeficit) {
        if (deficit != selectedDeficit) return deficit > selectedDeficit;
        if (target.equals(next.output) != target.equals(selected.output)) return target.equals(next.output);
        if (active == null) return false;
        if (active.equals(powerCompanion)) return next.power < selected.power;
        return next.ticks < selected.ticks;
    }
}
