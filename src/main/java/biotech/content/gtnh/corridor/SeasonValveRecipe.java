package biotech.content.gtnh.corridor;

import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;
import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import java.util.function.Function;

import net.minecraft.item.ItemStack;

import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.TierEU;

/** Combine the feed and return walls. The selector holds no inventory of its own. */
public final class SeasonValveRecipe {

    private SeasonValveRecipe() {}

    public static void register(Function<String, ItemStack> lookup) {
        GTValues.RA.stdBuilder()
            .itemInputsUnified(
                lookup.apply("biotech:bud_wall"),
                lookup.apply("biotech:honey_membrane"),
                ItemList.Conveyor_Module_IV.get(2),
                ItemList.Sensor_IV.get(1))
            .nbtSensitive()
            .circuit(3)
            .fluidInputs(Materials.SolderingAlloy.getMolten(2 * INGOTS))
            .itemOutputs(lookup.apply("biotech:season_valve"))
            .duration(20 * SECONDS)
            .eut(TierEU.RECIPE_IV)
            .addTo(assemblerRecipes);
    }
}
