package biotech.content.gtnh.platinum;

import static gregtech.api.util.GTRecipeConstants.COIL_HEAT;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import biotech.core.industry.ProcessRoute.Step;
import gregtech.api.enums.GTValues;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;
import gregtech.common.items.ItemIntegratedCircuit;

/** An exact, deterministic GTNH recipe. The integrated circuit is a selector with stack size zero. */
public final class RecipeContract {

    private final String name;
    private final RecipeMap<?> machine;
    private final long voltage;
    private final long power;
    private final int ticks;
    private final int selector;
    private final int heat;
    private final List<ItemStack> inputs = new ArrayList<>();
    private final List<ItemStack> outputs = new ArrayList<>();
    private final List<FluidStack> fluids = new ArrayList<>();
    private final List<FluidStack> products = new ArrayList<>();
    final Step step;

    public RecipeContract(String name, RecipeMap<?> machine, long voltage, long power, int ticks, int selector,
        int heat) {
        this.name = name;
        // The GT recipe builder can encode values that the actual ghost slot cannot select.
        // Zero clears that slot. Only -1 means no circuit in this contract.
        if (selector != -1 && (selector < 1 || selector > ItemIntegratedCircuit.MAX_CIRCUIT_NUMBER))
            throw failure("unselectable circuit " + selector);
        this.machine = machine;
        this.voltage = voltage;
        this.power = power;
        this.ticks = ticks;
        this.selector = selector;
        this.heat = heat;
        step = new Step(
            "biotech:" + name,
            selector < 0 ? "biotech:no_circuit" : "biotech:circuit_" + selector,
            voltage,
            power,
            ticks);
    }

    public RecipeContract(String name, RecipeMap<?> machine, long voltage, long power, int ticks) {
        this(name, machine, voltage, power, ticks, -1, 0);
    }

    public RecipeContract in(String id, ItemStack stack) {
        inputs.add(require(stack));
        step.itemIn("biotech:" + id, stack.stackSize);
        return this;
    }

    public RecipeContract out(String id, ItemStack stack) {
        outputs.add(require(stack));
        step.itemOut("biotech:" + id, stack.stackSize);
        return this;
    }

    public RecipeContract in(String id, FluidStack stack) {
        fluids.add(require(stack));
        step.fluidIn("biotech:" + id, stack.amount);
        return this;
    }

    public RecipeContract out(String id, FluidStack stack) {
        products.add(require(stack));
        step.fluidOut("biotech:" + id, stack.amount);
        return this;
    }

    private ItemStack require(ItemStack stack) {
        if (stack == null || stack.getItem() == null || stack.stackSize <= 0 || stack.hasTagCompound()) {
            throw failure("item");
        }
        return stack;
    }

    private FluidStack require(FluidStack stack) {
        if (stack == null || stack.getFluid() == null || stack.amount <= 0 || stack.tag != null) {
            throw failure("fluid");
        }
        return stack;
    }

    private IllegalArgumentException failure(String detail) {
        return new IllegalArgumentException(name + "/" + detail);
    }

    public void assemble() {
        if (selector < 0 || machine != RecipeMaps.assemblerRecipes) throw failure("assembler");
        GTValues.RA.stdBuilder()
            .itemInputs(inputs.toArray(new ItemStack[0]))
            .circuit(selector)
            .fluidInputs(fluids.toArray(new FluidStack[0]))
            .itemOutputs(outputs.toArray(new ItemStack[0]))
            .duration(ticks)
            .eut(power)
            .addTo(machine);
    }

    /** Validate the live machine's lookup, including collisions, hidden conditions and non-consumed ingredients. */
    public GTRecipe match() {
        ItemStack[] requested = inputs.toArray(new ItemStack[inputs.size() + (selector < 0 ? 0 : 1)]);
        if (selector >= 0) {
            requested[inputs.size()] = GTUtility.getIntegratedCircuit(selector);
            if (requested[inputs.size()] == null || requested[inputs.size()].stackSize != 0) throw failure("circuit");
        }
        GTRecipe[] matches = machine.findRecipeQuery()
            .items(requested)
            .fluids(fluids.toArray(new FluidStack[0]))
            .voltage(voltage)
            .findAll()
            .limit(2)
            .toArray(GTRecipe[]::new);
        if (matches.length != 1) throw failure(matches.length == 0 ? "missing" : "ambiguous");
        GTRecipe recipe = matches[0];
        if (!recipe.mEnabled || recipe.mFakeRecipe
            || recipe.mSpecialItems != null
            || recipe.mNeedsEmptyOutput
            || recipe.mSpecialValue != heat
            || recipe.getMetadataOrDefault(COIL_HEAT, 0) != heat
            || recipe.getMetadataStorage()
                .getEntries()
                .size() != (heat == 0 ? 0 : 1)) {
            throw failure("conditions");
        }
        if (recipe.mEUt != power || recipe.mDuration != ticks) throw failure("cost");
        if (recipe.mInputs.length != requested.length || recipe.mOutputs.length != outputs.size()
            || recipe.mFluidInputs.length != fluids.size()
            || recipe.mFluidOutputs.length != products.size()) {
            throw failure("ports");
        }
        for (int i = 0; i < requested.length; i++) {
            if (!ItemStack.areItemStacksEqual(requested[i], recipe.mInputs[i]) || recipe.getInputChance(i) != 10000) {
                throw failure("item_in");
            }
        }
        for (int i = 0; i < outputs.size(); i++) {
            if (!ItemStack.areItemStacksEqual(outputs.get(i), recipe.mOutputs[i])
                || recipe.getOutputChance(i) != 10000) {
                throw failure("item_out");
            }
        }
        for (int i = 0; i < fluids.size(); i++) {
            if (!fluids.get(i)
                .isFluidStackIdentical(recipe.mFluidInputs[i]) || recipe.getFluidInputChance(i) != 10000) {
                throw failure("fluid_in");
            }
        }
        for (int i = 0; i < products.size(); i++) {
            if (!products.get(i)
                .isFluidStackIdentical(recipe.mFluidOutputs[i]) || recipe.getFluidOutputChance(i) != 10000) {
                throw failure("fluid_out");
            }
        }
        return recipe;
    }
}
