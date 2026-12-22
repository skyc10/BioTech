package biotech.platform.gtnh.swarm;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.function.ToIntBiFunction;

import net.minecraft.item.ItemStack;

import biotech.platform.gtnh.platinum.BusPlan;

/** One server interaction. One common bus or three independent buses must receive the entire booked kit count. */
final class SwarmDelivery {

    static final class Outlet {

        private final BusPlan slots;
        private final ToIntBiFunction<Integer, ItemStack> limit;
        private final BooleanSupplier connected;

        Outlet(BusPlan slots, ToIntBiFunction<Integer, ItemStack> limit, BooleanSupplier connected) {
            this.slots = slots;
            this.limit = limit;
            this.connected = connected;
        }

        boolean receive(BusPlan from, ItemStack stack) {
            return from.move(slots, stack, stack.stackSize, i -> limit.applyAsInt(i, stack));
        }
    }

    private final boolean split;
    private final Outlet plates, rods, trim;
    private final BooleanSupplier requiredGap;
    private String failure;

    SwarmDelivery(Outlet south) {
        split = false;
        plates = rods = trim = south;
        requiredGap = null;
    }

    /** Choose by physical layout alone. A disabled, locked or full north port must never redirect goods below. */
    SwarmDelivery(Outlet west, Outlet south, BooleanSupplier northClear, Supplier<Outlet> north,
        Supplier<Outlet> below) {
        split = true;
        plates = west;
        rods = south;
        requiredGap = northClear.getAsBoolean() ? northClear : null;
        trim = requiredGap == null ? north.get() : below.get();
    }

    String receipt() {
        if (!split) return "delivered";
        return requiredGap == null ? "split.delivered" : "split.delivered_below";
    }

    private String dustIssue() {
        return requiredGap == null ? "split.north" : "split.below";
    }

    static String shortage(BusPlan left, BusPlan right, ItemStack plate, ItemStack rod, ItemStack dust) {
        if (left.count(plate) < plate.stackSize) return "split.plate";
        if (right.count(rod) < rod.stackSize) return "split.rod";
        if (right.count(dust) < dust.stackSize) return "split.trim";
        return null;
    }

    private boolean open(Outlet outlet, String side) {
        if (outlet != null && outlet.connected.getAsBoolean()) return true;
        failure = side;
        return false;
    }

    private boolean open() {
        if (!split) return open(rods, "blocked");
        if (!open(plates, "split.west") || !open(rods, "split.south") || !open(trim, dustIssue())) return false;
        if (requiredGap == null || requiredGap.getAsBoolean()) return true;
        failure = "split.north";
        return false;
    }

    /** Stage all three moves, revalidate the same outlets after writing, then debit once for the live reservation. */
    String transfer(BusPlan left, BusPlan right, ItemStack plate, ItemStack rod, ItemStack dust,
        BooleanSupplier connected, BooleanSupplier settle) {
        if (!open()) return failure;
        if (!plates.receive(left, plate)) return split ? "split.west" : "blocked";
        if (!rods.receive(right, rod)) return split ? "split.south" : "blocked";
        if (!trim.receive(right, dust)) return split ? dustIssue() : "blocked";
        BusPlan[] plans = split ? new BusPlan[] { left, right, plates.slots, rods.slots, trim.slots }
            : new BusPlan[] { left, right, rods.slots };
        BooleanSupplier ready = () -> connected.getAsBoolean() && open();
        if (BusPlan.commitChecked(ready, ready, settle, plans)) return null;
        return failure == null ? "failed" : failure;
    }
}
