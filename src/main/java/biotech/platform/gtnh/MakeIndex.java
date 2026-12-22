package biotech.platform.gtnh;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.CraftingManager;
import net.minecraft.item.crafting.IRecipe;

import biotech.content.gtnh.WorkbenchRecipe;
import biotech.presentation.MakeHint;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTRecipe;
import gregtech.common.items.ItemIntegratedCircuit;

/**
 * Snapshot only the public manufacturing data needed by tooltips. A stack is a lookup key, never a recipe input.
 * The index is local to this process. No game stacks, credentials, or player inventories enter the display model.
 */
public final class MakeIndex {

    private final Map<Item, Map<Integer, MakeHint>> products = new IdentityHashMap<>();

    private MakeIndex() {}

    public static MakeIndex read() {
        Map<Item, Map<Integer, Source>> candidates = new IdentityHashMap<>();
        for (IRecipe recipe : CraftingManager.getInstance()
            .getRecipeList()) {
            if (!(recipe instanceof WorkbenchRecipe)) continue;
            ItemStack output = recipe.getRecipeOutput();
            Source source = source(candidates, output);
            if (source != null) source.crafted = source.crafted == 0 ? output.stackSize : -1;
        }
        for (GTRecipe recipe : RecipeMaps.assemblerRecipes.getAllRecipes()) {
            if (!recipe.mEnabled || recipe.mFakeRecipe || recipe.mHidden || recipe.mOutputs.length != 1) continue;
            Source source = source(candidates, recipe.mOutputs[0]);
            if (source != null) source.assemble(recipe);
        }
        MakeIndex result = new MakeIndex();
        candidates.forEach((item, variants) -> variants.forEach((damage, source) -> {
            MakeHint hint = source.display();
            if (hint != null) result.products.computeIfAbsent(item, key -> new HashMap<>())
                .put(damage, hint);
        }));
        return result;
    }

    /** A renamed finished machine can still show the recipe for its ordinary counterpart. */
    public MakeHint find(ItemStack stack) {
        if (stack == null || stack.getItem() == null) return null;
        Map<Integer, MakeHint> variants = products.get(stack.getItem());
        return variants == null ? null : variants.get(stack.getItemDamage());
    }

    private static Source source(Map<Item, Map<Integer, Source>> candidates, ItemStack output) {
        if (output == null || output.getItem() == null || output.stackSize <= 0 || output.hasTagCompound()) return null;
        String id = Item.itemRegistry.getNameForObject(output.getItem());
        if (id == null || !id.startsWith(BioTech.ID + ":")) return null;
        return candidates.computeIfAbsent(output.getItem(), key -> new HashMap<>())
            .computeIfAbsent(output.getItemDamage(), key -> new Source());
    }

    /** Suppress an ambiguous channel instead of picking an arbitrary entry from another pack revision. */
    private static final class Source {

        private int crafted, assembled, selector, ticks, power;
        private String tier;

        private void assemble(GTRecipe recipe) {
            boolean first = assembled == 0;
            assembled = -1;
            if (!first || recipe.mDuration <= 0 || recipe.mEUt <= 0) return;
            int circuit = 0;
            for (ItemStack ingredient : recipe.mInputs) {
                if (ingredient == null || ingredient.getItem() != ItemList.Circuit_Integrated.getItem()) continue;
                if (circuit != 0 || ingredient.stackSize != 0 || ingredient.hasTagCompound()) return;
                circuit = ingredient.getItemDamage();
                if (circuit < 1 || circuit > ItemIntegratedCircuit.MAX_CIRCUIT_NUMBER) return;
            }
            if (circuit == 0) return;
            for (int i = 0; i < GTValues.V.length && i < GTValues.VN.length; i++) {
                if (GTValues.V[i] < recipe.mEUt) continue;
                if ("MAX+".equals(GTValues.VN[i])) return;
                assembled = recipe.mOutputs[0].stackSize;
                tier = GTValues.VN[i];
                selector = circuit;
                ticks = recipe.mDuration;
                power = recipe.mEUt;
                return;
            }
        }

        private MakeHint display() {
            if (assembled > 0) return new MakeHint(Math.max(0, crafted), assembled, tier, selector, ticks, power);
            return crafted > 0 ? new MakeHint(crafted, 0, null, 0, 0, 0) : null;
        }
    }
}
