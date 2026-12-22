package biotech.content.gtnh.garden;

import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import java.util.function.Function;

import net.minecraft.item.ItemStack;

import biotech.content.plan.Era;
import biotech.content.plan.GardenPlan;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TierEU;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTOreDictUnificator;

/** The coordinator is an Eden upgrade. Every growing bed still needs its own Eden and energy hatch. */
public final class HangingGardensRecipe {

    private HangingGardensRecipe() {}

    public static void register(Function<String, ItemStack> lookup) {
        GTValues.RA.stdBuilder()
            .itemInputsUnified(
                lookup.apply(Era.HV.machine),
                ItemList.Sensor_HV.get(1),
                ItemList.Conveyor_Module_HV.get(2),
                GTOreDictUnificator.get(OrePrefixes.cableGt01, Materials.Gold, 2))
            .nbtSensitive()
            .circuit(8)
            .fluidInputs(Materials.SolderingAlloy.getMolten(INGOTS))
            .itemOutputs(lookup.apply(GardenPlan.STATION))
            .duration(10 * SECONDS)
            .eut(TierEU.RECIPE_HV)
            .addTo(RecipeMaps.assemblerRecipes);
    }
}
