package biotech.content.gtnh.street;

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

/** Independent street stations. Each consumes fresh GT parts and a buildable facade, never a working station. */
public final class StreetRecipes {

    private StreetRecipes() {}

    public static void register(Function<String, ItemStack> lookup) {
        assemble(
            lookup,
            "worker_nest",
            1,
            TierEU.RECIPE_EV,
            10,
            1,
            ItemList.Hull_EV.get(1),
            ItemList.Robot_Arm_EV.get(1),
            ItemList.Conveyor_Module_EV.get(1),
            part(lookup, "bus_alloy", 1));
        assemble(
            lookup,
            "prism_bench",
            2,
            TierEU.RECIPE_EV,
            10,
            1,
            ItemList.Hull_EV.get(1),
            ItemList.Sensor_EV.get(1),
            ItemList.Emitter_EV.get(1),
            part(lookup, "glass_crystal", 2));
        assemble(
            lookup,
            "graft_bed",
            3,
            TierEU.RECIPE_HV,
            10,
            1,
            ItemList.Hull_HV.get(1),
            ItemList.Electric_Pump_HV.get(1),
            ItemList.Conveyor_Module_HV.get(1),
            part(lookup, "rib_grove", 1));
        assemble(
            lookup,
            "tide_wharf",
            4,
            TierEU.RECIPE_IV,
            20,
            2,
            ItemList.Hull_IV.get(1),
            ItemList.Conveyor_Module_IV.get(2),
            ItemList.Sensor_IV.get(1),
            part(lookup, "bus_tidal", 1));
        assemble(
            lookup,
            "watch_eye",
            5,
            TierEU.RECIPE_IV,
            20,
            2,
            ItemList.Hull_IV.get(1),
            ItemList.Sensor_IV.get(1),
            ItemList.Emitter_IV.get(1),
            part(lookup, "lamp_cosmos", 1));
        assemble(
            lookup,
            "district_sign",
            6,
            TierEU.RECIPE_EV,
            10,
            1,
            ItemList.Hull_EV.get(1),
            ItemList.Sensor_EV.get(1),
            ItemList.Cover_Screen.get(1),
            part(lookup, "trace_alloy", 1));
        assemble(
            lookup,
            "flower_rack",
            7,
            TierEU.RECIPE_EV,
            10,
            1,
            ItemList.Hull_EV.get(1),
            ItemList.Conveyor_Module_EV.get(2),
            ItemList.Sensor_EV.get(1),
            part(lookup, "outlet_grove", 1));
        assemble(
            lookup,
            "return_gallery",
            8,
            TierEU.RECIPE_LuV,
            20,
            4,
            ItemList.Hull_LuV.get(1),
            ItemList.Electric_Pump_LuV.get(1),
            ItemList.Conveyor_Module_LuV.get(1),
            part(lookup, "bus_grove", 1));
    }

    private static ItemStack part(Function<String, ItemStack> lookup, String name, int count) {
        ItemStack unit = lookup.apply("biotech:" + name);
        if (unit == null || unit.getItem() == null || unit.stackSize != 1 || unit.hasTagCompound())
            throw new IllegalStateException("Missing or invalid street part biotech:" + name);
        ItemStack copy = unit.copy();
        copy.stackSize = count;
        return copy;
    }

    private static void assemble(Function<String, ItemStack> lookup, String name, int circuit, long power, int seconds,
        int ingots, ItemStack... inputs) {
        ItemStack output = part(lookup, name, 1);
        for (int i = 0; i < inputs.length; ++i) {
            ItemStack input = inputs[i];
            if (input == null || input.getItem() == null
                || input.stackSize < 1
                || input.stackSize > input.getMaxStackSize()
                || input.hasTagCompound())
                throw new IllegalStateException("Invalid street ingredient " + name + " slot " + (i + 1));
        }
        FluidStack solder = Materials.SolderingAlloy.getMolten(ingots * INGOTS);
        if (solder == null || solder.getFluid() == null) throw new IllegalStateException("Missing solder for " + name);
        Collection<GTRecipe> added = GTValues.RA.stdBuilder()
            .itemInputsUnified(inputs)
            .nbtSensitive()
            .circuit(circuit)
            .fluidInputs(solder)
            .itemOutputs(output)
            .duration(seconds * SECONDS)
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
