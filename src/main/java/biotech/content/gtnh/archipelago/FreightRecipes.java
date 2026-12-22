package biotech.content.gtnh.archipelago;

import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;
import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import java.util.function.Function;

import net.minecraft.item.ItemStack;

import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.TierEU;

/** Two endpoints per build. The dock is used as a component, not as evidence of a voyage. */
public final class FreightRecipes {

    public static final String GATE = "tidal_gate";
    public static final int SELECTOR = 6;
    public static final int TICKS = 50 * SECONDS;
    public static final int SOLDER = 12 * INGOTS;

    private FreightRecipes() {}

    public static ItemStack[] parts(ItemStack dock) {
        return new ItemStack[] { dock, ItemList.Hull_UEV.get(2), ItemList.Emitter_UEV.get(1),
            ItemList.Sensor_UEV.get(1), ItemList.Conveyor_Module_UEV.get(2) };
    }

    public static ItemStack pair(ItemStack gate) {
        ItemStack result = gate.copy();
        result.stackSize = 2;
        return result;
    }

    public static void register(Function<String, ItemStack> lookup) {
        GTValues.RA.stdBuilder()
            .itemInputsUnified(parts(lookup.apply("biotech:" + RefitRecipes.DOCK)))
            .nbtSensitive()
            .circuit(SELECTOR)
            .fluidInputs(Materials.SolderingAlloy.getMolten(SOLDER))
            .itemOutputs(pair(lookup.apply("biotech:" + GATE)))
            .duration(TICKS)
            .eut(TierEU.RECIPE_UEV)
            .addTo(assemblerRecipes);
    }
}
