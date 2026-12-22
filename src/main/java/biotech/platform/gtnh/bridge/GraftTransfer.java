package biotech.platform.gtnh.bridge;

import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.IntToLongFunction;

import net.minecraft.item.ItemStack;

import biotech.core.industry.bridge.GraftOrder;
import biotech.platform.gtnh.platinum.BusPlan;

/** Check the actual debit and receipt before committing the physical link's one-use tick. */
final class GraftTransfer {

    private GraftTransfer() {}

    static String send(BusPlan source, BusPlan target, ItemStack frame, long waiting, long setSize,
        IntToLongFunction room, BooleanSupplier before, BooleanSupplier connected, BooleanSupplier record) {
        GraftOrder order = GraftOrder.plan(source.count(frame), target.count(frame), waiting, setSize);
        String decision = order.status.name()
            .toLowerCase(Locale.ROOT);
        if (order.quantity == 0) return decision;
        if (!source.move(target, frame, order.quantity, room)) return "blocked";
        return BusPlan.commitChecked(before, connected, record, source, target) ? decision : "changed";
    }
}
