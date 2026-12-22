package biotech.content.gtnh.minerals;

import static bartworks.system.material.WerkstoffLoader.Sodiumsulfate;
import static bartworks.system.material.WerkstoffLoader.ZincSulfate;
import static goodgenerator.api.recipe.GoodGeneratorRecipeMaps.neutronActivatorRecipes;
import static goodgenerator.items.GGMaterial.P507;
import static goodgenerator.items.GGMaterial.concentratedEnrichedNaquadahSludge;
import static goodgenerator.items.GGMaterial.enrichedNaquadahEarth;
import static goodgenerator.items.GGMaterial.enrichedNaquadahRichSolution;
import static goodgenerator.items.GGMaterial.enrichedNaquadahSulphate;
import static goodgenerator.items.GGMaterial.lowQualityNaquadriaSulphate;
import static goodgenerator.items.GGMaterial.naquadahEarth;
import static goodgenerator.items.GGMaterial.triniumSulphate;
import static goodgenerator.items.GGMaterial.wasteLiquid;
import static goodgenerator.util.MyRecipeAdder.computeRangeNKE;
import static gregtech.api.enums.OrePrefixes.dust;
import static gregtech.api.enums.OrePrefixes.ingotHot;
import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;
import static gregtech.api.recipe.RecipeMaps.autoclaveRecipes;
import static gregtech.api.recipe.RecipeMaps.blastFurnaceRecipes;
import static gregtech.api.recipe.RecipeMaps.chemicalReactorRecipes;
import static gregtech.api.recipe.RecipeMaps.multiblockChemicalReactorRecipes;
import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeConstants.NKE_RANGE;

import java.util.function.Function;

import net.minecraft.item.ItemStack;

import org.apache.logging.log4j.LogManager;

import biotech.content.gtnh.platinum.RecipeContract;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.TierEU;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTRecipe;

/** GoodGenerator's enriched earth route. We register only the five physical station blocks. */
public final class MineralRecipes {

    public static final String VINE = "naquadah_vine", GAIA = "gaia_minerals", NEST = "parasite_nest",
        WORLD = "world_devourer", ABYSS = "abyss_stomach";
    public static final int LEACHES = 5, RECOVERIES = 2, FLOOR = 460, CEILING = 480, HEAT = 7500;

    private MineralRecipes() {}

    public static void register(Function<String, ItemStack> lookup) {
        assemble(
            lookup,
            VINE,
            7,
            TierEU.RECIPE_EV,
            ItemList.Hull_EV,
            ItemList.Electric_Pump_EV,
            ItemList.Sensor_EV,
            "inlet_grove");
        assemble(
            lookup,
            GAIA,
            8,
            TierEU.RECIPE_UV,
            ItemList.Hull_UV,
            ItemList.Robot_Arm_UV,
            ItemList.Sensor_UV,
            "bus_crystal");
        assemble(
            lookup,
            NEST,
            9,
            TierEU.RECIPE_UV,
            ItemList.Hull_UV,
            ItemList.Electric_Pump_UV,
            ItemList.Emitter_UV,
            "outlet_flesh");
        assemble(
            lookup,
            WORLD,
            10,
            TierEU.RECIPE_UEV,
            ItemList.Hull_UEV,
            ItemList.Robot_Arm_UEV,
            ItemList.Sensor_UEV,
            "bus_cosmos");
        assemble(
            lookup,
            ABYSS,
            11,
            TierEU.RECIPE_UEV,
            ItemList.Hull_UEV,
            ItemList.Electric_Pump_UEV,
            ItemList.Emitter_UEV,
            "outlet_cosmos");
    }

    private static void assemble(Function<String, ItemStack> lookup, String id, int selector, long power, ItemList hull,
        ItemList tool, ItemList sensor, String part) {
        GTValues.RA.stdBuilder()
            .itemInputsUnified(hull.get(1), tool.get(2), sensor.get(1), lookup.apply("biotech:" + part))
            .nbtSensitive()
            .circuit(selector)
            .fluidInputs(Materials.SolderingAlloy.getMolten(4 * INGOTS))
            .itemOutputs(lookup.apply("biotech:" + id))
            .duration(400)
            .eut(power)
            .addTo(assemblerRecipes);
    }

    /** Match independently so a pack change disables only the affected hand-off. */
    public enum Step {

        LEACH,
        PRECIPITATE,
        ACTIVATE,
        SMELT,
        RECOVER;

        public GTRecipe inspect() {
            try {
                return match().copy();
            } catch (RuntimeException | LinkageError failure) {
                LogManager.getLogger("biotech")
                    .debug("Unavailable mineral route " + name(), failure);
                return null;
            }
        }

