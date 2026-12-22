package biotech.content.gtnh.mendel;

import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import java.util.function.Function;

import net.minecraft.item.ItemStack;

import biotech.integrations.cropsnh.mendel.Mendel;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TierEU;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTOreDictUnificator;

/** Upgrade a plain Life Index with the reader components of the GT HV scanner. The generator stays in the world. */
public final class MendelBenchRecipe {

    private MendelBenchRecipe() {}

    public static void register(Function<String, ItemStack> lookup) {
        // CropsNH registers the generator during init. The adapter rejects absent or incompatible installations.
        if (!Mendel.generator(GregTechAPI.METATILEENTITIES[Mendel.GENERATOR_ID])) return;
        GTValues.RA.stdBuilder()
            .itemInputsUnified(
                lookup.apply("biotech:life_index"),
                ItemList.Hull_HV.get(1),
                ItemList.Sensor_HV.get(1),
                ItemList.Emitter_HV.get(1),
                GTOreDictUnificator.get(OrePrefixes.cableGt01, Materials.Gold, 2))
            .nbtSensitive()
            .circuit(7)
            .fluidInputs(Materials.SolderingAlloy.getMolten(INGOTS))
            .itemOutputs(lookup.apply("biotech:mendel_lab"))
            .duration(10 * SECONDS)
            .eut(TierEU.RECIPE_HV)
            .addTo(RecipeMaps.assemblerRecipes);
    }
}
