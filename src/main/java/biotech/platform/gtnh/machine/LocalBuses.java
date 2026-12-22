package biotech.platform.gtnh.machine;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;

/** Single-threaded transfers between ordinary local GT buses. All edits are planned before the first write. */
final class LocalBuses {

    private LocalBuses() {}

    static int count(MTEHatchInputBus bus, ItemStack sample) {
        return extract(bus, sample, Integer.MAX_VALUE, null);
    }

    static boolean consume(MTEHatchInputBus input, ItemStack material, int units, MTEHatchInputBus leaves,
        ItemStack additive, int additives) {
        if (input == leaves || units <= 0 || additives < 0) return false;
        List<Edit> edits = new ArrayList<>();
        if (extract(input, material, units, edits) != units) return false;
        if (additives > 0 && extract(leaves, additive, additives, edits) != additives) return false;
        return apply(edits, () -> true);
    }

    private static int extract(MTEHatchInputBus bus, ItemStack sample, int count, List<Edit> edits) {
        if (sample == null || sample.getItem() == null) return 0;
        BooleanSupplier attached = edits == null ? null : attachment(bus);
        int remaining = count;
        for (int i = 0; i < bus.getSizeInventory() && remaining > 0; i++) {
            if (!bus.isValidSlot(i)) continue; // Exclude the virtual circuit.
            ItemStack stack = bus.getStackInSlot(i);
            if (stack == null || stack.stackSize <= 0 || !matches(sample, stack)) continue;
            int taken = Math.min(remaining, stack.stackSize);
            if (edits != null) edits.add(new Edit(bus, i, stack, stack, stack.stackSize - taken, attached));
            remaining -= taken;
        }
        return count - remaining;
    }

    static int insert(MTEHatchOutputBus bus, ItemStack sample, int count, boolean simulate) {
        if (sample == null || sample.getItem() == null || count <= 0) return 0;
        if (!accepts(bus, sample)) return 0;

        List<Edit> edits = simulate ? null : new ArrayList<>();
        BooleanSupplier attached = simulate ? null : attachment(bus);
        int remaining = count;
        for (int i = 0; i < bus.getSizeInventory() && remaining > 0; i++) {
            if (!bus.isValidSlot(i)) continue;
            int limit = bus.getStackSizeLimit(i, sample);
            ItemStack stack = bus.getStackInSlot(i);
            if (stack != null && (stack.stackSize <= 0 || !matches(sample, stack))) continue;
            int stored = stack == null ? 0 : stack.stackSize;
            if (limit <= stored) continue;
            int added = Math.min(remaining, limit - stored);
            if (!simulate) edits.add(new Edit(bus, i, stack, sample, stored + added, attached));
            remaining -= added;
        }
        if (!simulate && !apply(edits, () -> accepts(bus, sample))) return 0;
        return count - remaining;
    }

    private static boolean accepts(MTEHatchOutputBus bus, ItemStack sample) {
        ItemStack lock = bus.getLockedItem();
        return lock == null || matches(sample, lock);
    }

    // FlytrapStructure already validated the team. A slot callback must not retarget this edit to another owner.
    private static BooleanSupplier attachment(MTEHatch bus) {
        IGregTechTileEntity tile = bus.getBaseMetaTileEntity();
        UUID owner = tile == null ? null : tile.getOwnerUuid();
        return () -> owner != null && tile == bus.getBaseMetaTileEntity()
            && bus.isValid()
            && owner.equals(tile.getOwnerUuid())
            && HatchAccess.available(tile)
            && bus.getMachineCraftingIcon() == null;
    }

    // Compare stored metadata directly. GT accepts wildcard damage and Forge's getItemDamage() can normalize it.
    private static boolean matches(ItemStack sample, ItemStack stack) {
        return sample.isItemEqual(stack) && ItemStack.areItemStackTagsEqual(sample, stack);
    }

    /** Return false only for a clean refusal. Any uncertain transfer must reach the controller's freeze path. */
    static boolean apply(List<Edit> edits, BooleanSupplier allowed) {
        for (Edit edit : edits) if (!edit.matches(edit.before)) return false;
        int attempted = 0, confirmed = 0;
        RuntimeException failure = null;
        try {
            for (Edit edit : edits) {
                if (!allowed.getAsBoolean() || !edit.matches(edit.before)) break;
                attempted++; // A setter can store the item and then throw in an inventory callback.
                // The MTE marks the inventory dirty. The base tile setter would also unify ore-dictionary items.
                edit.write(edit.after);
                if (!edit.matches(edit.after)) break;
                confirmed++;
            }
            if (confirmed == edits.size() && allowed.getAsBoolean()) {
                for (Edit edit : edits) {
                    if (!edit.matches(edit.after)) throw edit.uncertain();
                }
                return true;
            }
        } catch (RuntimeException error) {
            failure = error;
        }

        for (int i = attempted - 1; i >= 0; i--) {
            Edit edit = edits.get(i);
            try {
                // Never restore over a different stack or a replacement hatch. A silently ignored write needs no undo.
                if (edit.matches(edit.after)) edit.write(edit.before);
                else if (i < confirmed || !edit.matches(edit.before)) throw edit.uncertain();
            } catch (RuntimeException error) {
                failure = combine(failure, error);
            }
        }
        // A later restore can disturb an earlier one. Check the entire attempted prefix after the last callback.
        for (int i = 0; i < attempted; i++) {
            Edit edit = edits.get(i);
            try {
                if (!edit.matches(edit.before)) throw edit.uncertain();
            } catch (RuntimeException error) {
                failure = combine(failure, error);
            }
        }
        if (failure != null) throw failure;
        return false;
    }

    private static RuntimeException combine(RuntimeException first, RuntimeException next) {
        if (first == null) return next;
        if (first != next) first.addSuppressed(next);
        return first;
    }

    static final class Edit {

        private final IInventory bus;
        private final int slot;
        private final ItemStack before;
        private final ItemStack after;
        private final BooleanSupplier attached;

        Edit(IInventory bus, int slot, ItemStack original, ItemStack sample, int size, BooleanSupplier attached) {
            this.bus = bus;
            this.slot = slot;
            this.attached = attached;
            before = ItemStack.copyItemStack(original);
            after = size == 0 ? null : sample.copy();
            if (after != null) after.stackSize = size;
        }

        private boolean matches(ItemStack expected) {
            return attached.getAsBoolean() && ItemStack.areItemStacksEqual(expected, bus.getStackInSlot(slot));
        }

        private void write(ItemStack value) {
            // GT inventories can retain or mutate the supplied reference. Both verification images must stay detached.
            bus.setInventorySlotContents(slot, ItemStack.copyItemStack(value));
        }

        private IllegalStateException uncertain() {
            return new IllegalStateException(
                "Unreconciled flytrap " + bus.getClass()
                    .getSimpleName() + " slot " + slot);
        }
    }
}
