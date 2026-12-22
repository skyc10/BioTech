package biotech.core.planet;

import java.math.BigInteger;

/**
 * One server-verified chamber recipe. The adapter supplies the renewable local input and measured costs for the
 * installed tier. Outputs are final chamber quantities, with no second yield or downstream multiplier.
 */
public final class PlanetRecipe {

    public static final String STONE_LILY = "biotech:stone_lily";
    public static final String METAL_CROP = "biotech:metal_crop";
    public static final String RUBBER_BONSAI = "biotech:rubber_bonsai";
    public static final String SOIL_POD = "biotech:moon_soil_pod";
    public static final String ORE_FRUIT = "biotech:moon_ore_fruit";
    public static final String FILTER = "biotech:moon_dust_filter";

    public final String id;
    public final String planet;
    public final String origin;
    public final String mineral;
    public final String input;
    public final int cost;
    public final int ticks;
    public final long power;
    public final String output;
    public final int amount;

    public static PlanetRecipe soil(String input, int cost, int ticks, long power, int amount) {
        return new PlanetRecipe(
            "biotech:grow_soil_pod",
            PlanetArchive.MOON,
            STONE_LILY,
            null,
            input,
            cost,
            ticks,
            power,
            SOIL_POD,
            amount);
    }

    /** One selected ore. Separate specializations must have distinct recipe and product keys. */
    public static PlanetRecipe ore(String mineral, String input, int cost, int ticks, long power, int amount) {
        return new PlanetRecipe(
            "biotech:grow_ore_fruit",
            PlanetArchive.MOON,
            METAL_CROP,
            PlanetArchive.key(mineral),
            input,
            cost,
            ticks,
            power,
            ORE_FRUIT,
            amount);
    }

    public static PlanetRecipe filter(String input, int cost, int ticks, long power, int amount) {
        return new PlanetRecipe(
            "biotech:grow_dust_filter",
            PlanetArchive.MOON,
            RUBBER_BONSAI,
            null,
            input,
            cost,
            ticks,
            power,
            FILTER,
            amount);
    }

    /** A new specialization always requires field discovery and research of its own mineral on its own planet. */
    public static PlanetRecipe specialization(String id, String planet, String mineral, String input, int cost,
        int ticks, long power, String output, int amount) {
        return new PlanetRecipe(
            id,
            planet,
            METAL_CROP,
            PlanetArchive.key(mineral),
            input,
            cost,
            ticks,
            power,
            output,
            amount);
    }

    private PlanetRecipe(String id, String planet, String origin, String mineral, String input, int cost, int ticks,
        long power, String output, int amount) {
        this.id = PlanetArchive.key(id);
        this.planet = PlanetArchive.key(planet);
        this.origin = PlanetArchive.key(origin);
        this.mineral = mineral == null ? null : PlanetArchive.key(mineral);
        this.input = PlanetArchive.key(input);
        this.output = PlanetArchive.key(output);
        if (cost <= 0 || ticks <= 0
            || power <= 0
            || amount <= 0
            || input.equals(output)
            || input.equals(mineral)
            || input.equals(origin)
            || GoldenRealm.isReconstructed(input)
            || GoldenRealm.isReconstructed(mineral)
            || GoldenRealm.isReconstructed(output)
            || (mineral != null && (SOIL_POD.equals(output) || FILTER.equals(output)))) {
            throw new IllegalArgumentException("Invalid planetary recipe");
        }
        this.cost = cost;
        this.ticks = ticks;
        this.power = power;
        this.amount = amount;
    }

    public boolean unlocked(PlanetArchive archive) {
        return unlockedBy(archive, Long.MAX_VALUE);
    }

    boolean unlockedBy(PlanetArchive archive, long at) {
        String stage = PlanetArchive.MOON.equals(planet) ? PlanetArchive.LUV : PlanetArchive.ARRAY;
        PlanetArchive.Event record = archive.first(PlanetArchive.ARCHIVE, planet);
        return archive.home() != null && archive.supports(stage)
            && archive.hasOrigin(origin)
            && record != null
            && record.at <= at
            && !input.equals(record.evidence)
            && !output.equals(record.evidence)
            && (mineral == null || archive.studiedBy(planet, mineral, at));
    }

    /** A balance reference only. Count the target mineral in one measured interval, never the miner's mixed load. */
    public static long reference(long targetUnits, long measuredTicks, long elapsedTicks, int chambers) {
        if (targetUnits < 0 || measuredTicks <= 0 || elapsedTicks < 0 || chambers <= 0) {
            throw new IllegalArgumentException("Invalid target-mineral measurement");
        }
        return BigInteger.valueOf(targetUnits)
            .multiply(BigInteger.valueOf(elapsedTicks))
            .multiply(BigInteger.valueOf(chambers))
            .divide(
                BigInteger.valueOf(measuredTicks)
                    .multiply(BigInteger.valueOf(4)))
            .longValueExact();
    }
}
