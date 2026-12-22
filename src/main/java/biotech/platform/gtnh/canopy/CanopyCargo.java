package biotech.platform.gtnh.canopy;

import java.util.function.BooleanSupplier;
import java.util.function.IntPredicate;

import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;

import biotech.content.plan.CanopyPlan.Shelf;
import biotech.platform.gtnh.platinum.BusPlan;

/** The caller authenticates the held variety, receiver and selector before and after the move. */
final class CanopyCargo {

    final long stored;
    final int amount;
    private final BusPlan pack, stock;
    private final ItemStack sample;
    private final Shelf shelf;

    CanopyCargo(Shelf shelf, ItemStack sample, IInventory inventory, IInventory bus, IntPredicate allowed) {
        this.shelf = shelf;
        this.sample = sample.copy();
        pack = new BusPlan(inventory, i -> {
            if (i < 9 || i >= 36) return false;
            ItemStack item = inventory.getStackInSlot(i);
            return item != null && sample.isItemEqual(item)
                && !item.hasTagCompound()
                && item.stackSize > 0
                && item.stackSize <= Math.min(item.getMaxStackSize(), inventory.getInventoryStackLimit());
        });
        stock = new BusPlan(bus, allowed);
        stored = stock.count(sample);
        amount = shelf.send(sample.stackSize, pack.count(sample), stored);
    }

    boolean send(int slot, BooleanSupplier before, BooleanSupplier connected) {
        return amount > 0 && pack.move(stock, sample, amount, i -> i == slot ? shelf.target : 0)
            && BusPlan.commitChecked(before, connected, () -> true, pack, stock);
    }
}
