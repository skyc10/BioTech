package biotech.content.gtnh.water;

import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;
import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import java.util.Collection;
import java.util.function.Function;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.TierEU;
import gregtech.api.util.GTRecipe;

/** Assembly only. A second station never consumes the existing pool, its contents or a purification plant. */
public final class WaterRecipes {

    private WaterRecipes() {}

    public static void register(Function<String, ItemStack> lookup) {
        assemble(
            lookup,
            "clean_pool",
            9,
            TierEU.RECIPE_LuV,
            20 * SECONDS,
            4 * INGOTS,
            ItemList.Hull_LuV.get(1),
            ItemList.Electric_Pump_LuV.get(1),
            ItemList.Sensor_LuV.get(1),
            part(lookup, "glass_lung", 2));
        assemble(
            lookup,
            "world_kidney",
            10,
            TierEU.RECIPE_ZPM,
            30 * SECONDS,
            6 * INGOTS,
            ItemList.Hull_ZPM.get(1),
            ItemList.Electric_Pump_ZPM.get(1),
            ItemList.Sensor_ZPM.get(1),
            part(lookup, "glass_lung", 2),
            part(lookup, "bus_lung", 2));
    }

    private static ItemStack part(Function<String, ItemStack> lookup, String name, int count) {
        ItemStack unit = lookup.apply("biotech:" + name);
        if (unit == null || unit.getItem() == null || unit.stackSize != 1 || unit.hasTagCompound())
            throw new IllegalStateException("Missing or invalid water station part biotech:" + name);
        ItemStack stack = unit.copy();
        stack.stackSize = count;
        return stack;
    }

    private static void assemble(Function<String, ItemStack> lookup, String name, int circuit, long power, int ticks,
        int amount, ItemStack... inputs) {
        ItemStack output = part(lookup, name, 1);
        for (int i = 0; i < inputs.length; ++i) {
            ItemStack stack = inputs[i];
            if (stack == null || stack.getItem() == null
                || stack.stackSize < 1
                || stack.stackSize > stack.getMaxStackSize()
                || stack.hasTagCompound())
                throw new IllegalStateException("Invalid water station ingredient " + name + " slot " + (i + 1));
        }
        FluidStack solder = Materials.SolderingAlloy.getMolten(amount);
        if (solder == null || solder.getFluid() == null) throw new IllegalStateException("Missing solder for " + name);
        Collection<GTRecipe> added = GTValues.RA.stdBuilder()
            .itemInputsUnified(inputs)
            .nbtSensitive()
            .circuit(circuit)
            .fluidInputs(solder)
            .itemOutputs(output)
            .duration(ticks)
            .eut(power)
            .addTo(assemblerRecipes);
        if (added.size() != 1) throw new IllegalStateException("Expected one assembler recipe for biotech:" + name);
        GTRecipe recipe = added.iterator()
            .next();
        if (!recipe.mEnabled || recipe.mFakeRecipe
            || recipe.mHidden
            || recipe.mOutputs.length != 1
            || !ItemStack.areItemStacksEqual(output, recipe.mOutputs[0]))
            throw new IllegalStateException("Unavailable assembler output biotech:" + name);
    }
}
