package biotech.core.industry.bamboo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import biotech.core.structure.BambooShape.Part;

/** Coordinates relative to the walkway desk. The two existing racks are never counted as bridge materials. */
public final class BambooSpan {

    public static final int WEST = -5, EAST = 6;
    public static final List<Cell> BLOCKS = blocks();
    public static final List<Cell> WALK = walk();

    private BambooSpan() {}

    public static final class Cell {

        public final int x, y, z;
        /** Null only for walking clearance. */
        public final Part part;

        private Cell(int x, int y, int z, Part part) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.part = part;
        }
    }

    /** The normal seven-block, southward and upward tiller arrangement inside each plot. */
    public static boolean fits(int x, int y, int z, int height) {
        int row = (z & 15) - 1;
        return (x & 15) == 15 && row >= 5 && row <= 8 && y >= 4 && y <= 246 && y + 8 < height;
    }

    public static Cell bench(boolean east, int place) {
        int row = BambooTillers.PITCH;
        return new Cell(east ? EAST : WEST, BambooTillers.rise(place, row, false) - 4, place % 2 * row - 1, Part.DESK);
    }

    private static List<Cell> blocks() {
        List<Cell> cells = new ArrayList<>();
        for (int x = WEST; x <= EAST; ++x) {
            cells.add(new Cell(x, -2, 0, Part.RIB));
            cells.add(new Cell(x, -1, 0, Part.FRAME));
            cells.add(new Cell(x, -1, 1, Part.GLASS));
            cells.add(new Cell(x, 0, 0, x == 0 ? Part.DESK : Part.RIB));
            cells.add(new Cell(x, 1, 0, Part.GLASS));
            cells.add(new Cell(x, 2, 0, Part.RIB));
            cells.add(new Cell(x, 2, 1, (x - WEST) % 3 == 1 ? Part.LAMP : Part.FRAME));
        }
        // Two brackets on top of each bench. The southern landing leaves the blast furnace vents open.
        for (int x : new int[] { WEST, EAST }) {
            cells.add(new Cell(x, -3, -1, Part.FRAME));
            cells.add(new Cell(x, -2, -1, Part.FRAME));
        }
        for (int x = -1; x <= 2; ++x) {
            cells.add(new Cell(x, -1, 2, Part.GLASS));
            cells.add(new Cell(x, -1, 3, Part.FRAME));
        }
        return Collections.unmodifiableList(cells);
    }

    private static List<Cell> walk() {
        List<Cell> air = new ArrayList<>();
        for (Cell block : BLOCKS) {
            if (block.y != -1 || block.z < 1) continue;
            air.add(new Cell(block.x, 0, block.z, null));
            air.add(new Cell(block.x, 1, block.z, null));
        }
        return Collections.unmodifiableList(air);
    }
}
