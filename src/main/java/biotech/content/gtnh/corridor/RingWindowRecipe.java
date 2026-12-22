package biotech.content.gtnh.corridor;

import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;
import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import java.util.function.Function;

import net.minecraft.item.ItemStack;

import org.apache.logging.log4j.LogManager;

import biotech.content.gtnh.platinum.RecipeContract;
import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.Mods;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TierEU;
import gregtech.api.util.GTOreDictUnificator;

/** A passive wall display uses one EV sensor and both panes from a single reinforced glass cutting job. */
public final class RingWindowRecipe {

    private RingWindowRecipe() {}

    public static void register(Function<String, ItemStack> lookup) {
        // CoreMod 2.9.108 registers the item in preInit, but its ore name only in postInit. Avoid a load-order race.
        ItemStack panes = GameRegistry.findItemStack(Mods.NewHorizonsCoreMod.ID, "ReinforcedGlassPlate", 2);
        if (panes == null || panes.stackSize != 2) {
            LogManager.getLogger("biotech")
                .warn("Ring Window assembly unavailable without GTNH reinforced glass plates");
            return;
        }
        new RecipeContract("ring_window", assemblerRecipes, TierEU.EV, TierEU.RECIPE_EV, 10 * SECONDS, 8, 0)
            .in("frame/titanium", GTOreDictUnificator.get(OrePrefixes.frameGt, Materials.Titanium, 1))
            .in("reinforced_glass_plate", panes)
            .in("sensor_ev", ItemList.Sensor_EV.get(1))
            .in("screen", ItemList.Cover_Screen.get(1))
            .in("solder", Materials.SolderingAlloy.getMolten(INGOTS))
            .out("ring_window", lookup.apply("biotech:ring_window"))
            .assemble();
    }
}
