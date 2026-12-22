package biotech.platform.gtnh.street;

import net.minecraft.item.ItemStack;

import biotech.content.gtnh.street.SplitMaterials;

/** Read every cargo slot, including protected contents. A mixed lot must not turn into a smaller valid one. */
final class SplitStock {

    final ItemStack sample;
    final int total;

    private SplitStock(ItemStack sample, int total) {
        this.sample = sample;
        this.total = total;
    }

    static SplitStock read(ItemStack[] slots) {
        if (slots == null) return null;
        ItemStack sample = null;
        int total = 0;
        for (ItemStack stack : slots) {
            if (stack == null) continue;
            if (!SplitMaterials.plain(stack) || total > Integer.MAX_VALUE - stack.stackSize) return null;
            if (sample == null) {
                sample = stack.copy();
                sample.stackSize = 1;
            } else if (!sample.isItemEqual(stack)) return null;
            total += stack.stackSize;
        }
        return new SplitStock(sample, total);
    }

    boolean compatible(ItemStack other) {
        return sample == null || sample.isItemEqual(other);
    }
}
