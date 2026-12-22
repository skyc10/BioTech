package biotech.content.gtnh.minerals;

import net.minecraft.item.ItemStack;

/** Collapse the verified seven physical slots to three counts for both the bus plan and its NEI total. */
public final class ActivationLot {

    private ActivationLot() {}

    public static ItemStack[] groups(ItemStack[] outputs) {
        if (outputs.length != 7) throw new IllegalArgumentException("Expected seven activation outputs");
        return new ItemStack[] { group(outputs, 0, 3), group(outputs, 3, 6), group(outputs, 6, 7) };
    }

    private static ItemStack group(ItemStack[] items, int first, int end) {
        ItemStack total = items[first].copy();
        int count = 0;
        for (int i = first; i < end; i++) {
            if (!total.isItemEqual(items[i]) || items[i].hasTagCompound() || items[i].stackSize <= 0)
                throw new IllegalArgumentException("Invalid activation product " + i);
            count = Math.addExact(count, items[i].stackSize);
        }
        total.stackSize = count;
        return total;
    }
}
