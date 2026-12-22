package biotech.content.gtnh.platinum;

import static bartworks.system.material.WerkstoffLoader.AmmoniumChloride;
import static bartworks.system.material.WerkstoffLoader.AquaRegia;
import static bartworks.system.material.WerkstoffLoader.PDAmmonia;
import static bartworks.system.material.WerkstoffLoader.PTConcentrate;
import static bartworks.system.material.WerkstoffLoader.PTMetallicPowder;
import static bartworks.system.material.WerkstoffLoader.PTRawPowder;
import static bartworks.system.material.WerkstoffLoader.PTResidue;
import static bartworks.system.material.WerkstoffLoader.PTSaltCrude;
import static bartworks.system.material.WerkstoffLoader.PTSaltRefined;
import static gregtech.api.enums.OrePrefixes.dust;
import static gregtech.api.enums.OrePrefixes.dustTiny;
import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;
import static gregtech.api.recipe.RecipeMaps.blastFurnaceRecipes;
import static gregtech.api.recipe.RecipeMaps.chemicalReactorRecipes;
import static gregtech.api.recipe.RecipeMaps.mixerRecipes;
import static gregtech.api.recipe.RecipeMaps.multiblockChemicalReactorRecipes;
import static gregtech.api.util.GTRecipeBuilder.INGOTS;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import org.apache.logging.log4j.LogManager;

import biotech.core.industry.ProcessRoute;
import biotech.core.industry.platinum.PairedLot;
import biotech.platform.gtnh.Works;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.TierEU;
import gregtech.api.util.GTRecipe;

/** GTNH 2.9.3 mappings. Only the two consoles are registered by BioTech. Every process stays on its GT machine. */
public final class PlatinumRecipes {

    private PlatinumRecipes() {}

    public static String station(boolean colony) {
        return colony ? "biotech:platinum_colony" : "biotech:metal_garden";
    }

    /** Called once during postInit. These two assembler inputs include a distinct BioTech piece and GT tier. */
    public static void register() {
        for (boolean colony : new boolean[] { false, true }) {
            try {
                assembly(colony).assemble();
            } catch (RuntimeException | LinkageError error) {
                LogManager.getLogger("biotech")
                    .error("Could not register " + station(colony), error);
            }
        }
    }

    private static RecipeContract assembly(boolean colony) {
        if (colony) {
            return new RecipeContract("assemble_colony", assemblerRecipes, TierEU.LuV, TierEU.RECIPE_LuV, 600, 18, 0)
                .in("hull", ItemList.Hull_LuV.get(1))
                .in("pump", ItemList.Electric_Pump_LuV.get(2))
                .in("arm", ItemList.Robot_Arm_LuV.get(1))
                .in("sensor", ItemList.Sensor_LuV.get(1))
                .in("port", Works.stack("biotech:inlet_grove"))
                .in("solder", Materials.SolderingAlloy.getMolten(4 * INGOTS))
                .out("platinum_colony", Works.stack(station(true)));
        }
        return new RecipeContract("assemble_garden", assemblerRecipes, TierEU.IV, TierEU.RECIPE_IV, 400, 17, 0)
            .in("hull", ItemList.Hull_IV.get(1))
            .in("pump", ItemList.Electric_Pump_IV.get(1))
            .in("belt", ItemList.Conveyor_Module_IV.get(2))
            .in("sensor", ItemList.Sensor_IV.get(1))
            .in("bus", Works.stack("biotech:bus_grove"))
            .in("solder", Materials.SolderingAlloy.getMolten(2 * INGOTS))
            .out("metal_garden", Works.stack(station(false)));
    }

    private static RecipeContract furnace() {
        return new RecipeContract("platinum_furnace", blastFurnaceRecipes, TierEU.MV, TierEU.RECIPE_MV, 200, 1, 900)
            .in("refined_salt", PTSaltRefined.get(dust))
            .out("metallic_powder", PTMetallicPowder.get(dust))
            .out("chlorine", Materials.Chlorine.getGas(87));
    }

