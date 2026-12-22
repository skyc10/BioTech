package biotech.content.gtnh.bamboo;

import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import java.util.function.Function;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;

import biotech.core.structure.BambooShape.Part;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.TierEU;
import gregtech.api.recipe.RecipeMaps;

/** Existing GT machines remain in the world. The bench itself only moves materials between their local ports. */
public final class BambooParts {

    public static final String KEY = "crystal_bench";

    private BambooParts() {}

    public static void register(Block bench, Function<String, ItemStack> lookup) {
        ItemStack frames = lookup.apply("biotech:frame_crystal");
        frames.stackSize = 2;
        GTValues.RA.stdBuilder()
            .itemInputsUnified(
                lookup.apply("biotech:ring_window"),
                ItemList.Hull_IV.get(1),
                ItemList.Sensor_IV.get(1),
                ItemList.Robot_Arm_IV.get(1),
                frames)
            .nbtSensitive()
            .circuit(8)
            .fluidInputs(Materials.SolderingAlloy.getMolten(INGOTS))
            .itemOutputs(new ItemStack(bench))
            .duration(20 * SECONDS)
            .eut(TierEU.RECIPE_IV)
            .addTo(RecipeMaps.assemblerRecipes);
    }

    public static String material(Part part) {
        switch (part) {
            case FRAME:
                return "biotech:frame_crystal";
            case RIB:
                return "biotech:rib_crystal";
            case GLASS:
                return "biotech:glass_crystal";
            case LAMP:
                return "biotech:lamp_crystal";
            default:
                throw new IllegalArgumentException("Expected a structural part");
        }
    }
}
