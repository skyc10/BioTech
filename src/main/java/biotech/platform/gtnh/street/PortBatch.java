package biotech.platform.gtnh.street;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.function.BooleanSupplier;

import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.oredict.OreDictionary;

import biotech.platform.gtnh.platinum.BusPlan;
import biotech.platform.gtnh.street.StreetPorts.Transfer;

/** One synchronous handoff. A bus may supply several destinations or receive several deliveries in the same click. */
final class PortBatch {

    interface Rules {

        int limit(int slot, ItemStack stack);

        boolean extract(int slot, ItemStack stack);

        boolean insert(int slot, ItemStack stack);

        boolean limited();
    }

    private static final class Port {

        final IInventory inventory;
        final Rules rules;
        final BusPlan plan;
        final ItemStack[] projected, touched;
        boolean debit, credit;

        Port(IInventory inventory, int slots, Rules rules) {
            this.inventory = inventory;
            this.rules = rules;
            projected = new ItemStack[slots];
            touched = new ItemStack[slots];
            for (int i = 0; i < slots; i++) projected[i] = copy(inventory.getStackInSlot(i));
            plan = new BusPlan(inventory, i -> i < slots);
        }

        int limit(int i, ItemStack sample) {
            int capacity = Math.min(inventory.getInventoryStackLimit(), rules.limit(i, sample));
            return Math.min(sample.getMaxStackSize(), capacity);
        }

        boolean matches(boolean written) {
            if (!plan.matches(written)) return false;
            for (int i = 0; i < projected.length; i++) {
                ItemStack live = inventory.getStackInSlot(i);
                if (live != null && (!plain(live) || live.stackSize > limit(i, live) || !rules.extract(i, live)))
                    return false;
                if (written && !ItemStack.areItemStacksEqual(live, projected[i])) return false;
                ItemStack change = touched[i];
                if (change != null && (!rules.extract(i, change) || change.stackSize > limit(i, change)
                    || credit && !rules.insert(i, change))) return false;
            }
            return true;
        }

        int count(ItemStack sample) {
            int total = 0;
            for (int i = 0; i < projected.length; i++) {
                ItemStack current = projected[i];
                if (current != null && current.isItemEqual(sample) && rules.extract(i, current))
                    total = Math.addExact(total, current.stackSize);
            }
            return total;
        }

        /** The GT one-stack switch sees the live slots only. Reserve its one slot even for an initially empty bus. */
        int[] limits(ItemStack sample) {
            int[] limits = new int[projected.length];
            int occupied = -1;
            for (int i = 0; i < projected.length; i++) {
                if (projected[i] == null) continue;
                if (!projected[i].isItemEqual(sample)) return limits;
                if (occupied < 0) occupied = i;
            }
            for (int i = 0; i < projected.length; i++) {
                if (rules.limited() && occupied >= 0 && occupied != i) continue;
                if (!rules.extract(i, sample) || !rules.insert(i, sample)) continue;
                limits[i] = limit(i, sample);
                if (rules.limited() && limits[i] > 0) break;
            }
            return limits;
        }

        int room(ItemStack sample) {
            int[] limits = limits(sample);
            int total = 0;
            for (int i = 0; i < limits.length; i++)
                total = Math.addExact(total, Math.max(0, limits[i] - size(projected[i])));
            return total;
        }

        boolean move(Port target, ItemStack sample, int amount) {
            if (credit || target.debit || count(sample) < amount) return false;
            int[] limits = target.limits(sample);
            if (!plan.move(target.plan, sample, amount, i -> limits[i])) return false;
            debit = true;
            target.credit = true;
            // Mirror BusPlan's extraction and merge order for subsequent reads. Recheck every slot after writing.
            int remaining = amount;
            for (int i = 0; i < projected.length && remaining > 0; i++) {
                ItemStack current = projected[i];
                if (current == null || !current.isItemEqual(sample)) continue;
                int taken = Math.min(remaining, current.stackSize);
                if (!rules.extract(i, current)) return false;
                if (touched[i] == null) touched[i] = current.copy();
                current.stackSize -= taken;
                if (current.stackSize == 0) projected[i] = null;
                remaining -= taken;
            }
            for (int pass = 0; pass < 2; pass++) {
                for (int i = 0; i < limits.length && amount > 0; i++) {
                    ItemStack current = target.projected[i];
                    if ((pass == 0) != (current != null)) continue;
                    int added = Math.min(amount, limits[i] - size(current));
                    if (added <= 0) continue;
                    target.projected[i] = sample.copy();
                    target.projected[i].stackSize = size(current) + added;
                    target.touched[i] = target.projected[i];
                    amount -= added;
                }
            }
            return remaining == 0 && amount == 0;
        }
    }

