package biotech.content.gtnh.tidal;

import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import java.util.function.Function;

import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;

import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.TierEU;
import gregtech.api.recipe.RecipeMaps;

/** Optional hardwired controls. A panel adds no capacity and cannot substitute for a physical backplane. */
public final class TideRecipes {

    public static final String PORT = "district_port", BLACK = "black_start", STORAGE = "storage_chamber",
        DUAL = "dual_chamber", LUNG = "tidal_lung", TOWERS = "classic_towers";

    private TideRecipes() {}

    /** Relative to the existing backplane, independent of its horizontal orientation. */
    public static int height(String name) {
        switch (name) {
            case PORT:
                return -1;
            case BLACK:
            case STORAGE:
                return 1;
            case DUAL:
                return 2;
            case LUNG:
                return 3;
            default:
                throw new IllegalArgumentException("Not a backplane panel");
        }
    }

    public static void register(Function<String, ItemStack> lookup) {
        assemble(
            lookup,
            PORT,
            14,
            2,
            15,
            TierEU.RECIPE_EV,
            ItemList.Hull_EV.get(1),
            ItemList.Sensor_EV.get(1),
            part("tidal_bus", 2),
            lookup.apply("biotech:inlet_tidal"),
            lookup.apply("biotech:outlet_tidal"));
        assemble(
            lookup,
            BLACK,
            15,
            2,
            15,
            TierEU.RECIPE_EV,
            ItemList.Hull_EV.get(1),
            ItemList.Emitter_EV.get(1),
            part("tidal_relay", 1),
            new ItemStack(Blocks.lever),
            lookup.apply("biotech:cell_tidal"));
        assemble(
            lookup,
            STORAGE,
            16,
            2,
            20,
            TierEU.RECIPE_EV,
            ItemList.Hull_EV.get(1),
            ItemList.Sensor_EV.get(2),
            part("tidal_relay", 1),
            lookup.apply("biotech:frame_tidal"),
            lookup.apply("biotech:glass_tidal"));
        assemble(
            lookup,
            DUAL,
            17,
            4,
            25,
            TierEU.RECIPE_IV,
            ItemList.Hull_IV.get(1),
            ItemList.Emitter_IV.get(2),
            ItemList.Sensor_IV.get(2),
            part("tidal_relay", 2),
            part("tidal_bus", 4));
        assemble(
            lookup,
            LUNG,
            18,
            6,
            30,
            TierEU.RECIPE_LuV,
            ItemList.Hull_LuV.get(1),
            ItemList.Sensor_LuV.get(2),
            ItemList.Emitter_LuV.get(1),
            part("tidal_relay", 2),
            lookup.apply("biotech:trace_lung"));
        assemble(
            lookup,
            TOWERS,
            19,
            6,
            30,
            TierEU.RECIPE_LuV,
            ItemList.Hull_LuV.get(1),
            ItemList.Conveyor_Module_LuV.get(2),
            ItemList.Sensor_LuV.get(1),
            lookup.apply("biotech:frame_lung"),
            lookup.apply("biotech:bus_lung"));
    }

    private static ItemStack part(String name, int amount) {
        return GameRegistry.findItemStack("biotech", name, amount);
    }

    private static void assemble(Function<String, ItemStack> lookup, String name, int circuit, int solder, int seconds,
        long power, ItemStack... components) {
        ItemStack result = lookup.apply("biotech:" + name);
        if (result == null || result.getItem() == null) throw new IllegalStateException(name);
        for (ItemStack component : components) {
            if (component == null || component.getItem() == null || component.stackSize < 1)
                throw new IllegalStateException("Missing tidal component for " + name);
        }
        GTValues.RA.stdBuilder()
            .itemInputsUnified(components)
            .nbtSensitive()
            .circuit(circuit)
            .fluidInputs(Materials.SolderingAlloy.getMolten(solder * INGOTS))
            .itemOutputs(result)
            .duration(seconds * SECONDS)
            .eut(power)
            .addTo(RecipeMaps.assemblerRecipes);
    }
}
