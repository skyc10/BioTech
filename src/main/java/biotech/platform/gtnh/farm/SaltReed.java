package biotech.platform.gtnh.farm;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.WorkbenchRecipe;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.Materials;
import gregtech.api.recipe.RecipeMaps;

public final class SaltReed {

    public static WildPlant plant;
    public static net.minecraft.item.Item seed, crystal;

    private SaltReed() {}

    public static void register() {
        plant = new WildPlant("salt_reed", WildPlants.SALT_REED, WildPlant.Habitat.COAST, 1, 9, false);
        plant.register();
        seed = plant.seed;
        crystal = plant.product;
    }

    public static void recipes() {
        WorkbenchRecipe
            .add(new ItemStack(seed), " S ", "RWR", " S ", 'S', Items.wheat_seeds, 'R', Items.reeds, 'W', Blocks.sand);
        // Keep the LV bath gate of Salty Root. No rock salt, saltpeter or other by-products.
        GTValues.RA.stdBuilder()
            .itemInputs(new ItemStack(crystal, 4))
            .fluidInputs(Materials.Water.getFluid(250))
            .itemOutputs(Materials.Salt.getDust(1))
            .duration(200)
            .eut(30)
            .addTo(RecipeMaps.chemicalBathRecipes);
    }
}
