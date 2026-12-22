package biotech.content.gtnh.corridor;

import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;
import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import java.util.function.Function;

import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;

import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TierEU;
import gregtech.api.util.GTOreDictUnificator;

/** The two walls build on a single EV root tile. Project variants in every slot must be unmodified. */
public final class CorridorLinkRecipes {

    private CorridorLinkRecipes() {}

    public static void register(Function<String, ItemStack> lookup) {
        assemble(
            lookup.apply("biotech:root_tile"),
            11,
            Materials.Polyethylene,
            lookup.apply("biotech:frame_grove"),
            GTOreDictUnificator.get(OrePrefixes.frameGt, Materials.Titanium, 1),
            ItemList.Conveyor_Module_EV.get(1),
            ItemList.Sensor_EV.get(1));
        assemble(
            lookup.apply("biotech:bud_wall"),
            12,
            Materials.SolderingAlloy,
            lookup.apply("biotech:root_tile"),
            new ItemStack(Blocks.chest),
            ItemList.Robot_Arm_EV.get(1));
        assemble(
            lookup.apply("biotech:honey_membrane"),
            13,
            Materials.SolderingAlloy,
            lookup.apply("biotech:root_tile"),
            ItemList.Conveyor_Module_EV.get(2),
            ItemList.Sensor_EV.get(1));
    }

    private static void assemble(ItemStack product, int selector, Materials fluid, ItemStack... ingredients) {
        GTValues.RA.stdBuilder()
            .itemInputsUnified(ingredients)
            .nbtSensitive()
            .circuit(selector)
            .fluidInputs(fluid.getMolten(INGOTS))
            .itemOutputs(product)
            .duration(10 * SECONDS)
            .eut(TierEU.RECIPE_EV)
            .addTo(assemblerRecipes);
    }
}
