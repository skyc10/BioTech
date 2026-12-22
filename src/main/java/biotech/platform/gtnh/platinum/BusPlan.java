package biotech.platform.gtnh.platinum;

import java.util.function.BooleanSupplier;
import java.util.function.IntPredicate;
import java.util.function.IntToLongFunction;

import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;

/** Detached slot changes for a single local bus. An unsuccessful plan is discarded without touching the live bus. */
public final class BusPlan {

    // All callers run synchronously on the server thread. A slot setter must not start another transfer.
    private static boolean editing;

    private final IInventory bus;
    private final boolean[] allowed;
    private final ItemStack[] before;
    private final ItemStack[] after;

    public BusPlan(IInventory bus, IntPredicate allowed) {
        this.bus = bus;
        int n = bus.getSizeInventory();
        this.allowed = new boolean[n];
        before = new ItemStack[n];
        after = new ItemStack[n];
        for (int i = 0; i < n; i++) {
            if (!allowed.test(i)) continue;
            this.allowed[i] = true;
            before[i] = copy(bus.getStackInSlot(i));
            after[i] = copy(before[i]);
        }
    }

    private static ItemStack copy(ItemStack stack) {
        return stack == null ? null : stack.copy();
    }

    static boolean same(ItemStack actual, ItemStack sample) {
        return actual != null && actual.stackSize > 0
            && sample.isItemEqual(actual)
            && ItemStack.areItemStackTagsEqual(sample, actual);
    }

    public long count(ItemStack sample) {
        long count = 0;
        for (ItemStack stack : after) {
            if (same(stack, sample)) count += stack.stackSize;
        }
        return count;
    }

    /** Both plans are still detached. The caller must commit or discard the pair together. */
    public boolean move(BusPlan target, ItemStack sample, int amount, IntToLongFunction limit) {
        if (target == null || bus == target.bus || !available(sample, amount) || !target.insert(sample, amount, limit))
            return false;
        subtract(sample, amount);
        return true;
    }

    /** Plan a receipt from an external order. Merge before filling the remaining eligible slots. */
    public boolean insert(ItemStack sample, int amount, IntToLongFunction limit) {
        if (sample == null || sample.getItem() == null || sample.stackSize <= 0 || amount < 1) return false;
        ItemStack[] staged = after.clone();
        int remaining = amount;
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < staged.length && remaining > 0; i++) {
                ItemStack current = staged[i];
                if (!allowed[i] || (pass == 0 ? !same(current, sample) : current != null)) continue;
                int stored = current == null ? 0 : current.stackSize;
                long capacity = Math.min(Integer.MAX_VALUE, limit.applyAsLong(i));
                if (capacity <= stored) continue;
                int added = (int) Math.min(remaining, capacity - stored);
                staged[i] = sample.copy();
                staged[i].stackSize = stored + added;
                remaining -= added;
            }
        }
        if (remaining > 0) return false;
        System.arraycopy(staged, 0, after, 0, staged.length);
        return true;
    }

    /** Plan the whole debit to an external order or leave this plan unchanged. */
    public boolean extract(ItemStack sample, int amount) {
        if (!available(sample, amount)) return false;
        subtract(sample, amount);
        return true;
    }

    private boolean available(ItemStack sample, int amount) {
        return sample != null && sample.getItem() != null
            && sample.stackSize > 0
            && amount > 0
            && count(sample) >= amount;
    }

    private void subtract(ItemStack sample, int amount) {
        for (int i = 0; i < after.length && amount > 0; i++) {
            ItemStack stack = after[i];
            if (!same(stack, sample)) continue;
            int taken = Math.min(stack.stackSize, amount);
            stack.stackSize -= taken;
            if (stack.stackSize == 0) after[i] = null;
            amount -= taken;
        }
    }

    public boolean matches(boolean committed) {
        if (bus.getSizeInventory() != before.length) return false;
        ItemStack[] expected = committed ? after : before;
        for (int i = 0; i < before.length; i++) {
            if (allowed[i] && !ItemStack.areItemStacksEqual(expected[i], bus.getStackInSlot(i))) return false;
        }
        return true;
    }

    /** Supply debits before receipts. A preflight may depend on empty slots that the commit itself fills. */
    public static boolean commit(BooleanSupplier allowed, BusPlan... plans) {
        return commitChecked(allowed, () -> true, () -> true, plans);
    }

    /**
     * Revalidate physical connections after the writes. Only then settle a station's single-use offer.
     * A false result means no change was made or every touched slot was restored. A failed reversal
     * is exceptional and must stop the caller before it can reissue a receipt.
     */
    public static boolean commitChecked(BooleanSupplier allowed, BooleanSupplier connected, BooleanSupplier settle,
        BusPlan... plans) {
        if (editing || plans.length == 0) return false;
        int[] attempted = new int[plans.length];
        boolean accepted = false;
        editing = true;
        try {
            if (!allowed.getAsBoolean()) return false;
            for (int i = 0; i < plans.length; i++) {
                if (!plans[i].matches(false)) return false;
                for (int j = 0; j < i; j++) if (plans[i].bus == plans[j].bus) return false;
            }
            for (int i = 0; i < plans.length; i++) {
                BusPlan plan = plans[i];
                if (!plan.matches(false) || !plan.apply(attempted, i) || !plan.matches(true)) return false;
            }
            if (!connected.getAsBoolean()) return false;
            for (BusPlan plan : plans) if (!plan.matches(true)) return false;
            accepted = settle.getAsBoolean();
            return accepted;
        } finally {
            try {
                if (!accepted) {
                    for (int i = plans.length - 1; i >= 0; i--) {
                        if (attempted[i] > 0) plans[i].undo(attempted[i]);
                    }
                }
            } finally {
                editing = false;
            }
        }
    }

    private boolean apply(int[] attempted, int index) {
        for (int i = 0; i < before.length; i++) {
            if (ItemStack.areItemStacksEqual(before[i], after[i])) continue;
            if (!ItemStack.areItemStacksEqual(before[i], bus.getStackInSlot(i))) return false;
            // A setter may raise after it has already taken ownership of the supplied stack.
            attempted[index] = i + 1;
            bus.setInventorySlotContents(i, copy(after[i]));
            if (!ItemStack.areItemStacksEqual(after[i], bus.getStackInSlot(i))) return false;
        }
        if (attempted[index] > 0) bus.markDirty();
        return true;
    }

    private void undo(int stop) {
        for (int i = stop - 1; i >= 0; i--) {
            if (ItemStack.areItemStacksEqual(before[i], after[i])) continue;
            ItemStack live = bus.getStackInSlot(i);
            if (ItemStack.areItemStacksEqual(before[i], live)) continue;
            if (!ItemStack.areItemStacksEqual(after[i], live))
                throw new IllegalStateException("Bus slot changed during reversal: " + i);
            bus.setInventorySlotContents(i, copy(before[i]));
        }
        bus.markDirty();
        for (int i = 0; i < stop; i++) {
            if (!ItemStack.areItemStacksEqual(before[i], after[i])
                && !ItemStack.areItemStacksEqual(before[i], bus.getStackInSlot(i)))
                throw new IllegalStateException("Bus did not reverse slot " + i);
        }
    }

    public void write(boolean commit) {
        for (int i = 0; i < before.length; i++) {
            if (ItemStack.areItemStacksEqual(before[i], after[i])) continue;
            bus.setInventorySlotContents(i, copy(commit ? after[i] : before[i]));
        }
        bus.markDirty();
    }
}
