package biotech.content.gtnh.corridor;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.WorkbenchRecipe;
import biotech.content.plan.Era;
import biotech.core.industry.corridor.CorridorPlan;
import gregtech.api.enums.ItemList;

/** One IV tool wall and two local sorting lanes. A real ingot mould selects the ingot fraction without casting. */
public final class CorridorParts {

    public static final String KEY = "corridor_station";
    public static final CorridorPlan PLAN = new CorridorPlan(
        "biotech:corridor/gold_v1",
        "biotech:tool_wall/ingot_mould",
        2,
        64,
        2,
        3,
        1,
        20,
        Era.LV.voltage,
        Era.LV.voltage);
    public static final int CONFIRM_TICKS = 200;

    private CorridorParts() {}

    public static void recipe(Block station) {
        WorkbenchRecipe.add(
            new ItemStack(station),
            "GSG",
            "CHC",
            "BAB",
            'G',
            Blocks.glass,
            'S',
            ItemList.Sensor_IV.get(1),
            'C',
            ItemList.Conveyor_Module_IV.get(1),
            'H',
            ItemList.Hull_IV.get(1),
            'B',
            Blocks.chest,
            'A',
            ItemList.Robot_Arm_IV.get(1));
    }

    public static ItemStack gauge() {
        ItemStack sample = ItemList.Shape_Mold_Ingot.get(1);
        return sample != null && sample.getItem() != null && sample.stackSize == 1 ? sample : null;
    }

    public static boolean matches(ItemStack held) {
        return held != null && ItemStack.areItemStacksEqual(gauge(), held);
    }

    public static boolean input(ItemStack stack, boolean small) {
        return stack != null && stack.getItem() == (small ? Items.gold_nugget : Items.gold_ingot)
            && stack.getItemDamage() == 0
            && !stack.hasTagCompound()
            && stack.stackSize > 0
            && stack.stackSize <= Math.min(stack.getMaxStackSize(), PLAN.inputLimit);
    }

    public static ItemStack material(boolean small, int count) {
        if (count < 1 || count > PLAN.inputLimit) throw new IllegalArgumentException("Invalid sorting stack");
        return new ItemStack(small ? Items.gold_nugget : Items.gold_ingot, count);
    }
}
