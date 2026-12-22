package biotech.platform.gtnh.archipelago;

import static biotech.content.gtnh.archipelago.PearlRecipes.KIT;

import java.util.function.BooleanSupplier;
import java.util.function.IntToLongFunction;

import net.minecraft.item.ItemStack;

import biotech.core.industry.IndustryLedger.Result;
import biotech.platform.gtnh.platinum.BusPlan;

/** One server-thread edit, scoped to ordinary GT buses in one chunk. There is no second store of the goods. */
final class RefitTransfer {

    enum Status {
        RESERVE,
        WAITING,
        BLOCKED,
        KITS,
        BERTH,
        CHANGED,
        RELEASED,
        EXCHANGED
    }

    private RefitTransfer() {}

    static Status release(BusPlan supply, BusPlan output, ItemStack frame, IntToLongFunction room,
        BooleanSupplier allowed) {
        Result check = KIT.releaseBraces(supply.count(frame), output.count(frame));
        if (check == Result.OUTPUT_BLOCKED) return Status.WAITING;
        if (check != Result.OK) return Status.RESERVE;
        if (!supply.move(output, frame, Math.toIntExact(KIT.braces), room)) return Status.BLOCKED;
        return BusPlan.commit(allowed, supply, output) ? Status.RELEASED : Status.CHANGED;
    }

    /** The new kit needs an empty, insertable berth slot. Never overwrite the old one to evade a GT slot filter. */
    static Status exchange(BusPlan supply, BusPlan berth, BusPlan output, ItemStack fresh, ItemStack old,
        ItemStack frame, int seat, IntToLongFunction room, BooleanSupplier allowed) {
        if (!PearlPack.complete(fresh, frame) || !PearlPack.complete(old, frame)) return Status.KITS;
        if (seat < 0) return Status.BERTH;
        if (!berth.move(output, old, 1, room)) return Status.BLOCKED;
        if (!supply.move(berth, fresh, 1, i -> i == seat ? 1 : 0)) return Status.BERTH;
        // A failed reversal must retract the old kit first, then the new one, before refunding the west bus.
        return BusPlan.commit(allowed, supply, berth, output) ? Status.EXCHANGED : Status.CHANGED;
    }
}
