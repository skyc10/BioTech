package biotech.content.gtnh.archipelago;

import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;
import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import java.util.function.Function;

import net.minecraft.item.ItemStack;

import biotech.content.gtnh.platinum.RecipeContract;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TierEU;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;

public final class ReefRecipes {

    public static final String STATION = "coral_reef";
    public static final int RODS = 4;
    public static final int SELECTOR = 4;

    private ReefRecipes() {}

    public static void register(Function<String, ItemStack> lookup) {
        ItemStack ribs = lookup.apply("biotech:rib_reef");
        ribs.stackSize = 2;
        GTValues.RA.stdBuilder()
            .itemInputsUnified(
                lookup.apply("biotech:ring_window"),
                ItemList.Hull_IV.get(1),
                ItemList.Robot_Arm_IV.get(2),
                ItemList.Conveyor_Module_IV.get(2),
                ribs)
            .nbtSensitive()
            .circuit(2)
            .fluidInputs(Materials.SolderingAlloy.getMolten(4 * INGOTS))
            .itemOutputs(lookup.apply("biotech:" + STATION))
            .duration(30 * SECONDS)
            .eut(TierEU.RECIPE_IV)
            .addTo(assemblerRecipes);
    }

    public static ItemStack rods(int amount) {
        return GTOreDictUnificator.get(OrePrefixes.stick, Materials.TungstenSteel, amount);
    }

    /** GT's own LoaderMetaPipeEntities.registerFrames recipe. Never install a replacement. */
    public static GTRecipe support(long voltage) {
        int power = GTUtility.calculateRecipeEU(Materials.TungstenSteel, 7);
        return new RecipeContract("reef_support", assemblerRecipes, voltage, power, 3 * SECONDS + 4, SELECTOR, 0)
            .in("stick/tungsten_steel", rods(RODS))
            .out("frame/tungsten_steel", PearlRecipes.frame())
            .match();
    }

    /** Each decreasing stack must still identify only the original recipe, including the first large stack. */
    public static boolean unique(long voltage, GTRecipe expected, int batches) {
        for (int n = batches; n > 1; n--) {
            GTRecipe[] matches = assemblerRecipes.findRecipeQuery()
                .items(rods(n * RODS), GTUtility.getIntegratedCircuit(SELECTOR))
                .voltage(voltage)
                .findAll()
                .limit(2)
                .toArray(GTRecipe[]::new);
            if (matches.length != 1 || matches[0] != expected) return false;
        }
        return batches > 0;
    }
}
