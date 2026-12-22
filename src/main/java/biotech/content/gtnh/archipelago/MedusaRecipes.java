package biotech.content.gtnh.archipelago;

import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;
import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import java.util.function.Function;

import net.minecraft.item.ItemStack;

import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.TierEU;

/** Optional upstream sorter. No part of the reef's construction requires a Medusa. */
public final class MedusaRecipes {

    public static final String STATION = "sky_medusa";

    private MedusaRecipes() {}

    public static void register(Function<String, ItemStack> lookup) {
        ItemStack ribs = lookup.apply("biotech:rib_medusa");
        ribs.stackSize = 2;
        GTValues.RA.stdBuilder()
            .itemInputsUnified(
                lookup.apply("biotech:ring_window"),
                ItemList.Hull_LuV.get(1),
                ItemList.Robot_Arm_LuV.get(1),
                ItemList.Sensor_LuV.get(1),
                ribs)
            .nbtSensitive()
            .circuit(1)
            .fluidInputs(Materials.SolderingAlloy.getMolten(4 * INGOTS))
            .itemOutputs(lookup.apply("biotech:" + STATION))
            .duration(30 * SECONDS)
            .eut(TierEU.RECIPE_LuV)
            .addTo(assemblerRecipes);
    }
}
