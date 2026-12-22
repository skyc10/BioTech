package biotech.core.structure;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Horizontal offsets from the bench, with both machine fronts facing south. */
public enum LotusShape {

    FURNACE(-2, Front.SOUTH),
    HOT_BUS(-1, Front.EAST),
    BENCH(0, Front.ANY),
    COOLING_INLET(1, Front.WEST),
    FREEZER(2, Front.SOUTH),
    COLD_BUS(3, Front.SOUTH);

    public enum Front {
        ANY,
        SOUTH,
        EAST,
        WEST
    }

    public final Front front;

    public final int dx;

    LotusShape(int dx, Front front) {
        this.front = front;
        this.dx = dx;
    }

    /** Two original 3-wide structures. The centre column holds only the bench. */
    public static boolean contains(boolean hot, int dx, int dy, int dz) {
        if (dz < -2 || dz > 0) return false;
        return hot ? dx >= -3 && dx <= -1 && dy >= 0 && dy <= 3 : dx >= 1 && dx <= 3 && dy >= -1 && dy <= 1;
    }

    public enum SeatPart {
        HOT_SHELL,
        COLD_SHELL,
        FRAME,
        OUTPUT
    }

    public static final class Cell {

        public final int x, y, z;
        public final SeatPart part;

        private Cell(int x, int y, int z, SeatPart part) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.part = part;
        }
    }

    /** An optional seat below the original pair. It never replaces a block of either machine. */
    public static final List<Cell> SEAT;

    static {
        List<Cell> cells = new ArrayList<>();
        cells.add(new Cell(0, -1, 0, SeatPart.OUTPUT));
        for (int x = -3; x <= 3; ++x) {
            SeatPart shell = x < 0 ? SeatPart.HOT_SHELL : x > 0 ? SeatPart.COLD_SHELL : SeatPart.FRAME;
            for (int z = -2; z <= 0; ++z) cells.add(new Cell(x, -2, z, shell));
            for (int z = -1; z <= 0; ++z) cells.add(new Cell(x, -3, z, SeatPart.FRAME));
        }
        SEAT = Collections.unmodifiableList(cells);
    }
}
