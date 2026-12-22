package biotech.platform.gtnh.flowerbed;

import java.util.function.BooleanSupplier;
import java.util.function.IntToLongFunction;

import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;

import biotech.core.industry.flowerbed.FlowerSplit;
import biotech.platform.gtnh.platinum.BusPlan;

/** Four independent local buses. A rejected destination discards every detached debit, including the other lane. */
final class FlowerRackTransfer {

    static final class Port {

        final IInventory bus;
        final IntToLongFunction limit;

        Port(IInventory bus, IntToLongFunction limit) {
            this.bus = bus;
            this.limit = limit;
        }

        boolean accepts(ItemStack salt) {
            for (int i = 0; i < bus.getSizeInventory(); ++i) {
                ItemStack stack = bus.getStackInSlot(i);
                if (stack != null && (!salt.isItemEqual(stack) || stack.hasTagCompound()
                    || stack.stackSize < 1
                    || stack.stackSize > limit.applyAsLong(i))) return false;
            }
            return true;
        }

        BusPlan snapshot() {
            // Include even the empty inlet and non-physical slots in the before/after comparison.
            return new BusPlan(bus, i -> true);
        }
    }

    private final BusPlan[] plans = new BusPlan[4];
    private final Port[] ports;
    private final ItemStack salt;
    private boolean ready;
    FlowerSplit split;

    FlowerRackTransfer(ItemStack salt, Port left, Port right, Port samples, Port recovery) {
        this.salt = salt.copy();
        ports = new Port[] { left, right, samples, recovery };
    }

    String prepare() {
        ready = false;
        if (salt.getItem() == null || salt.stackSize != 1 || salt.hasTagCompound()) return "recipe";
        for (int i = 0; i < ports.length; ++i) {
            for (int j = 0; j < i; ++j) if (ports[i].bus == ports[j].bus) return "ports";
            if (!ports[i].accepts(salt)) return "material";
            plans[i] = ports[i].snapshot();
        }
        split = new FlowerSplit(plans[0].count(salt), plans[1].count(salt));
        if (split.samples == 0) return "empty";
        if (!plans[2].insert(salt, split.samples, ports[2].limit)) return "samples";
        if (split.recovery > 0 && !plans[3].insert(salt, split.recovery, ports[3].limit)) return "recovery";
        if (split.left > 0 && !plans[0].extract(salt, split.left)
            || split.right > 0 && !plans[1].extract(salt, split.right)) return "changed";
        ready = true;
        return null;
    }

    boolean commit(BooleanSupplier connected) {
        if (!ready) return false;
        ready = false;
        return BusPlan.commitChecked(connected, connected, () -> true, plans);
    }
}
