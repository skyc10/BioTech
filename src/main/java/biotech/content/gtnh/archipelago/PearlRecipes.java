package biotech.content.gtnh.archipelago;

import static biotech.core.industry.ProcessRoute.item;
import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;
import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import org.apache.logging.log4j.LogManager;

import biotech.content.gtnh.platinum.RecipeContract;
import biotech.core.industry.archipelago.SailKit;
import biotech.platform.gtnh.Works;
import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TierEU;
import gregtech.api.util.GTOreDictUnificator;

/** Replacement sails are physical UV assembler products. No part of the UIV first weave is redeemed here. */
public final class PearlRecipes {

    public static final String STATION = "biotech:twin_pearls";
    public static final SailKit KIT = new SailKit(
        item("biotech:sail_left"),
        item("biotech:sail_right"),
        item("biotech:frame/tungsten_steel"),
        2);

    private static final Item LEFT = part("sail_left"), RIGHT = part("sail_right");
    private static final Item BUNDLE = part("sail_refit_kit").setMaxStackSize(1);

    private PearlRecipes() {}

    private static Item part(String name) {
        return new Item().setUnlocalizedName("biotech." + name)
            .setTextureName("biotech:" + name);
    }

    public static void register() {
        GameRegistry.registerItem(LEFT, "sail_left");
        GameRegistry.registerItem(RIGHT, "sail_right");
        GameRegistry.registerItem(BUNDLE, "sail_refit_kit");
    }

    public static ItemStack sail(boolean right) {
        return new ItemStack(right ? RIGHT : LEFT);
    }

    public static ItemStack frame() {
        return GTOreDictUnificator.get(OrePrefixes.frameGt, Materials.TungstenSteel, 1);
    }

    /** No untagged bundle can be opened. The inventory transaction fills the manifest before publishing the item. */
    public static ItemStack shell() {
        return new ItemStack(BUNDLE);
    }

    private static RecipeContract station() {
        return new RecipeContract("twin_pearls", assemblerRecipes, TierEU.UV, TierEU.RECIPE_UV, 40 * SECONDS, 22, 0)
            .in("hull", ItemList.Hull_UV.get(1))
            .in("arm", ItemList.Robot_Arm_UV.get(2))
            .in("sensor", ItemList.Sensor_UV.get(2))
            .in("frame/tungsten_steel", GTOreDictUnificator.get(OrePrefixes.frameGt, Materials.TungstenSteel, 2))
            .in("solder", Materials.SolderingAlloy.getMolten(8 * INGOTS))
            .out("twin_pearls", Works.stack(STATION));
    }

    private static RecipeContract panel(boolean right) {
        String name = right ? "sail_right" : "sail_left";
        return new RecipeContract(name, assemblerRecipes, TierEU.UV, TierEU.RECIPE_UV, 10 * SECONDS, right ? 24 : 23, 0)
            .in("platinum_foil", GTOreDictUnificator.get(OrePrefixes.foil, Materials.Platinum, 8))
            .in("gold_wire", GTOreDictUnificator.get(OrePrefixes.wireGt01, Materials.Gold, 4))
            .in("solder", Materials.SolderingAlloy.getMolten(INGOTS))
            .out(name, sail(right));
    }

    public static void recipes() {
        try {
            station().assemble();
            panel(false).assemble();
            panel(true).assemble();
        } catch (RuntimeException | LinkageError error) {
            LogManager.getLogger("biotech")
                .error("Could not register Twin Pearls assembly", error);
        }
    }

    /** Fail closed on a missing recipe or a competing selector. Unpacking existing goods needs no new recipe. */
    public static String verify() {
        try {
            station().match();
            panel(false).match();
            panel(true).match();
            return null;
        } catch (RuntimeException | LinkageError error) {
            return error instanceof IllegalArgumentException && error.getMessage() != null ? error.getMessage()
                : "twin_pearls/" + error.getClass()
                    .getSimpleName();
        }
    }
}
