package biotech.content.gtnh.refinery;

import static biotech.content.plan.RefineryPlan.OCEAN;
import static biotech.content.plan.RefineryPlan.REFINERY;
import static biotech.content.plan.RefineryPlan.SAC;
import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import java.util.function.Function;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import biotech.content.plan.RefineryPlan;
import biotech.content.plan.RefineryPlan.Cut;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TierEU;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;

/** Only the three distribution consoles are registered here. The four cuts belong to GT5U. */
public final class RefineryRecipes {

    private static final ItemList[] TOOLS = { ItemList.Machine_LV_Distillery, ItemList.Machine_MV_Distillery,
        ItemList.Machine_HV_Distillery, ItemList.Machine_EV_Distillery, ItemList.Machine_IV_Distillery };

    private RefineryRecipes() {}

    public static void register(Function<String, ItemStack> lookup) {
        assemble(
            lookup.apply("biotech:" + SAC.name),
            7,
            TierEU.RECIPE_EV,
            lookup.apply("biotech:liquid_lung"),
            ItemList.Hull_EV.get(1),
            ItemList.Electric_Pump_EV.get(1),
            ItemList.Sensor_EV.get(1),
            ItemList.Machine_LV_Distillery.get(1));
        assemble(
            lookup.apply("biotech:" + REFINERY.name),
            8,
            TierEU.RECIPE_IV,
            lookup.apply("biotech:" + SAC.name),
            ItemList.Hull_IV.get(1),
            ItemList.Electric_Pump_IV.get(2),
            ItemList.Sensor_IV.get(1),
            lookup.apply("biotech:outlet_flesh"));
        assemble(
            lookup.apply("biotech:" + OCEAN.name),
            9,
            TierEU.RECIPE_UEV,
            lookup.apply("biotech:" + REFINERY.name),
            ItemList.Hull_UEV.get(1),
            ItemList.Electric_Pump_UEV.get(4),
            ItemList.Sensor_UEV.get(1),
            GTOreDictUnificator.get(OrePrefixes.plate, Materials.Neutronium, 4));
    }

    private static void assemble(ItemStack console, int selector, long power, ItemStack... components) {
        GTValues.RA.stdBuilder()
            .itemInputsUnified(components)
            .nbtSensitive()
            .circuit(selector)
            .fluidInputs(Materials.SolderingAlloy.getMolten(4 * INGOTS))
            .itemOutputs(console)
            .duration(20 * SECONDS)
            .eut(power)
            .addTo(RecipeMaps.assemblerRecipes);
    }

    public static ItemStack tool(int tier) {
        if (tier < 1 || tier > TOOLS.length || !TOOLS[tier - 1].hasBeenSet()) return null;
        return TOOLS[tier - 1].get(1);
    }

    public static boolean supports(int id, int tier, long voltage) {
        ItemStack sample = tool(tier);
        return sample != null && sample.getItemDamage() == id && voltage == GTValues.V[tier];
    }

    public static FluidStack oil(int amount) {
        return Materials.Oil.getFluid(amount);
    }

    public static FluidStack product(Cut cut, int amount) {
        switch (cut) {
            case HEAVY:
                return Materials.SulfuricHeavyFuel.getFluid(amount);
            case LIGHT:
                return Materials.SulfuricLightFuel.getFluid(amount);
            case NAPHTHA:
                return Materials.SulfuricNaphtha.getFluid(amount);
            case GAS:
                return Materials.SulfuricGas.getGas(amount);
            default:
                throw new IllegalArgumentException("Unrecognized cut");
        }
    }

    public static Cut selected(ItemStack setting) {
        if (setting == null || setting.stackSize != 0 || setting.hasTagCompound()) return null;
        for (Cut cut : Cut.values()) {
            if (ItemStack.areItemStacksEqual(setting, GTUtility.getIntegratedCircuit(cut.circuit))) return cut;
        }
        return null;
    }

    private static GTRecipe find(Cut cut, long voltage, int amount) {
        GTRecipe[] matches = RecipeMaps.distilleryRecipes.findRecipeQuery()
            .items(GTUtility.getIntegratedCircuit(cut.circuit))
            .fluids(oil(amount))
            .voltage(voltage)
            .findAll()
            .limit(2)
            .toArray(GTRecipe[]::new);
        return matches.length == 1 ? matches[0] : null;
    }

    /** GT5U 5.09.54.279 DistilleryRecipes divides cuts 2 and 4 by two. Never combine tower yields here. */
    public static GTRecipe match(Cut cut, long voltage) {
        FluidStack input = oil(cut.oil);
        FluidStack output = product(cut, cut.product);
        if (!plain(input) || !plain(output) || input.isFluidEqual(output) || !ItemList.Circuit_Integrated.hasBeenSet())
            return null;
        GTRecipe recipe = find(cut, voltage, cut.oil);
        if (recipe == null || recipe.getClass() != GTRecipe.class
            || !recipe.mEnabled
            || recipe.mFakeRecipe
            || recipe.mHidden
            || recipe.mAltFluidInputs != null
            || recipe.mSpecialItems != null
            || recipe.mNeedsEmptyOutput
            || recipe.mSpecialValue != 0
            || !recipe.getMetadataStorage()
                .getEntries()
                .isEmpty()
            || recipe.mDuration != cut.ticks
            || recipe.mEUt != Cut.POWER
            || recipe.mInputs.length != 1
            || selected(recipe.mInputs[0]) != cut
            || recipe.getInputChance(0) != 10000
            || recipe.mOutputs.length != 0
            || recipe.mFluidInputs.length != 1
            || recipe.mFluidOutputs.length != 1
            || recipe.getFluidInputChance(0) != 10000
            || recipe.getFluidOutputChance(0) != 10000
            || !input.isFluidStackIdentical(recipe.mFluidInputs[0])
            || !output.isFluidStackIdentical(recipe.mFluidOutputs[0])) return null;
        return recipe;
    }

    /** Every decreasing oil level must select the very same recipe as the final run. */
    public static boolean unique(Cut cut, long voltage, GTRecipe expected, int amount) {
        if (expected == null || amount < cut.oil
            || amount > RefineryPlan.OCEAN.limit * cut.oil
            || amount % cut.oil != 0) return false;
        for (int stock = amount; stock > cut.oil; stock -= cut.oil) {
            if (find(cut, voltage, stock) != expected) return false;
        }
        return true;
    }

    private static boolean plain(FluidStack fluid) {
        return fluid != null && fluid.getFluid() != null && fluid.amount > 0 && fluid.tag == null;
    }
}
