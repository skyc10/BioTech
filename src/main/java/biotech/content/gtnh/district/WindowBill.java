package biotech.content.gtnh.district;

import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;
import static gregtech.api.recipe.RecipeMaps.cutterRecipes;
import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import biotech.content.gtnh.platinum.RecipeContract;
import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.Mods;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TierEU;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;

/** Read-only checks against NHCore's water cut and the existing RingWindowRecipe. Never registers either. */
public final class WindowBill {

    public static final int DIAL = 8;
    private static final ItemList[] CUTTERS = { ItemList.Machine_LV_Cutter, ItemList.Machine_MV_Cutter,
        ItemList.Machine_HV_Cutter, ItemList.Machine_EV_Cutter, ItemList.Machine_IV_Cutter };
    private static final ItemList[] ASSEMBLERS = { ItemList.Machine_EV_Assembler, ItemList.Machine_IV_Assembler };

    public final ItemStack glass = ItemList.ReinforcedGlass.get(1);
    public final ItemStack plates = GameRegistry.findItemStack(Mods.NewHorizonsCoreMod.ID, "ReinforcedGlassPlate", 2);
    public final ItemStack frame = GTOreDictUnificator.get(OrePrefixes.frameGt, Materials.Titanium, 1);
    public final ItemStack sensor = ItemList.Sensor_EV.get(1);
    public final ItemStack screen = ItemList.Cover_Screen.get(1);
    public final ItemStack window;
    // NHCore 2.9.108 gives 1200 ticks at 30 EU/t. GT5U's ordinary water variant doubles that time.
    public final FluidStack water = Materials.Water.getFluid(112);
    public final FluidStack solder = Materials.SolderingAlloy.getMolten(INGOTS);

    public WindowBill(ItemStack window) {
        this.window = window;
    }

    public static boolean supported(boolean cutting, int meta, int tier, long voltage) {
        ItemList[] models = cutting ? CUTTERS : ASSEMBLERS;
        int offset = tier - (cutting ? 1 : 4);
        return offset >= 0 && offset < models.length
            && voltage == GTValues.V[tier]
            && models[offset].hasBeenSet()
            && models[offset].get(1)
                .getItemDamage() == meta;
    }

    public ItemStack[] parts() {
        return new ItemStack[] { frame, plates, sensor, screen };
    }

    public boolean available() {
        return glass != null && glass.stackSize == 1
            && plates != null
            && plates.stackSize == 2
            && frame != null
            && sensor != null
            && screen != null
            && water != null
            && solder != null
            && window != null
            && window.stackSize == 1;
    }

    /** Larger tank contents can unlock another recipe. Check the planned machine charge, too. */
    public boolean matches(long cutVoltage, long assemblyVoltage, FluidStack cuttingTank, FluidStack solderTank) {
        if (!available()) return false;
        try {
            GTRecipe cut = new RecipeContract("window_cut", cutterRecipes, cutVoltage, TierEU.RECIPE_LV, 120 * SECONDS)
                .in("glass", glass)
                .in("water", water)
                .out("plates", plates)
                .match();
            GTRecipe join = new RecipeContract(
                "window_join",
                assemblerRecipes,
                assemblyVoltage,
                TierEU.RECIPE_EV,
                10 * SECONDS,
                DIAL,
                0).in("frame", frame)
                    .in("plates", plates)
                    .in("sensor", sensor)
                    .in("screen", screen)
                    .in("solder", solder)
                    .out("window", window)
                    .match();
            return (cuttingTank == null || unique(cutterRecipes, cut, cutVoltage, cuttingTank, glass))
                && (solderTank == null || unique(
                    assemblerRecipes,
                    join,
                    assemblyVoltage,
                    solderTank,
                    frame,
                    plates,
                    sensor,
                    screen,
                    GTUtility.getIntegratedCircuit(DIAL)));
        } catch (IllegalArgumentException unavailable) {
            return false;
        }
    }

    private static boolean unique(RecipeMap<?> map, GTRecipe expected, long voltage, FluidStack tank,
        ItemStack... items) {
        GTRecipe[] results = map.findRecipeQuery()
            .items(items)
            .fluids(tank.copy())
            .voltage(voltage)
            .findAll()
            .limit(2)
            .toArray(GTRecipe[]::new);
        return results.length == 1 && results[0] == expected;
    }
}
