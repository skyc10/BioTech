package biotech.platform.gtnh.farm;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.WorkbenchRecipe;
import cpw.mods.fml.common.registry.GameRegistry;

/** Silverthread compatibility facade kept for existing cards and saved references. */
public final class Silverthread {

    public static WildPlant plant;
    public static net.minecraft.item.Item seed, fibre;

    private Silverthread() {}

    public static void register() {
        plant = new WildPlant("silverthread", WildPlants.SILVERTHREAD, WildPlant.Habitat.BANK, 2, 9, false);
        plant.register();
        seed = plant.seed;
        fibre = plant.product;
        FieldNotes.register();
    }

    public static void recipes() {
        WorkbenchRecipe
            .add(new ItemStack(seed), " R ", "SWS", " R ", 'R', Items.reeds, 'S', Items.wheat_seeds, 'W', Items.wheat);
        GameRegistry.addShapelessRecipe(new ItemStack(Items.string), fibre, fibre, fibre, fibre);
    }

    static int room(ItemStack[] slots, net.minecraft.item.Item item, int count, int reserved) {
        return WildPlant.room(slots, item, count, reserved);
    }
}
