package biotech.content.gtnh;

import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;
import static gregtech.api.util.GTRecipeBuilder.INGOTS;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.platinum.RecipeContract;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.TierEU;

public final class ConstructionRecipe {

    private ConstructionRecipe() {}

    public static RecipeContract nursery(Block terminal, Block nursery) {
        return new RecipeContract("assemble_nursery", assemblerRecipes, TierEU.IV, TierEU.RECIPE_IV, 600, 10, 0)
            .in("terminal", new ItemStack(terminal))
            .in("hull", ItemList.Hull_IV.get(1))
            .in("arm", ItemList.Robot_Arm_IV.get(2))
            .in("sensor", ItemList.Sensor_IV.get(1))
            .in("solder", Materials.SolderingAlloy.getMolten(4 * INGOTS))
            .out("industrial_nursery", new ItemStack(nursery));
    }

    public static RecipeContract terminal(Block frame, Block terminal) {
        return new RecipeContract("assemble_terminal", assemblerRecipes, TierEU.EV, TierEU.RECIPE_EV, 400, 9, 0)
            .in("hull", ItemList.Hull_EV.get(1))
            .in("arm", ItemList.Robot_Arm_EV.get(1))
            .in("sensor", ItemList.Sensor_EV.get(1))
            .in("frame", new ItemStack(frame, 2))
            .in("solder", Materials.SolderingAlloy.getMolten(2 * INGOTS))
            .out("construction_terminal", new ItemStack(terminal));
    }
}
