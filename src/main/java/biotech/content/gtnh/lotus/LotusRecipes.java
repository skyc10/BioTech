package biotech.content.gtnh.lotus;

import static gregtech.api.enums.OrePrefixes.dust;
import static gregtech.api.enums.OrePrefixes.ingot;
import static gregtech.api.enums.OrePrefixes.ingotHot;
import static gregtech.api.enums.OrePrefixes.plate;
import static gregtech.api.recipe.RecipeMaps.blastFurnaceRecipes;
import static gregtech.api.recipe.RecipeMaps.vacuumFreezerRecipes;
import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.oredict.OreDictionary;

import biotech.content.gtnh.platinum.RecipeContract;
import biotech.core.industry.ProcessRoute;
import biotech.core.industry.ProcessRoute.Step;
import biotech.core.industry.lotus.LotusPair;
import goodgenerator.items.GGMaterial;
import goodgenerator.util.ItemRefer;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.TierEU;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTRecipeConstants;

/** The LuV research bench never adds, substitutes or discounts a GT blast or freezing recipe. */
public final class LotusRecipes {

    public static final String KEY = "twin_lotus";
    public static final String LAB = "biotech:chimera_laboratory";
    public static final int HEAT = 5000, PLATE_TICKS = 3600, DUST_TICKS = 35000, FREEZE_TICKS = 200;
    private static final String ID = "biotech:lotus/atomic_separation_catalyst";
    private static final String DUST_ID = "biotech:lotus/atomic_separation_catalyst_dust";
    private static final String HOT = "biotech:hot_atomic_separation_catalyst";
    private static final String COOLED = "biotech:atomic_separation_catalyst";
    private static final String SELECTOR = "biotech:no_circuit";

    private LotusRecipes() {}

    public static void register(ItemStack museum, ItemStack bench) {
        GTValues.RA.stdBuilder()
            .itemInputsUnified(
                museum,
                ItemList.Hull_LuV.get(1),
                ItemList.Sensor_LuV.get(2),
                ItemList.Robot_Arm_LuV.get(1),
                ItemList.Emitter_LuV.get(1))
            .nbtSensitive()
            .circuit(14)
            .fluidInputs(Materials.SolderingAlloy.getMolten(INGOTS))
            .itemOutputs(bench)
            .duration(20 * SECONDS)
            .eut(TierEU.RECIPE_LuV)
            .addTo(RecipeMaps.assemblerRecipes);
    }

    /** Match the actual locked GTRecipe identities, including the two different routes to the same hot ingot. */
    public static final class Contract {

        public final LotusPair pair;
        public final GTRecipe blast, cool;

        private Contract(LotusPair pair, GTRecipe blast, GTRecipe cool) {
            this.pair = pair;
            this.blast = blast;
            this.cool = cool;
        }
    }

    public static Contract lookup(String id) {
        if (ID.equals(id)) return plates();
        if (DUST_ID.equals(id)) return powder();
        throw new IllegalArgumentException("Unknown lotus process");
    }

    public static Contract locked(GTRecipe recipe) {
        if (recipe == null) return null;
        Contract candidate = recipe.mFluidInputs.length == 0 ? powder() : plates();
        return candidate.blast == recipe ? candidate : null;
    }

    /** GT can select and debit alternative fluids even on a base GTRecipe. */
    static void requireDirect(Class<? extends GTRecipe> implementation, FluidStack[][] alternatives) {
        if (implementation != GTRecipe.class || alternatives != null)
            throw new IllegalArgumentException("Expected a plain lotus recipe without fluid alternatives");
    }

    /**
     * GT5U 5.09.54.279, goodgenerator.loader.RecipeLoader lines 428-442. Query after loadComplete.
     * Select the plate recipe explicitly. Missing or ambiguous evidence disables this route.
     */
    public static LotusPair verified() {
        return plates().pair;
    }

    private static Contract plates() {
        try {
            if (ItemRefer.Raw_Atomic_Separation_Catalyst == ItemRefer.NULL)
                throw new IllegalArgumentException("Unregistered raw catalyst");
            ItemStack hot = GGMaterial.atomicSeparationCatalyst.get(ingotHot, 1);
            GTRecipe blast = new RecipeContract(
                "lotus_blast",
                blastFurnaceRecipes,
                TierEU.HV,
                TierEU.RECIPE_HV,
                PLATE_TICKS,
                -1,
                HEAT).in("orundum_plate", GGMaterial.orundum.get(plate, 2))
                    .in("raw_atomic_separation_catalyst", ItemRefer.Raw_Atomic_Separation_Catalyst.get(4))
                    .in("molten_plutonium", Materials.Plutonium.getMolten(144))
                    .out("hot_atomic_separation_catalyst", hot)
                    .match();
            Step furnace = new Step("biotech:lotus_blast", SELECTOR, TierEU.HV, blast.mEUt, blast.mDuration)
                .itemIn("biotech:orundum_plate", blast.mInputs[0].stackSize)
                .itemIn("biotech:raw_atomic_separation_catalyst", blast.mInputs[1].stackSize)
                .fluidIn("biotech:molten_plutonium", blast.mFluidInputs[0].amount);
            return pair(ID, hot, blast, furnace);
        } catch (RuntimeException | LinkageError incompatible) {
            throw new IllegalStateException("Lotus pair unavailable in this GTNH catalog", incompatible);
        }
    }

