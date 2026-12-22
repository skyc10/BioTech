package biotech.content.gtnh.planet;

import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;
import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import java.util.function.Function;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.TierEU;

/** An optional UHV locator. A home pass can only be issued against an existing study at a real workstation. */
public final class HomeRecipe {

    public static final String NAME = "home_core";

    private HomeRecipe() {}

    public static void register(Function<String, ItemStack> lookup) {
        GTValues.RA.stdBuilder()
            .itemInputsUnified(
                lookup.apply("biotech:ring_window"),
                ItemList.Hull_MAX.get(1),
                ItemList.Sensor_UHV.get(1),
                ItemList.Emitter_UHV.get(1),
                new ItemStack(Items.compass))
            .nbtSensitive()
            .circuit(4)
            .fluidInputs(Materials.SolderingAlloy.getMolten(8 * INGOTS))
            .itemOutputs(lookup.apply("biotech:" + NAME))
            .duration(40 * SECONDS)
            .eut(TierEU.RECIPE_UHV)
            .addTo(assemblerRecipes);
    }
}
