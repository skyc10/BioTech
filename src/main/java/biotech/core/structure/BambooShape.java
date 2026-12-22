package biotech.core.structure;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** North is negative Z. The existing furnace behind the desk does not count towards either new structure. */
public final class BambooShape {

    public enum Part {
        DESK,
        BULK,
        CRYSTAL,
        DOPANT,
        RODS,
        FRAME,
        RIB,
        GLASS,
        LAMP,
        CUTTER
    }

    public static final class Cell {

        public final int x, y, z;
        public final Part part;

        private Cell(int x, int y, int z, Part part) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.part = part;
        }
    }

    public static final List<Cell> DESK = row();
    public static final List<Cell> STALK = tower(false);
    public static final List<Cell> SLICER = tower(true);

    private BambooShape() {}

    private static List<Cell> row() {
        List<Cell> row = new ArrayList<>();
        row.add(new Cell(-2, 0, 0, Part.BULK));
        row.add(new Cell(-1, 0, 0, Part.CRYSTAL));
        row.add(new Cell(0, 0, 0, Part.DESK));
        row.add(new Cell(1, 0, 0, Part.DOPANT));
        row.add(new Cell(2, 0, 0, Part.RODS));
        return Collections.unmodifiableList(row);
    }

    /** The western rack has open sides. The eastern cutter has a hollow shaft and an exposed underside. */
    private static List<Cell> tower(boolean cutting) {
        List<Cell> cells = new ArrayList<>();
        int cx = cutting ? 4 : -4;
        int top = cutting ? 5 : 3;
        for (int y = 0; y <= top; y++) {
            for (int z = -2; z <= 0; z++) {
                for (int x = -1; x <= 1; x++) {
                    Part part;
                    if (cutting && x == 0 && z == 0 && y == 0) part = Part.CUTTER;
                    else if (x != 0 && z != -1) part = y == 0 || y == top ? Part.FRAME : Part.RIB;
                    else if (x == 0 && z == -1) {
                        if (cutting || y != top) continue;
                        part = Part.LAMP;
                    } else if (y == 0 || y == top) part = Part.FRAME;
                    else if (!cutting && z != -2) continue;
                    else part = Part.GLASS;
                    cells.add(new Cell(cx + x, y, z, part));
                }
            }
        }
        return Collections.unmodifiableList(cells);
    }
}
