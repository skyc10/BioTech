package biotech.content.gtnh.foundry;

import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;
import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import java.util.function.Function;

import net.minecraft.item.ItemStack;

import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.TierEU;

/** Only the three loading stations are new. Building materials retain their original production routes. */
public final class FoundryRecipes {

    public static final String AMBER = "amber_sea", SPINE = "spine_foundry", WINDOW = "colored_window";

    private FoundryRecipes() {}

    /** Stations sit immediately north of the source, assembler or destination, respectively. */
    public static int offset(String station) {
        switch (station) {
            case AMBER:
                return -1;
            case SPINE:
                return 0;
            case WINDOW:
                return 1;
            default:
                throw new IllegalArgumentException("Invalid foundry station");
        }
    }

    public static void register(Function<String, ItemStack> lookup) {
        assemble(
            lookup.apply("biotech:" + AMBER),
            14,
            TierEU.RECIPE_IV,
            2,
            lookup.apply("biotech:honey_membrane"),
            ItemList.Hull_IV.get(1),
            ItemList.Electric_Pump_IV.get(1),
            ItemList.Conveyor_Module_IV.get(1),
            accent(lookup, "glass_crystal"));
        assemble(
            lookup.apply("biotech:" + WINDOW),
            15,
            TierEU.RECIPE_ZPM,
            4,
            lookup.apply("biotech:ring_window"),
            ItemList.Hull_ZPM.get(1),
            ItemList.Sensor_ZPM.get(1),
            ItemList.Emitter_ZPM.get(1),
            accent(lookup, "glass_cosmos"));
        assemble(
            lookup.apply("biotech:" + SPINE),
            16,
            TierEU.RECIPE_UV,
            4,
            lookup.apply("biotech:tool_wall"),
            ItemList.Hull_UV.get(1),
            ItemList.Robot_Arm_UV.get(1),
            ItemList.Conveyor_Module_UV.get(2),
            accent(lookup, "rib_alloy"));
    }

    private static ItemStack accent(Function<String, ItemStack> lookup, String key) {
        ItemStack stack = lookup.apply("biotech:" + key)
            .copy();
        stack.stackSize = 4;
        return stack;
    }

    private static void assemble(ItemStack station, int selector, long power, int ingots, ItemStack... ingredients) {
        GTValues.RA.stdBuilder()
            .itemInputsUnified(ingredients)
            .nbtSensitive()
            .circuit(selector)
            .fluidInputs(Materials.SolderingAlloy.getMolten(ingots * INGOTS))
            .itemOutputs(station)
            .duration(20 * SECONDS)
            .eut(power)
            .addTo(assemblerRecipes);
    }
}
