package biotech.content.gtnh.garden;

import static biotech.content.plan.DigesterPlan.BREW;
import static biotech.content.plan.DigesterPlan.MIX;
import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import java.util.function.Function;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.oredict.OreDictionary;

import biotech.content.plan.DigesterPlan;
import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.Mods;
import gregtech.api.enums.TierEU;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;

/** Register only the console. Both operations must already exist in the running GT pack. */
public final class DigesterRecipes {

    public final GTRecipe mixer, brewery;
    private final Item compost;

    private DigesterRecipes(Item compost, GTRecipe mixer, GTRecipe brewery) {
        this.compost = compost;
        this.mixer = mixer;
        this.brewery = brewery;
    }

    public static void register(Function<String, ItemStack> lookup) {
        GTValues.RA.stdBuilder()
            .itemInputsUnified(
                lookup.apply("biotech:life_index"),
                ItemList.Hull_HV.get(1),
                ItemList.Electric_Pump_HV.get(1),
                ItemList.Conveyor_Module_HV.get(2))
            .nbtSensitive()
            .circuit(3)
            .fluidInputs(Materials.SolderingAlloy.getMolten(INGOTS))
            .itemOutputs(lookup.apply(DigesterPlan.STATION))
            .duration(10 * SECONDS)
            .eut(TierEU.RECIPE_HV)
            .addTo(RecipeMaps.assemblerRecipes);
    }

    public DigesterPlan select(ItemStack sample) {
        if (sample == null || sample.hasTagCompound()
            || (sample.getItem() != Items.wheat && sample.getItem() != compost)
            || !new ItemStack(sample.getItem()).isItemEqual(sample)
            || sample.stackSize < 1
            || sample.stackSize > Math.min(64, sample.getMaxStackSize())) return null;
        return sample.getItem() == Items.wheat ? MIX : BREW;
    }

    /** Extra water or dirt must not select an unverified second recipe. Only query detached stacks. */
    public boolean unique(DigesterPlan stage, ItemStack dirt, FluidStack water) {
        return stage == MIX
            ? find(
                RecipeMaps.mixerRecipes,
                water.copy(),
                dirt.copy(),
                new ItemStack(Items.wheat, MIX.batch),
                GTUtility.getIntegratedCircuit(2)) == mixer
            : find(RecipeMaps.brewingRecipes, water.copy(), new ItemStack(compost, BREW.batch)) == brewery;
    }

    /** GT5U 5.09.54.279 MixerRecipes and BreweryRecipes. No imitation output if the pack has changed. */
    public static DigesterRecipes discover() {
        Item compost = GameRegistry.findItem(Mods.Forestry.ID, "fertilizerBio");
        if (compost == null || !ItemList.Circuit_Integrated.hasBeenSet()) return null;
        ItemStack selector = GTUtility.getIntegratedCircuit(2);
        if (selector == null || selector.stackSize != 0 || selector.hasTagCompound()) return null;
        GTRecipe mixer = match(
            MIX,
            RecipeMaps.mixerRecipes,
            new ItemStack(Blocks.dirt),
            new ItemStack(Items.wheat, MIX.batch),
            selector);
        GTRecipe brewery = match(BREW, RecipeMaps.brewingRecipes, new ItemStack(compost, BREW.batch));
        if (mixer == null || brewery == null
            || mixer.mOutputs.length != 1
            || mixer.getOutputChance(0) != 10000
            || !ItemStack.areItemStacksEqual(new ItemStack(compost, MIX.amount), mixer.mOutputs[0])
            || mixer.mFluidOutputs.length != 0
            || brewery.mOutputs.length != 0
            || brewery.mFluidOutputs.length != 1
            || brewery.getFluidOutputChance(0) != 10000
            || !exact(Materials.Biomass.getFluid(BREW.amount), brewery.mFluidOutputs[0])) return null;
        return new DigesterRecipes(compost, mixer, brewery);
    }

    private static GTRecipe find(RecipeMap<?> map, FluidStack water, ItemStack... items) {
        GTRecipe[] found = map.findRecipeQuery()
            .items(items)
            .fluids(water)
            .voltage(TierEU.HV)
            .findAll()
            .limit(2)
            .toArray(GTRecipe[]::new);
        return found.length == 1 ? found[0] : null;
    }

    private static GTRecipe match(DigesterPlan stage, RecipeMap<?> map, ItemStack... items) {
        FluidStack water = Materials.Water.getFluid(stage.water);
        if (water == null || water.getFluid() == null || water.tag != null) return null;
        GTRecipe recipe = find(map, water, items);
        if (recipe == null || recipe.getClass() != GTRecipe.class
            || recipe.mAltFluidInputs != null
            || !recipe.mEnabled
            || recipe.mFakeRecipe
            || recipe.mHidden
            || recipe.mNeedsEmptyOutput
            || recipe.mSpecialItems != null
            || recipe.mSpecialValue != 0
            || !recipe.getMetadataStorage()
                .getEntries()
                .isEmpty()
            || recipe.mDuration != stage.ticks
            || recipe.mEUt != stage.power
            || recipe.mInputs.length != items.length
            || recipe.mFluidInputs.length != 1
            || recipe.getFluidInputChance(0) != 10000
            || !exact(water, recipe.mFluidInputs[0])) return null;
        for (int i = 0; i < items.length; i++) {
            ItemStack declared = recipe.mInputs[i];
            // GT declares wildcard dirt and wheat. Only the exact plain variants above are ever supplied.
            if (declared == null || declared.hasTagCompound()
                || recipe.getInputChance(i) != 10000
                || declared.getItem() != items[i].getItem()
                || declared.stackSize != items[i].stackSize
                || (declared.getItemDamage() != items[i].getItemDamage()
                    && !(stage == MIX && i < 2 && declared.getItemDamage() == OreDictionary.WILDCARD_VALUE)))
                return null;
        }
        return recipe;
    }

    private static boolean exact(FluidStack expected, FluidStack actual) {
        return expected != null && expected.getFluid() != null
            && expected.tag == null
            && actual != null
            && expected.isFluidStackIdentical(actual);
    }
}
