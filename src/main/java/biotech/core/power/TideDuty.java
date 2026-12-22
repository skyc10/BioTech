package biotech.core.power;

/** Shift policy for one physical selector and two commissioned pods. No new bank or power allowance. */
public final class TideDuty {

    public static final int RUN = 20;

    private TideDuty() {}

    /** A full dynamo, a rejected offer and a fractional remainder alone do not consume a turn. */
    public static int advance(int deliveries, long accepted) {
        if (deliveries < 0 || deliveries > RUN || accepted < 0) throw new IllegalArgumentException("Invalid shift");
        return accepted == 0 ? deliveries : Math.min(RUN, deliveries + 1);
    }

    public static boolean change(int deliveries, long selected, long other) {
        return other > 0 && (selected == 0 || deliveries >= RUN);
    }

    public static long floor(long capacity, int permille) {
        if (capacity < 0 || permille < 0 || permille > 1000) throw new IllegalArgumentException("Invalid reserve");
        return Conversion.output(capacity, permille, 999);
    }

    /** The grid requests wire EU, not source EU. Ignoring the positive carry may leave one extra EU in a pod. */
    public static long offer(long stored, long floor, int efficiency) {
        if (stored < 0 || floor < 0) throw new IllegalArgumentException("Invalid balance");
        return Conversion.output(Math.max(0, stored - floor), Conversion.efficiency(efficiency), 0);
    }
}
