package biotech.content.gtnh;

import java.util.function.Function;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import gregtech.api.enums.ItemList;

/** Three hand-crafted readers. Only stateless stations are upgraded, never a sifter with a history. */
public final class RecordsRecipes {

    private RecordsRecipes() {}

    public static void register(Function<String, ItemStack> lookup) {
        register(
            lookup.apply("biotech:nameplate_bench"),
            ItemList.Electric_Piston_LV.get(1),
            new ItemStack(Items.book),
            ItemList.Hull_LV.get(1));
        register(
            lookup.apply("biotech:life_index"),
            ItemList.Electric_Motor_MV.get(1),
            lookup.apply("biotech:seed_atlas"),
            ItemList.Hull_MV.get(1));
        register(
            lookup.apply("biotech:museum"),
            ItemList.Electric_Motor_MV.get(1),
            lookup.apply("biotech:nameplate_bench"),
            ItemList.Hull_MV.get(1));
    }

    private static void register(ItemStack output, ItemStack drive, ItemStack reference, ItemStack hull) {
        WorkbenchRecipe.add(
            output,
            "GDG",
            "PRP",
            "WHW",
            'G',
            new ItemStack(Blocks.glass),
            'D',
            drive,
            'P',
            Items.paper,
            'R',
            reference,
            'W',
            Items.redstone,
            'H',
            hull);
    }
}