    private static RecipeContract mixer() {
        return new RecipeContract("aqua_regia", mixerRecipes, TierEU.LV, TierEU.RECIPE_LV, 30, 3, 0)
            .in("nitric_acid_cell", Materials.NitricAcid.getCells(1))
            .in("hydrochloric_acid", Materials.HydrochloricAcid.getFluid(3000))
            .out("empty_cell", Materials.Empty.getCells(1))
            .out("aqua_regia", AquaRegia.getFluidOrGas(4000));
    }

    private static RecipeContract dissolve() {
        return new RecipeContract("platinum_dissolve", chemicalReactorRecipes, TierEU.LV, TierEU.RECIPE_LV, 250, 1, 0)
            .in("metallic_powder", PTMetallicPowder.get(dust))
            .in("aqua_regia", AquaRegia.getFluidOrGas(2000))
            .out("tiny_residue", PTResidue.get(dustTiny))
            .out("concentrate", PTConcentrate.getFluidOrGas(2000));
    }

    private static RecipeContract separate() {
        return new RecipeContract(
            "platinum_separate",
            multiblockChemicalReactorRecipes,
            TierEU.LV,
            TierEU.RECIPE_LV,
            1280,
            1,
            0).in("concentrate", PTConcentrate.getFluidOrGas(4000))
                .in("ammonium_chloride", AmmoniumChloride.getFluidOrGas(400))
                .out("tiny_crude_salt", PTSaltCrude.get(dustTiny, 16))
                .out("tiny_raw_powder", PTRawPowder.get(dustTiny, 4))
                .out("palladium_ammonia", PDAmmonia.getFluidOrGas(400))
                .out("nitrogen_dioxide", Materials.NitrogenDioxide.getGas(1000))
                .out("hydrochloric_acid", Materials.HydrochloricAcid.getFluid(3000));
    }

    /** Called after loadComplete. Failure disables the affected route, without synthesizing substitutes. */
    public static String verify() {
        Delivery garden = discover(false);
        return garden.error != null ? garden.error : discover(true).error;
    }

    public static Delivery discover(boolean colony) {
        try {
            assembly(colony).match();
            RecipeContract ebf = furnace();
            GTRecipe powder = ebf.match();
            if (!colony) {
                return new Delivery(new ProcessRoute("biotech:garden_sort", ebf.step), powder, 0, "chlorine", false);
            }
            RecipeContract mix = mixer();
            RecipeContract wash = dissolve();
            RecipeContract split = separate();
            mix.match();
            wash.match();
            GTRecipe end = split.match();
            ProcessRoute route = new ProcessRoute("biotech:colony_loop", mix.step, wash.step, wash.step, split.step);
            return new Delivery(route, end, 2, "hydrochloric_acid", true);
        } catch (RuntimeException | LinkageError failure) {
            return new Delivery(
                failure instanceof IllegalArgumentException && failure.getMessage() != null ? failure.getMessage()
                    : "lookup/" + failure.getClass()
                        .getSimpleName());
        }
    }

    /** Read-only description of actual outputs. The stacks below are identity samples for matching existing goods. */
    public static final class Delivery {

        public final String error;
        public final ProcessRoute route;
        public final PairedLot lot;
        private final ItemStack[] goods;
        private final FluidStack liquid;

        private Delivery(String problem) {
            error = problem;
            route = null;
            lot = null;
            goods = null;
            liquid = null;
        }

        private Delivery(ProcessRoute route, GTRecipe source, int channel, String fluid, boolean cycle) {
            error = null;
            this.route = route;
            lot = new PairedLot(route, ProcessRoute.fluid("biotech:" + fluid), cycle);
            liquid = source.getFluidOutput(channel);
            goods = new ItemStack[source.mOutputs.length];
            for (int i = 0; i < goods.length; i++) {
                goods[i] = source.getOutput(i);
                for (int j = 0; j < i; j++) {
                    if (goods[j].isItemEqual(goods[i])) throw new IllegalArgumentException("mapping/alias");
                }
            }
            if (goods.length != lot.items.size() || liquid.amount != lot.volume) {
                throw new IllegalArgumentException("mapping/amount");
            }
        }

        public ItemStack item(int index) {
            return goods[index].copy();
        }

        public FluidStack liquid() {
            return liquid.copy();
        }
    }
}
