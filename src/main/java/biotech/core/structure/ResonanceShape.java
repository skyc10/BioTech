package biotech.core.structure;

import java.util.function.Predicate;

/** Vertical offsets from the hub. A processor and its dedicated inlet always share a chunk. */
public enum ResonanceShape {

    PROCESSOR(2),
    BUD(1),
    HUB(0),
    ROOT(-1),
    INLET(-2);

    private static final ResonanceShape[] COLUMN = values();
    public final int dy;

    ResonanceShape(int dy) {
        this.dy = dy;
    }

    public static ResonanceShape firstMismatch(Predicate<ResonanceShape> matches) {
        for (ResonanceShape cell : COLUMN) {
            if (!matches.test(cell)) return cell;
        }
        return null;
    }
}
