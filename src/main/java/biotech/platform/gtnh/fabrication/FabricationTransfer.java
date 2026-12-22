package biotech.platform.gtnh.fabrication;

import net.minecraft.item.ItemStack;

import biotech.platform.gtnh.platinum.BusPlan;

/** Split complete sets only. The caller checks tank and machine limits before committing all lanes together. */
final class FabricationTransfer {

    interface Capacity {

        int room(int slot, ItemStack stack);
    }

    private FabricationTransfer() {}

    static int complete(BusPlan source, ItemStack[] parts, int lanes, int limit) {
        if (lanes < 1 || limit < 1 || parts.length == 0) return 0;
        int result = limit;
        for (int i = 0; i < parts.length; i++) {
            ItemStack part = parts[i];
            if (part == null || part.getItem() == null || part.stackSize < 1 || part.hasTagCompound()) return 0;
            for (int j = 0; j < i; j++) if (part.isItemEqual(parts[j])) return 0;
            long available = source.count(part) / lanes / part.stackSize;
            result = (int) Math.min(result, Math.min(available, part.getMaxStackSize() / part.stackSize));
        }
        return result;
    }

    static ItemStack load(ItemStack part, int batches) {
        ItemStack item = part.copy();
        item.stackSize = Math.multiplyExact(item.stackSize, batches);
        return item;
    }

    static boolean stage(BusPlan source, BusPlan target, int start, ItemStack[] parts, int batches, Capacity capacity) {
        if (batches < 1 || parts.length == 0) return false;
        for (int i = 0; i < parts.length; i++) {
            final int destination = start + i;
            ItemStack item = load(parts[i], batches);
            if (!source.move(target, item, item.stackSize, slot -> slot == destination ? capacity.room(slot, item) : 0))
                return false;
        }
        return true;
    }
}
