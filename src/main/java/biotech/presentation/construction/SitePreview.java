package biotech.presentation.construction;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** Immutable, server-approved captions and a north-up footprint. A local page choice never enters the order API. */
public final class SitePreview {

    public static final int ROWS = 11;
    public static final int RADIUS = 7;
    public static final int SIZE = 2 * RADIUS + 1;

    public static final class Line {

        public final String key;
        public final List<String> args;

        public Line(String key, Object... values) {
            this.key = Objects.requireNonNull(key);
            List<String> parts = new ArrayList<>();
            for (Object value : values) parts.add(
                Objects.requireNonNull(value)
                    .toString());
            args = Collections.unmodifiableList(parts);
        }
    }

    public final List<Line> now, next, keep;
    private final String map;

    public SitePreview(List<Line> now, List<Line> next, List<Line> keep, String map) {
        this.now = freeze(now);
        this.next = freeze(next);
        this.keep = freeze(keep);
        if (!map.isEmpty() && map.length() != SIZE * SIZE) throw new IllegalArgumentException("Invalid site footprint");
        this.map = map;
    }

    /** Decode into immutable lists too. No mutable JSON lists escape through the public snapshot. */
    public SitePreview copy() {
        return new SitePreview(now, next, keep, map);
    }

    private static List<Line> freeze(List<Line> source) {
        if (source.size() > ROWS) throw new IllegalArgumentException("Too many site lines");
        List<Line> copy = new ArrayList<>(source.size());
        for (Line line : source) copy.add(new Line(line.key, line.args.toArray()));
        return Collections.unmodifiableList(copy);
    }

    public char symbol(int east, int south) {
        if (map.isEmpty() || east < -RADIUS || south < -RADIUS || east > RADIUS || south > RADIUS) return ' ';
        return map.charAt((south + RADIUS) * SIZE + east + RADIUS);
    }
}
