package biotech.content.gtnh.fabrication;

import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import java.util.function.Function;

import net.minecraft.item.ItemStack;

import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.TierEU;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.RecipeMaps;

/** Only the four routing consoles are new recipes. The actual work stays in the corresponding GT machines. */
public final class FabricationRecipes {

    private FabricationRecipes() {}

    public enum Cell {

        ASSEMBLER("living_assembler", ItemList.AssemblingMachineLuV, 6, 9, 1),
        PARTS("parts_line", ItemList.AssemblingMachineZPM, 7, 9, 8),
        ETCHER("neural_etcher", ItemList.PrecisionLaserEngraverZPM, 7, 4, 8),
        MATRIX("neural_matrix", ItemList.Machine_UV_CircuitAssembler, 8, 6, 1);

        private static final Cell[] CELLS = values();
        public final String key;
        public final int tier, slots, limit;
        private final ItemList device;

        Cell(String key, ItemList device, int tier, int slots, int limit) {
            this.key = key;
            this.device = device;
            this.tier = tier;
            this.slots = slots;
            this.limit = limit;
        }

        public static Cell find(String name) {
            for (Cell cell : CELLS) if (cell.key.equals(name)) return cell;
            return null;
        }

        public RecipeMap<?> map() {
            return this == ETCHER ? RecipeMaps.laserEngraverRecipes
                : this == MATRIX ? RecipeMaps.circuitAssemblerRecipes : RecipeMaps.assemblerRecipes;
        }

        public long voltage() {
            return GTValues.V[tier];
        }

        public ItemStack device() {
            return device.hasBeenSet() ? device.get(1) : null;
        }
    }

    public static void register(Function<String, ItemStack> lookup) {
        assemble(
            lookup,
            Cell.ASSEMBLER,
            6,
            TierEU.RECIPE_LuV,
            4,
            lookup.apply("biotech:bud_wall"),
            ItemList.Hull_LuV.get(1),
            ItemList.Robot_Arm_LuV.get(1),
            ItemList.Conveyor_Module_LuV.get(2),
            lookup.apply("biotech:rib_alloy"));
        assemble(
            lookup,
            Cell.PARTS,
            7,
            TierEU.RECIPE_ZPM,
            6,
            lookup.apply("biotech:" + Cell.ASSEMBLER.key),
            ItemList.Hull_ZPM.get(1),
            ItemList.Robot_Arm_ZPM.get(2),
            ItemList.Sensor_ZPM.get(1),
            lookup.apply("biotech:bus_alloy"));
        assemble(
            lookup,
            Cell.ETCHER,
            8,
            TierEU.RECIPE_ZPM,
            6,
            lookup.apply("biotech:ring_window"),
            ItemList.Hull_ZPM.get(1),
            ItemList.Emitter_ZPM.get(2),
            ItemList.Sensor_ZPM.get(1),
            lookup.apply("biotech:glass_crystal"));
        assemble(
            lookup,
            Cell.MATRIX,
            9,
            TierEU.RECIPE_UV,
            8,
            lookup.apply("biotech:" + Cell.ETCHER.key),
            ItemList.Hull_UV.get(1),
            ItemList.Robot_Arm_UV.get(2),
            ItemList.Emitter_UV.get(1),
            lookup.apply("biotech:bus_crystal"));
    }

    private static void assemble(Function<String, ItemStack> lookup, Cell cell, int dial, long power, int ingots,
        ItemStack... parts) {
        GTValues.RA.stdBuilder()
            .itemInputsUnified(parts)
            .nbtSensitive()
            .circuit(dial)
            .fluidInputs(Materials.SolderingAlloy.getMolten(ingots * INGOTS))
            .itemOutputs(lookup.apply("biotech:" + cell.key))
            .duration(ingots * 5 * SECONDS)
            .eut(power)
            .addTo(RecipeMaps.assemblerRecipes);
    }
}
