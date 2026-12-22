package biotech.core.industry.bridge;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/** Server-thread guard keyed by physical link, independent of the person pressing the button. */
public final class GraftWindow<K> {

    private final Set<K> used = new HashSet<>();
    private long tick;

    public boolean available(long now, K link) {
        return now != tick || !used.contains(link);
    }

    /** Only record a completed transfer, after both inventories have been read back. */
    public boolean record(long now, K link) {
        Objects.requireNonNull(link);
        if (now != tick) {
            used.clear();
            tick = now;
        }
        return used.add(link);
    }
}
