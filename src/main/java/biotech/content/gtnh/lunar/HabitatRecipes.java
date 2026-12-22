package biotech.content.gtnh.lunar;

import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;
import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import java.util.function.Function;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.plan.HabitatPlan;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.TierEU;

/** Ground equipment. The LuV chamber still requires an existing UHV delivery and a real UHV supply. */
public final class HabitatRecipes {

    private HabitatRecipes() {}

    public static void register(Function<String, ItemStack> lookup) {
        GTValues.RA.stdBuilder()
            .itemInputsUnified(
                lookup.apply("biotech:hanging_gardens"),
                ItemList.Hull_LuV.get(1),
                ItemList.Sensor_LuV.get(1),
                ItemList.Electric_Pump_LuV.get(2),
                ItemList.Emitter_LuV.get(1))
            .nbtSensitive()
            .circuit(13)
            .fluidInputs(Materials.SolderingAlloy.getMolten(4 * INGOTS))
            .itemOutputs(lookup.apply("biotech:" + HabitatPlan.CHAMBER))
            .duration(30 * SECONDS)
            .eut(TierEU.RECIPE_LuV)
            .addTo(assemblerRecipes);
        GTValues.RA.stdBuilder()
            .itemInputsUnified(
                lookup.apply("biotech:eden"),
                ItemList.Hull_MAX.get(1),
                ItemList.Sensor_UHV.get(2),
                ItemList.Electric_Pump_UHV.get(2),
                ItemList.Emitter_UHV.get(1))
            .nbtSensitive()
            .circuit(14)
            .fluidInputs(Materials.SolderingAlloy.getMolten(8 * INGOTS))
            .itemOutputs(lookup.apply("biotech:" + HabitatPlan.CRADLE))
            .duration(40 * SECONDS)
            .eut(TierEU.RECIPE_UHV)
            .addTo(assemblerRecipes);
        GTValues.RA.stdBuilder()
            .itemInputsUnified(
                lookup.apply("biotech:seed_atlas"),
                ItemList.Hull_LuV.get(1),
                ItemList.Sensor_LuV.get(1),
                ItemList.Robot_Arm_LuV.get(1),
                new ItemStack(Items.clock))
            .nbtSensitive()
            .circuit(15)
            .fluidInputs(Materials.SolderingAlloy.getMolten(4 * INGOTS))
            .itemOutputs(lookup.apply("biotech:" + HabitatPlan.CATHEDRAL))
            .duration(20 * SECONDS)
            .eut(TierEU.RECIPE_LuV)
            .addTo(assemblerRecipes);
    }
}
