package biotech.platform.gtnh.construction;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.IntPredicate;

import net.minecraft.inventory.IInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

/** Detached image of physical input-bus slots. The circuit is never read, compacted or written. */
final class SiteStock {

    static final String FRAME = "biotech:flytrap_frame";
    static final String GLASS = "biotech:flytrap_glass";
    static final String STEM = "biotech:flytrap_stem";

    final Map<String, Long> stock;
    final long revision;
    private final Map<String, Item> catalog;
    private final IInventory bus;
    private final boolean[] physical;
    private final ItemStack[] before;
    private final BiPredicate<Integer, ItemStack> extract, insert;
    private final boolean limited;

    SiteStock(IInventory bus, Map<String, Item> catalog, IntPredicate slot, BiPredicate<Integer, ItemStack> extract,
        BiPredicate<Integer, ItemStack> insert, boolean limited) {
        this.bus = bus;
        this.catalog = catalog;
        this.extract = extract;
        this.insert = insert;
        this.limited = limited;
        before = new ItemStack[bus.getSizeInventory()];
        physical = new boolean[before.length];
        long digest = before.length;
        Map<String, Long> totals = new LinkedHashMap<>();
        for (String id : catalog.keySet()) totals.put(id, 0L);
        for (int i = 0; i < before.length; i++) {
            if (!slot.test(i)) continue;
            physical[i] = true;
            ItemStack stack = before[i] = copy(bus.getStackInSlot(i));
            digest = mix(digest, i);
            if (stack == null) continue;
            Item item = stack.getItem();
            if (item == null) {
                // A failed registry remap can leave a nonempty slot without an item delegate.
                revision = -1;
                stock = Collections.emptyMap();
                return;
            }
            String name = Item.itemRegistry.getNameForObject(item);
            digest = mix(digest, name == null ? System.identityHashCode(item) : name.hashCode());
            digest = mix(digest, stack.getItemDamage());
            digest = mix(digest, stack.stackSize);
            digest = mix(digest, stack.hasTagCompound() ? 1 : 0);
            if (stack.hasTagCompound()) digest = mix(
                digest,
                stack.getTagCompound()
                    .hashCode());
            for (Map.Entry<String, Item> type : catalog.entrySet()) {
                if (same(stack, type.getValue()) && extract.test(i, stack)) {
                    totals.merge(type.getKey(), (long) stack.stackSize, Math::addExact);
                    break;
                }
            }
        }
        revision = digest & Long.MAX_VALUE;
        stock = Collections.unmodifiableMap(totals);
    }

    // Only a stale-view hint. All physical slots are compared again immediately before writing.
    private static long mix(long hash, int value) {
        return (hash ^ Integer.toUnsignedLong(value)) * 1099511628211L;
    }

    private static ItemStack copy(ItemStack stack) {
        return stack == null ? null : stack.copy();
    }

    private static boolean same(ItemStack stack, Item item) {
        return stack != null && stack.getItem() == item
            && stack.getItemDamage() == 0
            && !stack.hasTagCompound()
            && stack.stackSize > 0
            && stack.stackSize <= stack.getMaxStackSize();
    }

    static boolean valid(Map<String, Long> items) {
        if (items == null || items.isEmpty() || items.size() > 3) return false;
        for (Map.Entry<String, Long> entry : items.entrySet()) {
            String id = entry.getKey();
            if ((!FRAME.equals(id) && !GLASS.equals(id) && !STEM.equals(id)) || entry.getValue() == null
                || entry.getValue() <= 0) return false;
        }
        return true;
    }

    private boolean matches(ItemStack[] expected) {
        if (before.length != bus.getSizeInventory()) return false;
        for (int i = 0; i < expected.length; i++) {
            if (physical[i] && !ItemStack.areItemStacksEqual(expected[i], bus.getStackInSlot(i))) return false;
        }
        return true;
    }

    private boolean move(ItemStack[] after, Item item, long count, boolean returning) {
        // Fill existing stacks first. In GT's limited mode at most one slot may hold a given item.
        boolean found = false;
        int limit = Math.min(bus.getInventoryStackLimit(), new ItemStack(item, 1, 0).getMaxStackSize());
        for (int pass = 0; pass <= (returning ? 1 : 0) && count > 0; pass++) {
            for (int i = 0; i < after.length && count > 0; i++) {
                if (!physical[i]) continue;
                ItemStack old = after[i];
                if (pass == 0 ? !same(old, item) : old != null || (limited && found)) continue;
                if (old != null) found = true;
                int held = old == null ? 0 : old.stackSize;
                int space = returning ? limit - held : held;
                int moving = (int) Math.min(count, space);
                if (moving <= 0) continue;
                if (returning ? !insert.test(i, new ItemStack(item, moving, 0)) : !extract.test(i, old)) continue;
                found = true;
                int next = held + (returning ? moving : -moving);
                after[i] = next == 0 ? null : new ItemStack(item, next, 0);
                count -= moving;
            }
        }
        return count == 0;
    }

    /** A rejection leaves every slot intact. Throw on uncertain rollback so the caller can freeze the receipt. */
    boolean transfer(Map<String, Long> items, boolean returning) {
        if (revision < 0 || !valid(items)) return false;
        ItemStack[] after = before.clone();
        for (Map.Entry<String, Long> entry : items.entrySet()) {
            Item item = catalog.get(entry.getKey());
            if (item == null || !move(after, item, entry.getValue(), returning)) return false;
        }
        if (!matches(before)) return false;
        boolean committed = false;
        int touched = 0;
        try {
            for (int i = 0; i < after.length; i++) {
                if (before[i] == after[i]) continue;
                touched = i + 1;
                bus.setInventorySlotContents(i, copy(after[i]));
            }
            bus.markDirty();
            committed = matches(after);
            return committed;
        } finally {
            if (!committed) {
                for (int i = touched - 1; i >= 0; i--) {
                    if (before[i] != after[i]) bus.setInventorySlotContents(i, copy(before[i]));
                }
                bus.markDirty();
                if (!matches(before)) throw new IllegalStateException("Unreconciled construction bus write");
            }
        }
    }
}
