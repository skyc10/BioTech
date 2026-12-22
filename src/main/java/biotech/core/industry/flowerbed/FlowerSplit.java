package biotech.core.industry.flowerbed;

/** A physical handoff of previously delivered goods. Counts originate exclusively in the two independent inlets. */
public final class FlowerSplit {

    public static final int LIMIT = 64;
    public final int left, right, samples, recovery;

    public FlowerSplit(long first, long second) {
        if (first < 0 || second < 0) throw new IllegalArgumentException("Negative delivered stock");
        left = (int) Math.min(first, LIMIT);
        right = (int) Math.min(second, LIMIT);
        samples = (left > 0 ? 1 : 0) + (right > 0 ? 1 : 0);
        recovery = left + right - samples;
    }
}
