package biotech.content.gtnh.archipelago;

import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;
import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import java.util.function.Function;

import net.minecraft.item.ItemStack;

import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TierEU;
import gregtech.api.util.GTOreDictUnificator;

/** Two independent shore stations. The GT UHV machine hull is called Hull_MAX in 2.9.3. */
public final class RefitRecipes {

    public static final String CONCH = "echo_conch";
    public static final String DOCK = "leviathan_dock";

    private RefitRecipes() {}

    public static void register(Function<String, ItemStack> lookup) {
        GTValues.RA.stdBuilder()
            .itemInputsUnified(
                lookup.apply("biotech:ring_window"),
                ItemList.Hull_ZPM.get(1),
                ItemList.Sensor_ZPM.get(1),
                ItemList.Conveyor_Module_ZPM.get(2),
                GTOreDictUnificator.get(OrePrefixes.frameGt, Materials.TungstenSteel, 2))
            .nbtSensitive()
            .circuit(4)
            .fluidInputs(Materials.SolderingAlloy.getMolten(6 * INGOTS))
            .itemOutputs(lookup.apply("biotech:" + CONCH))
            .duration(30 * SECONDS)
            .eut(TierEU.RECIPE_ZPM)
            .addTo(assemblerRecipes);
        GTValues.RA.stdBuilder()
            .itemInputsUnified(
                lookup.apply(PearlRecipes.STATION),
                ItemList.Hull_MAX.get(1),
                ItemList.Robot_Arm_UHV.get(2),
                ItemList.Sensor_UHV.get(1))
            .nbtSensitive()
            .circuit(5)
            .fluidInputs(Materials.SolderingAlloy.getMolten(8 * INGOTS))
            .itemOutputs(lookup.apply("biotech:" + DOCK))
            .duration(40 * SECONDS)
            .eut(TierEU.RECIPE_UHV)
            .addTo(assemblerRecipes);
    }
}
