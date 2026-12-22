package biotech.content.gtnh.stellar;

import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;
import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

import net.minecraft.item.ItemStack;

import biotech.content.gtnh.ark.ArkRecipes;
import biotech.content.plan.Era;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TierEU;
import gregtech.api.util.GTOreDictUnificator;

/** Optional ground equipment, positioned relative to the centre of the existing launch pad. */
public final class StellarRecipes {

    public static final long YIELD = ArkRecipes.GROW / 4 * 3;
    public static final long RECLAIM = Era.UHV.voltage;
    public static final long RESERVE = ArkRecipes.INSTRUMENTS + ArkRecipes.PUMP;
    public static final long LIMIT = Era.UMV.voltage;
    public static final long UNITS_PER_EU = 256;

    public enum Site {

        ARK("life_ark", 0, 0),
        BRAIN("myriad_brain", 0, 1),
        RING("sky_ring", 2, 0),
        SEA("cognition_sea", 2, 1),
        GARDEN("starlit_garden", 3, 0),
        EAST("corona_fall", 4, 0),
        NORTH("corona_fall", 3, -1),
        SOUTH("corona_fall", 3, 1);

        public final String name;
        public final int x, z;

        Site(String name, int x, int z) {
            this.name = name;
            this.x = x;
            this.z = z;
        }
    }

    public static final List<Site> BANKS = Collections
        .unmodifiableList(Arrays.asList(Site.EAST, Site.NORTH, Site.SOUTH));

    private StellarRecipes() {}

    public static void register(Function<String, ItemStack> lookup) {
        assemble(lookup, Site.EAST, 5, TierEU.RECIPE_UEV, ItemList.Electric_Pump_UEV, ItemList.Emitter_UEV);
        assemble(lookup, Site.RING, 6, TierEU.RECIPE_UEV, ItemList.Sensor_UEV, ItemList.Emitter_UEV);
        assemble(lookup, Site.GARDEN, 7, TierEU.RECIPE_UIV, ItemList.Robot_Arm_UIV, ItemList.Sensor_UIV);
        assemble(lookup, Site.SEA, 8, TierEU.RECIPE_UMV, ItemList.Sensor_UMV, ItemList.Electric_Motor_UMV);
    }

    private static void assemble(Function<String, ItemStack> lookup, Site site, int selector, long power,
        ItemList first, ItemList second) {
        GTValues.RA.stdBuilder()
            .itemInputsUnified(
                first.get(1),
                second.get(1),
                GTOreDictUnificator.get(OrePrefixes.plate, Materials.Neutronium, 4))
            .nbtSensitive()
            .circuit(selector)
            .fluidInputs(Materials.SolderingAlloy.getMolten(4 * INGOTS))
            .itemOutputs(lookup.apply("biotech:" + site.name))
            .duration(10 * SECONDS)
            .eut(power)
            .addTo(assemblerRecipes);
    }
}
