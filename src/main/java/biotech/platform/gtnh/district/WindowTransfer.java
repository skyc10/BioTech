package biotech.platform.gtnh.district;

import java.util.function.BooleanSupplier;

import net.minecraft.item.ItemStack;

import biotech.platform.gtnh.platinum.BusPlan;

/** West, north, south, east is also the debit-before-credit commit order for each of the three operations. */
final class WindowTransfer {

    interface Capacity {

        int limit(int slot, ItemStack item);
    }

    private final BusPlan stock, cutter, maker, receiver;

    WindowTransfer(BusPlan stock, BusPlan cutter, BusPlan maker, BusPlan receiver) {
        this.stock = stock;
        this.cutter = cutter;
        this.maker = maker;
        this.receiver = receiver;
    }

    private static boolean move(BusPlan from, BusPlan to, ItemStack part, int destination, Capacity room) {
        if (part == null || part.getItem() == null
            || part.hasTagCompound()
            || part.stackSize < 1
            || part.stackSize > part.getMaxStackSize()) return false;
        return from.move(
            to,
            part,
            part.stackSize,
            i -> i == destination ? Math.min(part.getMaxStackSize(), room.limit(i, part)) : 0);
    }

    boolean cut(ItemStack glass, int slot, Capacity room) {
        return move(stock, cutter, glass, slot, room);
    }

    boolean assemble(ItemStack plates, ItemStack[] parts, int first, Capacity room) {
        if (cutter.count(plates) != plates.stackSize) return false;
        boolean included = false;
        for (int i = 0; i < parts.length; i++) {
            ItemStack part = parts[i];
            boolean fromCutter = ItemStack.areItemStacksEqual(plates, part);
            if (!move(fromCutter ? cutter : stock, maker, part, first + i, room)) return false;
            included |= fromCutter;
        }
        return included;
    }

    boolean deliver(ItemStack window, int slot, Capacity room) {
        return maker.count(window) == 1 && move(maker, receiver, window, slot, room);
    }

    boolean commit(BooleanSupplier before, BooleanSupplier after) {
        return BusPlan.commitChecked(before, after, () -> true, stock, cutter, maker, receiver);
    }
}
