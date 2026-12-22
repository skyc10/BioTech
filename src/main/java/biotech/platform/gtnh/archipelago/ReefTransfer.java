package biotech.platform.gtnh.archipelago;

import static biotech.content.gtnh.archipelago.ReefRecipes.RODS;

import java.util.function.BooleanSupplier;
import java.util.function.IntToLongFunction;

import net.minecraft.item.ItemStack;

import biotech.core.industry.archipelago.ReefSplit;
import biotech.platform.gtnh.platinum.BusPlan;

/** Stage both receipts before touching the source. Never credit a frame here or duplicate work into a queue. */
final class ReefTransfer {

    private ReefTransfer() {}

    static String dispatch(BusPlan stock, BusPlan west, BusPlan east, ItemStack rod, ReefSplit split,
        IntToLongFunction westRoom, IntToLongFunction eastRoom, BooleanSupplier ready, BooleanSupplier connected,
        BooleanSupplier received) {
        if (!ReefSplit.supplied(stock.count(rod), RODS)) return "reserve";
        if (!stock.move(west, rod, split.west * RODS, westRoom) || !stock.move(east, rod, split.east * RODS, eastRoom))
            return "blocked";
        return BusPlan.commitChecked(ready, connected, received, stock, west, east) ? "sent" : "changed";
    }
}
