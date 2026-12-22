package biotech.platform.gtnh.water;

import java.util.function.BiPredicate;

import biotech.core.industry.water.WaterLayout;
import biotech.core.industry.water.WaterLayout.Part;
import biotech.core.industry.water.WaterPlan;
import biotech.core.industry.water.WaterPlan.Pool;
import biotech.core.industry.water.WaterTransfer;
import biotech.platform.gtnh.machine.AttendedJob.Step;

/** One ordinary empty-hand top-up. A watch has no address for a cutter and no adjustable target. */
final class WaterWatch {

    private WaterWatch() {}

    interface Port extends WaterTransfer.Lane {

        Pool inventory();

        boolean stage(int amount);
    }

    /** Two paired controls four blocks apart also share a complete pool, even when it is empty. */
    static boolean overlaps(boolean paired, BiPredicate<Integer, Part> claimed) {
        int pitch = WaterLayout.PITCH;
        if (!paired) return claimed.test(-pitch, Part.KIDNEY) || claimed.test(pitch, Part.KIDNEY);
        return claimed.test(-pitch, Part.POOL) || claimed.test(pitch, Part.POOL)
            || claimed.test(-2 * pitch, Part.KIDNEY)
            || claimed.test(2 * pitch, Part.KIDNEY);
    }

    static Step store(Port... ports) {
        if (ports.length == 1) {
            Pool pool = ports[0].inventory();
            if (pool == null) return Step.STOP;
            int amount = pool.store();
            if (amount == 0) return Step.WAIT;
            return ports[0].stage(amount) && WaterTransfer.commit(ports[0]) ? Step.SENT : Step.STOP;
        }
        if (ports.length != 2 || ports[0] == ports[1]) return Step.STOP;
        Pool west = ports[0].inventory(), east = ports[1].inventory();
        if (west == null || east == null) return Step.STOP;
        if (west.cuts() >= WaterPlan.DEFAULT_TARGET && east.cuts() >= WaterPlan.DEFAULT_TARGET) return Step.DONE;
        int[] amounts = WaterPlan.balance(WaterPlan.DEFAULT_TARGET, west, east);
        if (amounts[0] == 0 && amounts[1] == 0) return Step.WAIT;
        for (int i = 0; i < ports.length; i++) {
            if (amounts[i] > 0 && !ports[i].stage(amounts[i])) return Step.STOP;
        }
        // A planned pair commits together. Never shrink or reassign a failed simulation.
        if (amounts[0] == 0) return WaterTransfer.commit(ports[1]) ? Step.SENT : Step.STOP;
        if (amounts[1] == 0) return WaterTransfer.commit(ports[0]) ? Step.SENT : Step.STOP;
        return WaterTransfer.commit(ports) ? Step.SENT : Step.STOP;
    }
}