    /**
     * GT5U 5.09.54.279, RecipeLoader2:124 and CrackRecipeAdder:112-134. The dust is a separate feedstock.
     * Circuit 1 selects the gas-free recipe and is never withdrawn from the ledger.
     */
    public static LotusPair verifiedDust() {
        return powder().pair;
    }

    private static Contract powder() {
        try {
            ItemStack hot = GGMaterial.atomicSeparationCatalyst.get(ingotHot, 1);
            GTRecipe blast = new RecipeContract(
                "lotus_blast_dust",
                blastFurnaceRecipes,
                TierEU.MV,
                TierEU.RECIPE_MV,
                DUST_TICKS,
                1,
                HEAT).in("atomic_separation_catalyst_dust", GGMaterial.atomicSeparationCatalyst.get(dust, 1))
                    .out("hot_atomic_separation_catalyst", hot)
                    .match();
            ItemStack circuit = blast.mInputs[1];
            if (circuit.stackSize != 0 || circuit.getItemDamage() != 1)
                throw new IllegalArgumentException("Expected zero-cost circuit 1");
            String selector = "biotech:circuit_" + circuit.getItemDamage();
            Step furnace = new Step("biotech:lotus_blast_dust", selector, TierEU.MV, blast.mEUt, blast.mDuration)
                .itemIn("biotech:atomic_separation_catalyst_dust", blast.mInputs[0].stackSize);
            return pair(DUST_ID, hot, blast, furnace);
        } catch (RuntimeException | LinkageError incompatible) {
            throw new IllegalStateException("Lotus dust pair unavailable in this GTNH catalog", incompatible);
        }
    }

    private static Contract pair(String id, ItemStack hot, GTRecipe blast, Step furnace) {
        requireDirect(blast.getClass(), blast.mAltFluidInputs);
        GTRecipe cool = new RecipeContract(
            "lotus_freeze",
            vacuumFreezerRecipes,
            TierEU.LuV,
            TierEU.RECIPE_LuV,
            FREEZE_TICKS).in("hot_atomic_separation_catalyst", hot)
                .out("atomic_separation_catalyst", GGMaterial.atomicSeparationCatalyst.get(ingot, 1))
                .match();
        requireDirect(cool.getClass(), cool.mAltFluidInputs);
        if (blast.mHidden || cool.mHidden
            || blast.isNBTSensitive
            || cool.isNBTSensitive
            || !ItemStack.areItemStacksEqual(blast.mOutputs[0], cool.mInputs[0]))
            throw new IllegalArgumentException("Unmatched hot ingot");
        requireDistinct(blast.mInputs[0], blast.mInputs[1], blast.mOutputs[0], cool.mOutputs[0]);

        // LAB is BioTech's permission to pair the machines. Both GT contracts have no extra research metadata.
        furnace.research(LAB)
            .itemOut(HOT, blast.mOutputs[0].stackSize);
        Step freezer = new Step("biotech:lotus_freeze", SELECTOR, TierEU.LuV, cool.mEUt, cool.mDuration).research(LAB)
            .itemIn(HOT, cool.mInputs[0].stackSize)
            .itemOut(COOLED, cool.mOutputs[0].stackSize);
        LotusPair pair = new LotusPair(
            id,
            blast.getMetadataOrDefault(GTRecipeConstants.COIL_HEAT, 0),
            furnace,
            freezer,
            ProcessRoute.item(HOT),
            ProcessRoute.item(COOLED));
        return new Contract(pair, blast, cool);
    }

    static void requireDistinct(ItemStack... materials) {
        for (int i = 0; i < materials.length; i++) {
            ItemStack material = materials[i];
            if (material == null || material.getItem() == null
                || material.hasTagCompound()
                || material.getItemDamage() == OreDictionary.WILDCARD_VALUE)
                throw new IllegalArgumentException("Unverified lotus material");
            for (int j = 0; j < i; j++) {
                if (material.isItemEqual(materials[j])) throw new IllegalArgumentException("Material alias");
            }
        }
    }
}
