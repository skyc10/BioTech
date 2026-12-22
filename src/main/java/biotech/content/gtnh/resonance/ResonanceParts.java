package biotech.content.gtnh.resonance;

import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;
import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;

import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TierEU;
import gregtech.api.enums.VoltageIndex;
import gregtech.api.util.GTOreDictUnificator;

/** The fixed, dedicated EV branch draws at most one amp and has no knowledge of the rest of the factory. */
public final class ResonanceParts {

    public static final long VOLTAGE = GTValues.V[VoltageIndex.EV];
    public static final long DRAW_LIMIT = VOLTAGE;
    public static final int EFFICIENCY = 900;

    private ResonanceParts() {}

    public static void register(Block hub, Block root, Block bud) {
        GTValues.RA.stdBuilder()
            .itemInputs(
                ItemList.Casing_CleanStainlessSteel.get(1),
                GTOreDictUnificator.get(OrePrefixes.cableGt02, Materials.Aluminium, 2),
                GTOreDictUnificator.get(OrePrefixes.foil, Materials.Gold, 4))
            .circuit(14)
            .fluidInputs(Materials.Polyethylene.getMolten(INGOTS))
            .itemOutputs(new ItemStack(root))
            .duration(5 * SECONDS)
            .eut(TierEU.RECIPE_EV)
            .addTo(assemblerRecipes);
        GTValues.RA.stdBuilder()
            .itemInputs(
                new ItemStack(root),
                ItemList.Sensor_EV.get(1),
                new Object[] { OrePrefixes.circuit.get(Materials.EV), 1 })
            .circuit(15)
            .fluidInputs(Materials.SolderingAlloy.getMolten(INGOTS))
            .itemOutputs(new ItemStack(bud))
            .duration(10 * SECONDS)
            .eut(TierEU.RECIPE_EV)
            .addTo(assemblerRecipes);
        GTValues.RA.stdBuilder()
            .itemInputs(
                ItemList.Hull_EV.get(1),
                ItemList.Emitter_EV.get(1),
                new ItemStack(bud),
                new Object[] { OrePrefixes.circuit.get(Materials.EV), 2 })
            .circuit(16)
            .fluidInputs(Materials.SolderingAlloy.getMolten(2 * INGOTS))
            .itemOutputs(new ItemStack(hub))
            .duration(20 * SECONDS)
            .eut(TierEU.RECIPE_EV)
            .addTo(assemblerRecipes);
    }
}
