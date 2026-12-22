package biotech.content.gtnh.planter;

import java.util.function.Function;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.WorkbenchRecipe;
import biotech.content.plan.Era;
import gregtech.api.enums.ItemList;

/** LV hand-operated planter. Crop growth and the actual drops are supplied by the existing game. */
public final class PlanterRecipe {

    private PlanterRecipe() {}

    public static void register(Function<String, ItemStack> lookup) {
        WorkbenchRecipe.add(
            lookup.apply(Era.LV.machine),
            " S ",
            " P ",
            "WMW",
            'S',
            Items.wheat_seeds,
            'P',
            Items.flower_pot,
            'W',
            new ItemStack(Blocks.wooden_slab, 1, 0),
            'M',
            ItemList.Electric_Piston_LV.get(1));
    }
}
