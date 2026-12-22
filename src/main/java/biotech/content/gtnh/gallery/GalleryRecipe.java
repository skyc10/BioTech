package biotech.content.gtnh.gallery;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import biotech.content.gtnh.platinum.PlatinumRecipes;
import biotech.content.gtnh.platinum.PlatinumRecipes.Delivery;
import biotech.core.industry.ProcessRoute;
import biotech.core.industry.ProcessRoute.Operation;
import gregtech.api.enums.Materials;
import gregtech.api.enums.TierEU;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;

/** Only the first ordinary mixer recipe of the already verified colony cycle may consume its returned charge. */
public final class GalleryRecipe {

    public static final int CIRCUIT = 3;
    public final int volume, output;
    public final long energy;
    private final GTRecipe mixer;

    private GalleryRecipe(GTRecipe mixer) {
        this.mixer = mixer;
        volume = mixer.mFluidInputs[0].amount;
        output = mixer.mFluidOutputs[0].amount;
        energy = Math.multiplyExact((long) mixer.mEUt, mixer.mDuration);
    }

    /** discover(true) checks the furnace heat, full chemical route, item identities, chances and extra conditions. */
    public static GalleryRecipe discover() {
        Delivery colony = PlatinumRecipes.discover(true);
        if (colony.error != null || !colony.lot.reserve) return null;
        Operation mix = colony.route.operations.get(0);
        if (!"biotech:aqua_regia".equals(mix.recipe) || !("biotech:circuit_" + CIRCUIT).equals(mix.circuit)
            || mix.voltage != TierEU.LV
            || mix.inputs.getOrDefault(colony.lot.liquid, 0L) != colony.lot.volume) return null;
        GTRecipe[] found = RecipeMaps.mixerRecipes.findRecipeQuery()
            .items(Materials.NitricAcid.getCells(1), GTUtility.getIntegratedCircuit(CIRCUIT))
            .fluids(colony.liquid())
            .voltage(mix.voltage)
            .findAll()
            .limit(2)
            .toArray(GTRecipe[]::new);
        if (found.length != 1) return null;
        GTRecipe recipe = found[0];
        if (recipe.getClass() != GTRecipe.class || recipe.mAltFluidInputs != null
            || recipe.mHidden
            || recipe.mInputs.length != 2
            || recipe.mFluidInputs.length != 1
            || recipe.mFluidOutputs.length != 1
            || !colony.liquid()
                .isFluidStackIdentical(recipe.mFluidInputs[0])
            || mix.outputs.getOrDefault(ProcessRoute.fluid("biotech:aqua_regia"), 0L) != recipe.mFluidOutputs[0].amount)
            return null;
        return new GalleryRecipe(recipe);
    }

    public FluidStack acid() {
        return mixer.mFluidInputs[0].copy();
    }

    public FluidStack product() {
        return mixer.mFluidOutputs[0].copy();
    }

    public ItemStack cell() {
        return mixer.mInputs[0].copy();
    }

    public boolean selected(ItemStack selector) {
        return ItemStack.areItemStacksEqual(selector, mixer.mInputs[1]);
    }
}