    private final EnumMap<ForgeDirection, Port> ports = new EnumMap<>(ForgeDirection.class);
    private final List<Transfer> moves = new ArrayList<>();
    private boolean closed, committed;

    static boolean plain(ItemStack sample) {
        return sample != null && sample.getItem() != null
            && !sample.hasTagCompound()
            && sample.stackSize > 0
            && sample.stackSize <= sample.getMaxStackSize()
            && sample.getItemDamage() >= 0
            && sample.getItemDamage() < OreDictionary.WILDCARD_VALUE;
    }

    private static int size(ItemStack stack) {
        return stack == null ? 0 : stack.stackSize;
    }

    private static ItemStack copy(ItemStack stack) {
        return stack == null ? null : stack.copy();
    }

    boolean add(ForgeDirection side, IInventory inventory, int slots, Rules rules) {
        if (closed || !moves.isEmpty()
            || side == null
            || side.offsetX == 0 && side.offsetZ == 0
            || ports.containsKey(side)
            || inventory == null
            || slots < 1
            || slots > inventory.getSizeInventory()
            || rules == null) return false;
        for (Port port : ports.values()) if (port.inventory == inventory) return false;
        for (int i = 0; i < slots; i++) {
            ItemStack stack = inventory.getStackInSlot(i);
            if (stack != null && !plain(stack)) return false;
        }
        Port port = new Port(inventory, slots, rules);
        if (!port.matches(false)) return false;
        ports.put(side, port);
        return true;
    }

    /** Consume two untouched views. Keep their original snapshots and access rules, never resample the live slots. */
    static PortBatch join(PortBatch a, PortBatch b) {
        if (a == null || b == null || a == b || a.closed || b.closed || !a.moves.isEmpty() || !b.moves.isEmpty())
            return null;
        a.closed = b.closed = true;
        for (Port left : a.ports.values()) {
            for (Port right : b.ports.values()) if (left.inventory == right.inventory) return null;
        }
        PortBatch joined = new PortBatch();
        joined.ports.putAll(a.ports);
        joined.ports.putAll(b.ports);
        if (joined.ports.size() != a.ports.size() + b.ports.size() || !joined.valid()) return null;
        return joined;
    }

    ItemStack[] contents(ForgeDirection side) {
        Port port = ports.get(side);
        if (port == null || closed && !committed) return new ItemStack[0];
        ItemStack[] stacks = new ItemStack[port.projected.length];
        for (int i = 0; i < stacks.length; i++) stacks[i] = copy(port.projected[i]);
        return stacks;
    }

    int count(ForgeDirection side, ItemStack sample) {
        Port port = ports.get(side);
        return port == null || closed && !committed || !plain(sample) ? 0 : port.count(sample);
    }

    int room(ForgeDirection side, ItemStack sample) {
        Port port = ports.get(side);
        return port == null || closed && !committed || !plain(sample) ? 0 : port.room(sample);
    }

    boolean move(ForgeDirection from, ForgeDirection to, ItemStack sample, int amount) {
        if (closed) return false;
        // A failing item or slot hook must not leave the preceding moves available for settlement.
        closed = true;
        Port source = ports.get(from), target = ports.get(to);
        if (source == null || target == null
            || source == target
            || amount <= 0
            || !plain(sample)
            || !source.move(target, sample, amount)) return false;
        moves.add(new Transfer(from, to, sample, amount));
        closed = false;
        return true;
    }

    List<Transfer> transfers() {
        if (!committed) return Collections.emptyList();
        List<Transfer> result = new ArrayList<>(moves.size());
        for (Transfer move : moves) result.add(new Transfer(move.from, move.to, move.sample, move.amount));
        return result;
    }

    private boolean matches(boolean written) {
        for (Port port : ports.values()) if (!port.matches(written)) return false;
        return true;
    }

    boolean valid() {
        return (!closed || committed) && matches(committed);
    }

    boolean commit(BooleanSupplier allowed) {
        if (closed) return false;
        closed = true;
        if (moves.isEmpty() || allowed == null) return false;
        List<BusPlan> plans = new ArrayList<>();
        for (Port port : ports.values()) if (port.debit) plans.add(port.plan);
        for (Port port : ports.values()) if (!port.debit) plans.add(port.plan);
        committed = BusPlan.commitChecked(
            () -> allowed.getAsBoolean() && matches(false),
            () -> allowed.getAsBoolean() && matches(true),
            () -> true,
            plans.toArray(new BusPlan[0]));
        return committed;
    }
}
