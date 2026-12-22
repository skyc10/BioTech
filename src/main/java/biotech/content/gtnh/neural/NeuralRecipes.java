package biotech.content.gtnh.neural;

import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;
import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import java.util.function.Function;

import net.minecraft.item.ItemStack;

import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.TierEU;

/** The lower two controls use IV parts. The shared dispatcher and readout each need their own UV hardware. */
public final class NeuralRecipes {

    private NeuralRecipes() {}

    public static void register(Function<String, ItemStack> lookup) {
        assemble(
            lookup,
            NeuralLayout.SYNAPSE,
            TierEU.RECIPE_IV,
            2,
            20,
            lookup.apply("biotech:root_tile"),
            lookup.apply("biotech:bud_wall"),
            ItemList.Hull_IV.get(1),
            ItemList.Conveyor_Module_IV.get(2),
            ItemList.Sensor_IV.get(1));
        assemble(
            lookup,
            NeuralLayout.CAD,
            TierEU.RECIPE_IV,
            2,
            20,
            lookup.apply("biotech:ring_window"),
            lookup.apply("biotech:" + NeuralLayout.VALVE),
            ItemList.Hull_IV.get(1),
            ItemList.Sensor_IV.get(2),
            ItemList.Cover_Screen.get(1));
        assemble(
            lookup,
            NeuralLayout.HIVE,
            TierEU.RECIPE_UV,
            8,
            40,
            lookup.apply("biotech:swarm_dispatcher"),
            lookup.apply("biotech:" + NeuralLayout.SYNAPSE.name),
            ItemList.Hull_UV.get(1),
            ItemList.Robot_Arm_UV.get(2),
            ItemList.Conveyor_Module_UV.get(2));
        assemble(
            lookup,
            NeuralLayout.EYE,
            TierEU.RECIPE_UV,
            8,
            40,
            lookup.apply("biotech:ring_window"),
            lookup.apply("biotech:" + NeuralLayout.CAD.name),
            ItemList.Hull_UV.get(1),
            ItemList.Sensor_UV.get(2),
            ItemList.Cover_Screen.get(2));
    }

    private static void assemble(Function<String, ItemStack> lookup, NeuralLayout station, long power, int solder,
        int seconds, ItemStack... ingredients) {
        GTValues.RA.stdBuilder()
            .itemInputsUnified(ingredients)
            .nbtSensitive()
            .circuit(station.selector)
            .fluidInputs(Materials.SolderingAlloy.getMolten(solder * INGOTS))
            .itemOutputs(lookup.apply("biotech:" + station.name))
            .duration(seconds * SECONDS)
            .eut(power)
            .addTo(assemblerRecipes);
    }
}
