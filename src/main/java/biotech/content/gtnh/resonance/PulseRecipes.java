package biotech.content.gtnh.resonance;

import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;
import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import java.util.function.Function;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TierEU;
import gregtech.api.enums.VoltageIndex;
import gregtech.api.util.GTOreDictUnificator;

/** Separate paid circuits. The higher tiers unlock the controls, the physical inlets remain ordinary 2 A IV. */
public final class PulseRecipes {

    public static final String HEART = "leviathan_heart", GARDEN = "time_garden";
    public static final int TICKS = 30 * SECONDS, ARM = 3;
    public static final int HEART_CIRCUIT = 17, GARDEN_CIRCUIT = 18;
    public static final int SOLDER = 8 * INGOTS, DURATION = 40 * SECONDS;
    public static final int HEART_SPEED = 4, GARDEN_SPEED = 8;
    public static final long VOLTAGE = GTValues.V[VoltageIndex.IV];
    public static final long HEART_LIMIT = VOLTAGE / 2, GARDEN_LIMIT = 2 * VOLTAGE;

    private PulseRecipes() {}

    public static ItemStack[] heartMaterials() {
        return new ItemStack[] { GameRegistry.findItemStack("biotech", "resonance_hub", 1),
            ItemList.Electric_Pump_UHV.get(1), ItemList.Emitter_UHV.get(1), ItemList.Hull_MAX.get(1) };
    }

    public static ItemStack[] gardenMaterials(ItemStack heart) {
        return new ItemStack[] { heart, ItemList.Sensor_UMV.get(2),
            GTOreDictUnificator.get(OrePrefixes.plate, Materials.Neutronium, 4), new ItemStack(Items.clock) };
    }

    public static void register(Function<String, ItemStack> lookup) {
        GTValues.RA.stdBuilder()
            .itemInputsUnified(heartMaterials())
            .nbtSensitive()
            .circuit(HEART_CIRCUIT)
            .fluidInputs(Materials.SolderingAlloy.getMolten(SOLDER))
            .itemOutputs(lookup.apply("biotech:" + HEART))
            .duration(DURATION)
            .eut(TierEU.RECIPE_UHV)
            .addTo(assemblerRecipes);
        GTValues.RA.stdBuilder()
            .itemInputsUnified(gardenMaterials(lookup.apply("biotech:" + HEART)))
            .nbtSensitive()
            .circuit(GARDEN_CIRCUIT)
            .fluidInputs(Materials.SolderingAlloy.getMolten(SOLDER))
            .itemOutputs(lookup.apply("biotech:" + GARDEN))
            .duration(DURATION)
            .eut(TierEU.RECIPE_UMV)
            .addTo(assemblerRecipes);
    }
}