        private GTRecipe match() {
            switch (this) {
                case LEACH:
                    return new RecipeContract(
                        "enriched_leach",
                        multiblockChemicalReactorRecipes,
                        TierEU.EV,
                        TierEU.RECIPE_EV,
                        400).in("earth", enrichedNaquadahEarth.get(dust, 4))
                            .in("solvent", P507.getFluidOrGas(1000))
                            .in("acid", Materials.SulfuricAcid.getFluid(18000))
                            .out("return_earth", naquadahEarth.get(dust, 1))
                            .out("trinium", triniumSulphate.get(dust, 1))
                            .out("rich", enrichedNaquadahRichSolution.getFluidOrGas(4000))
                            .out("waste", wasteLiquid.getFluidOrGas(1000))
                            .match();
                case PRECIPITATE:
                    return new RecipeContract("enriched_sludge", autoclaveRecipes, TierEU.EV, TierEU.RECIPE_HV, 1000)
                        .in("base", Materials.SodiumHydroxide.getDust(60))
                        .in("rich", enrichedNaquadahRichSolution.getFluidOrGas(10000))
                        .out("sludge", concentratedEnrichedNaquadahSludge.get(dust, 8))
                        .out("solvent", P507.getFluidOrGas(2500))
                        .match();
                case ACTIVATE:
                    return activation();
                case SMELT:
                    return new RecipeContract(
                        "enriched_smelting",
                        blastFurnaceRecipes,
                        TierEU.IV,
                        TierEU.RECIPE_IV,
                        100,
                        -1,
                        HEAT).in("sulphate", enrichedNaquadahSulphate.get(dust, 11))
                            .in("zinc", Materials.Zinc.getDust(2))
                            .out("hot", GTOreDictUnificator.get(ingotHot, Materials.NaquadahEnriched, 1))
                            .out("spent", ZincSulfate.get(dust, 12))
                            .match();
                case RECOVER:
                    return new RecipeContract("recover_zinc", chemicalReactorRecipes, TierEU.LV, TierEU.RECIPE_ULV, 30)
                        .in("spent", ZincSulfate.get(dust, 6))
                        .in("hydrogen", Materials.Hydrogen.getGas(2000))
                        .out("zinc", Materials.Zinc.getDust(1))
                        .out("acid", Materials.SulfuricAcid.getFluid(1000))
                        .match();
                default:
                    throw new AssertionError(this);
            }
        }
    }

    /** This machine uses neutron energy, not a powered RecipeContract. Never infer success from its input. */
    private static GTRecipe activation() {
        ItemStack sludge = concentratedEnrichedNaquadahSludge.get(dust, 16);
        ItemStack[] expected = { enrichedNaquadahSulphate.get(dust, 64), enrichedNaquadahSulphate.get(dust, 64),
            enrichedNaquadahSulphate.get(dust, 37), Sodiumsulfate.get(dust, 64), Sodiumsulfate.get(dust, 64),
            Sodiumsulfate.get(dust, 12), lowQualityNaquadriaSulphate.get(dust, 2) };
        GTRecipe[] matches = neutronActivatorRecipes.findRecipeQuery()
            .items(sludge)
            .voltage(TierEU.UEV)
            .findAll()
            .limit(2)
            .toArray(GTRecipe[]::new);
        if (matches.length != 1) throw new IllegalArgumentException("Expected one neutron recipe");
        GTRecipe recipe = matches[0];
        int range = computeRangeNKE(CEILING, FLOOR);
        if (!recipe.mEnabled || recipe.mFakeRecipe
            || recipe.mNeedsEmptyOutput
            || recipe.mSpecialItems != null
            || recipe.mSpecialValue != range
            || recipe.getMetadataOrDefault(NKE_RANGE, 0) != range
            || recipe.getMetadataStorage()
                .getEntries()
                .size() != 1
            || recipe.mEUt != 0
            || recipe.mDuration != 120
            || recipe.mFluidInputs.length != 0
            || recipe.mFluidOutputs.length != 0
            || recipe.mInputs.length != 1
            || recipe.mOutputs.length != expected.length
            || !plain(sludge, recipe.mInputs[0])
            || recipe.getInputChance(0) != 10000) throw new IllegalArgumentException("Unexpected neutron conditions");
        for (int i = 0; i < expected.length; i++) {
            if (!plain(expected[i], recipe.mOutputs[i]) || recipe.getOutputChance(i) != 10000)
                throw new IllegalArgumentException("Unexpected activation product " + i);
        }
        if (expected[0].isItemEqual(expected[3]) || expected[0].isItemEqual(expected[6])
            || expected[3].isItemEqual(expected[6])) throw new IllegalArgumentException("Aliased activation products");
        return recipe;
    }

    private static boolean plain(ItemStack expected, ItemStack actual) {
        return expected != null && expected.getItem() != null
            && expected.stackSize > 0
            && !expected.hasTagCompound()
            && ItemStack.areItemStacksEqual(expected, actual);
    }
}
