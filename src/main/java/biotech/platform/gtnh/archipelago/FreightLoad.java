package biotech.platform.gtnh.archipelago;

import java.util.function.BooleanSupplier;
import java.util.function.IntPredicate;
import java.util.function.ToIntBiFunction;

import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;

import biotech.core.industry.archipelago.FreightWindow;
import biotech.platform.gtnh.platinum.BusPlan;

/** The manifest only selects real pieces still in the supply bus. It is never a redeemable inventory. */
final class FreightLoad {

    enum Status {
        SENT,
        STALE,
        FULL,
        CHANGED
    }

    final FreightWindow window;
    private final ItemStack[] manifest;
    private boolean closed;

    private FreightLoad(FreightWindow window, ItemStack[] manifest) {
        this.window = window;
        this.manifest = manifest;
    }

    static FreightLoad select(FreightWindow window, IInventory supply, IntPredicate readable, ItemStack frame) {
        ItemStack[] parts = new ItemStack[window.kits];
        int n = 0;
        for (int i = 0; i < supply.getSizeInventory(); i++) {
            ItemStack piece = supply.getStackInSlot(i);
            if (piece == null) continue;
            if (!readable.test(i) || !PearlPack.complete(piece, frame)) return null;
            parts[n++] = piece.copy();
            if (n == parts.length) return new FreightLoad(window, parts);
        }
        return null;
    }

    /** Ignore GT's slot sorting but keep exact NBT and multiplicity. A kit always occupies a full seat. */
    Status deliver(long now, BusPlan supply, BusPlan receiver, ToIntBiFunction<Integer, ItemStack> room,
        BooleanSupplier connected) {
        if (closed || window.remaining(now) != 0) return Status.STALE;
        for (ItemStack kit : manifest) {
            if (supply.count(kit) < 1) return Status.STALE;
            if (!supply.move(receiver, kit, 1, i -> Math.min(1, room.applyAsInt(i, kit)))) return Status.FULL;
        }
        try {
            boolean sent = BusPlan.commitChecked(connected, connected, () -> {
                closed = true;
                return true;
            }, supply, receiver);
            return sent ? Status.SENT : Status.CHANGED;
        } catch (RuntimeException | LinkageError uncertain) {
            closed = true;
            throw uncertain;
        }
    }
}
