package biotech.content.gtnh.canopy;

import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;
import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import java.util.function.Function;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import biotech.content.plan.CanopyPlan;
import biotech.content.plan.CanopyPlan.Shelf;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.TierEU;

/** Leave the installed solar reader and digester in service. Both console recipes consume a spare upstream part. */
public final class CanopyRecipes {

    private CanopyRecipes() {}

    public static void register(Function<String, ItemStack> lookup) {
        GTValues.RA.stdBuilder()
            .itemInputsUnified(
                lookup.apply("biotech:solar_field"),
                ItemList.Hull_IV.get(1),
                ItemList.Sensor_IV.get(1),
                ItemList.Emitter_IV.get(2),
                panels(lookup, "glass_crystal", 4))
            .nbtSensitive()
            .circuit(9)
            .fluidInputs(Materials.SolderingAlloy.getMolten(2 * INGOTS))
            .itemOutputs(lookup.apply("biotech:" + CanopyPlan.ARRAY))
            .duration(20 * SECONDS)
            .eut(TierEU.RECIPE_IV)
            .addTo(assemblerRecipes);
        GTValues.RA.stdBuilder()
            .itemInputsUnified(
                lookup.apply("biotech:life_index"),
                ItemList.Hull_LuV.get(1),
                ItemList.Conveyor_Module_LuV.get(2),
                ItemList.Sensor_LuV.get(1),
                panels(lookup, "frond_tree", 4))
            .nbtSensitive()
            .circuit(10)
            .fluidInputs(Materials.SolderingAlloy.getMolten(4 * INGOTS))
            .itemOutputs(lookup.apply("biotech:" + CanopyPlan.TREE))
            .duration(20 * SECONDS)
            .eut(TierEU.RECIPE_LuV)
            .addTo(assemblerRecipes);
    }

    private static ItemStack panels(Function<String, ItemStack> lookup, String part, int amount) {
        ItemStack stack = lookup.apply("biotech:" + part)
            .copy();
        stack.stackSize = amount;
        return stack;
    }

    /** Explicit vanilla identities, including the exact tree species. No generic ore-dictionary fallback. */
    public static Shelf shelf(ItemStack stack) {
        if (stack == null || stack.getItem() == null
            || stack.hasTagCompound()
            || stack.stackSize < 1
            || stack.stackSize > Math.min(64, stack.getMaxStackSize())) return null;
        Item item = stack.getItem();
        int meta = stack.getItemDamage();
        if (meta == 0 && item == Items.wheat) return Shelf.WHEAT;
        if (meta == 0 && item == Items.apple || meta >= 0 && meta <= 3 && item == Item.getItemFromBlock(Blocks.log)
            || meta >= 0 && meta <= 1 && item == Item.getItemFromBlock(Blocks.log2)) return Shelf.FOREST;
        return null;
    }
}
