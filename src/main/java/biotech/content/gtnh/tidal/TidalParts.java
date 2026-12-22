package biotech.content.gtnh.tidal;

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
import kekztech.common.Blocks;
import kekztech.common.itemBlocks.ItemBlockLapotronicEnergyUnit;

/** BioTech EV prototype in GTNH 2.9.3. Reuse an actual, populated LSC cell at its original capacity. */
public final class TidalParts {

    public static final long CELL_EU = ItemBlockLapotronicEnergyUnit.EV_CAP_STORAGE;
    public static final int CELL_META = 7;
    public static final long VOLTAGE = GTValues.V[VoltageIndex.EV];
    public static final long BUS_LIMIT = 2 * VOLTAGE;
    public static final int EFFICIENCY = 990;
    public static final int LOW_PERMILLE = 300;
    public static final int RECOVERY_PERMILLE = 450;
    public static final int GUARD_STABLE_TICKS = 200;

    private TidalParts() {}

    public static Block cell() {
        return Blocks.lscLapotronicEnergyUnit;
    }

    public static void register(Block backplane, Block relay, Block bus) {
        GTValues.RA.stdBuilder()
            .itemInputs(
                ItemList.Casing_CleanStainlessSteel.get(1),
                GTOreDictUnificator.get(OrePrefixes.cableGt02, Materials.Aluminium, 2),
                GTOreDictUnificator.get(OrePrefixes.foil, Materials.Copper, 4))
            .circuit(11)
            .fluidInputs(Materials.Polyethylene.getMolten(INGOTS))
            .itemOutputs(new ItemStack(bus))
            .duration(5 * SECONDS)
            .eut(TierEU.RECIPE_EV)
            .addTo(assemblerRecipes);
        GTValues.RA.stdBuilder()
            .itemInputs(
                new ItemStack(bus),
                ItemList.Sensor_EV.get(1),
                new Object[] { OrePrefixes.circuit.get(Materials.EV), 1 })
            .circuit(12)
            .fluidInputs(Materials.SolderingAlloy.getMolten(INGOTS))
            .itemOutputs(new ItemStack(relay))
            .duration(10 * SECONDS)
            .eut(TierEU.RECIPE_EV)
            .addTo(assemblerRecipes);
        GTValues.RA.stdBuilder()
            .itemInputs(
                ItemList.Hull_EV.get(1),
                ItemList.Emitter_EV.get(1),
                new ItemStack(relay),
                new Object[] { OrePrefixes.circuit.get(Materials.EV), 2 })
            .circuit(13)
            .fluidInputs(Materials.SolderingAlloy.getMolten(2 * INGOTS))
            .itemOutputs(new ItemStack(backplane))
            .duration(20 * SECONDS)
            .eut(TierEU.RECIPE_EV)
            .addTo(assemblerRecipes);
    }
}
