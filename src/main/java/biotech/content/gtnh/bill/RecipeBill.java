package biotech.content.gtnh.bill;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.oredict.OreDictionary;

import biotech.content.gtnh.WorkbenchRecipe;
import biotech.presentation.MakeHint;
import biotech.presentation.bill.BatchBill;
import gregtech.api.enums.ItemList;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTRecipe.RecipeItemInput;

/** Match detached ordinary stacks to one direct manufacturing recipe. No crafting or machine calls. */
public final class RecipeBill {

    public final BatchBill totals;
    public final List<Ingredient> ingredients;
    public final FluidStack fluid;

    public static final class Ingredient {

        private final ItemStack sample;
        private final RecipeItemInput input;
        private long units;

        private Ingredient(ItemStack sample, RecipeItemInput input) {
            this.sample = ItemStack.copyItemStack(sample);
            this.input = input;
            units = input == null ? 1 : input.inputAmount;
        }

        static Ingredient placement(ItemStack sample) {
            if (sample == null || sample.getItem() == null
                || sample.hasTagCompound()
                || sample.stackSize != 1
                || sample.getItemDamage() < 0
                || sample.getItemDamage() >= OreDictionary.WILDCARD_VALUE)
                throw new IllegalArgumentException("Expected one exact placement item");
            return new Ingredient(sample, null);
        }

        public ItemStack example() {
            return ItemStack.copyItemStack(sample);
        }

        public String ore() {
            return input == null || input.oreDictId < 0 ? null : OreDictionary.getOreName(input.oreDictId);
        }

        boolean accepts(ItemStack stack) {
            if (input != null) return input.matchesRecipe(GTOreDictUnificator.getAssociation(stack), stack);
            return sample.getItem() == stack.getItem() && (sample.getItemDamage() == OreDictionary.WILDCARD_VALUE
                || sample.getItemDamage() == stack.getItemDamage());
        }
    }

    /** Drop tagged or impossible stacks before calling a recipe matcher. Never inspect a nested container. */
    static boolean plain(ItemStack stack) {
        return stack != null && stack.getItem() != null
            && !stack.hasTagCompound()
            && stack.stackSize > 0
            && stack.stackSize <= Math.min(64, stack.getMaxStackSize())
            && stack.getItemDamage() >= 0
            && stack.getItemDamage() < OreDictionary.WILDCARD_VALUE;
    }

    private RecipeBill(int quantity, int yieldPerBatch, long energy, List<Ingredient> rows, FluidStack fluid,
        List<ItemStack> stock) {
        ingredients = Collections.unmodifiableList(rows);
        this.fluid = fluid == null ? null : fluid.copy();
        int[] counts = new int[stock.size()];
        long[] units = new long[rows.size()];
        boolean[][] accepts = new boolean[rows.size()][stock.size()];
        for (int i = 0; i < rows.size(); ++i) units[i] = rows.get(i).units;
        for (int slot = 0; slot < stock.size(); ++slot) {
            ItemStack item = stock.get(slot);
            if (!plain(item)) continue;
            counts[slot] = item.stackSize;
            for (int i = 0; i < rows.size(); ++i) accepts[i][slot] = rows.get(i)
                .accepts(item);
        }
        totals = new BatchBill(
            quantity,
            yieldPerBatch,
            energy,
            fluid == null ? 0 : fluid.amount,
            units,
            counts,
            accepts);
    }

    static RecipeBill table(WorkbenchRecipe recipe, MakeHint hint, int quantity, List<ItemStack> stock) {
        List<Ingredient> rows = new ArrayList<>();
        for (ItemStack cell : recipe.recipeItems) {
            if (cell == null) continue;
            if (cell.getItem() == null || cell.hasTagCompound() || cell.stackSize != 1) return null;
            Ingredient found = null;
            for (Ingredient row : rows) if (row.sample.isItemEqual(cell)) found = row;
            if (found == null) rows.add(new Ingredient(cell, null));
            else++found.units;
        }
        return rows.isEmpty() ? null : new RecipeBill(quantity, hint.crafted, 0, rows, null, stock);
    }

    static RecipeBill assembler(GTRecipe recipe, MakeHint hint, int quantity, List<ItemStack> stock) {
        if (!recipe.mEnabled || recipe.mHidden
            || recipe.mFakeRecipe
            || recipe.mSpecialItems != null
            || recipe.mSpecialValue != 0
            || recipe.mFluidOutputs.length != 0
            || recipe.mFluidInputs.length > 1
            || recipe.getOutputChance(0) != 10000
            || recipe.mDuration != hint.ticks
            || recipe.mEUt != hint.power) return null;
        FluidStack fluid = null;
        if (recipe.mFluidInputs.length == 1) {
            fluid = recipe.mFluidInputs[0];
            if (fluid == null || fluid.getFluid() == null
                || fluid.tag != null
                || fluid.amount <= 0
                || recipe.getFluidInputChance(0) != 10000) return null;
        }
        long consumables = 0;
        boolean selector = false;
        for (int i = 0; i < recipe.mInputs.length; ++i) {
            ItemStack item = recipe.mInputs[i];
            if (item == null || item.getItem() == null || item.hasTagCompound() || recipe.getInputChance(i) != 10000)
                return null;
            if (item.getItem() == ItemList.Circuit_Integrated.getItem()) {
                if (selector || item.stackSize != 0 || item.getItemDamage() != hint.selector) return null;
                selector = true;
            } else {
                if (item.stackSize <= 0) return null;
                consumables += item.stackSize;
            }
        }
        if (!selector || consumables == 0) return null;
        // Use the very same combined matcher as GT's parallel and input checks, including EV circuit choices.
        List<Ingredient> rows = new ArrayList<>();
        RecipeItemInput[] inputs;
        try {
            inputs = recipe.getCachedCombinedItemInputs();
        } catch (IllegalStateException changed) {
            // GT invalidates the combined matcher if a pack reload replaces its input array.
            return null;
        }
        for (RecipeItemInput input : inputs) {
            if (input.inputAmount == 0) continue;
            if (input.inputAmount < 0 || input.inputAmount > consumables
                || input.oreDictId < 0 && input.unifiedStack == null) return null;
            rows.add(new Ingredient(input.unifiedStack, input));
            consumables -= input.inputAmount;
        }
        return consumables != 0 ? null
            : new RecipeBill(quantity, hint.assembled, hint.baseEnergy(), rows, fluid, stock);
    }
}
