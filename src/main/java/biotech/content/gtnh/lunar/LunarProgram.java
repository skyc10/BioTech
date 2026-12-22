package biotech.content.gtnh.lunar;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import biotech.content.plan.Era;
import biotech.core.planet.GoldenRealm;
import biotech.core.planet.PlanetArchive;
import biotech.core.planet.PlanetRecipe;

/** BioTech sample prices only. No GT silver, lunar ore, harvest rate or machine throughput is assigned here. */
public final class LunarProgram {

    public static final int MOON_DIMENSION = 28;
    public static final String PROVIDER = "micdoodle8.mods.galacticraft.core.dimension.WorldProviderMoon";
    public static final String STONE = "biotech:moonstone_sample";
    public static final String SILVER = "biotech:lunar_silver";
    public static final String ORIGIN = "biotech:lunar_silver_origin";
    public static final String WATER = "biotech:water";
    public static final String ESSENCE = "biotech:lunar_essence";
    public static final String SITE = "biotech:home/dim/";
    public static final String LANDING = "biotech:moon/28/";
    public static final int BUCKET = 1000;
    public static final int SURVEY_EU = 32;
    public static final PlanetRecipe FRUIT = PlanetRecipe.ore(SILVER, WATER, BUCKET, 1, Era.UHV.voltage, 1);
    public static final List<PlanetRecipe> RECIPES = Collections.singletonList(FRUIT);
    private static final Set<String> KEYS = new HashSet<>(
        Arrays.asList(
            STONE,
            SILVER,
            ORIGIN,
            WATER,
            ESSENCE,
            PlanetArchive.MOON,
            PlanetArchive.ARRAY,
            PlanetRecipe.METAL_CROP,
            PlanetRecipe.ORE_FRUIT));

    private LunarProgram() {}

    public static GoldenRealm reconstruction(UUID team) {
        return new GoldenRealm(
            team,
            "biotech:rebuild_lunar_sample",
            SILVER,
            ORIGIN,
            WATER,
            BUCKET,
            ESSENCE,
            1,
            Era.UEV.voltage,
            Era.UEV.voltage,
            1,
            1);
    }

    /** Refuse malformed dynamic keys on save reload, including copied aliases such as dimension 00. */
    public static boolean known(String key) {
        if (key == null) return false;
        if (KEYS.contains(key)) return true;
        try {
            if (key.startsWith(SITE)) {
                int dim = Integer.parseInt(key.substring(SITE.length()));
                return dim != MOON_DIMENSION && key.equals(SITE + dim);
            }
            if (key.startsWith(LANDING)) {
                return key.equals(LANDING + UUID.fromString(key.substring(LANDING.length())));
            }
        } catch (IllegalArgumentException malformed) {
            return false;
        }
        return false;
    }
}
