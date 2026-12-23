package biotech.integrations.cropsnh;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

/** Exact alternate seeds in the 2.9.3 registry. These are references only, never machine inputs. */
public enum FieldSpecimen {

    CANE("sugarCane", "minecraft:reeds:0"),
    OAK("bonsaiOak", "minecraft:sapling:0"),
    RUBBER("bonsaiRubber", "IC2:blockRubSapling:0"),
    COTTON("cotton", "Natura:barleyFood:3", "Natura:barley.seed:1", "harvestcraft:cottonItem:0",
        "harvestcraft:cottonseedItem:0"),
    RED("redMushroom", "minecraft:red_mushroom:0"),
    BROWN("brownMushroom", "minecraft:brown_mushroom:0");

    public final String key, species;
    private final String[] items;

    FieldSpecimen(String key, String... items) {
        this.key = key;
        this.species = "biotech:" + key;
        this.items = items;
    }

    static String card(String id) {
        for (FieldSpecimen specimen : values()) if (("cropsnh:" + specimen.key).equals(id)) return specimen.species;
        return null;
    }

    public static String identify(ItemStack stack) {
        if (stack.hasTagCompound()) return null;
        String id = Item.itemRegistry.getNameForObject(stack.getItem()) + ":" + stack.getItemDamage();
        for (FieldSpecimen specimen : values())
            for (String item : specimen.items) if (item.equals(id)) return specimen.species;
        return null;
    }
}
