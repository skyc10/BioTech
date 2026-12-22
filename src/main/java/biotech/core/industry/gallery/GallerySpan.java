package biotech.core.industry.gallery;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** South of an existing colony. The original five positions are not part of the new bill of materials. */
public final class GallerySpan {

    public enum Part {
        DESK,
        FRAME,
        RIB,
        GLASS,
        TRACE,
        BUS,
        LAMP,
        SHELL,
        INLET,
        OUTLET,
        BUFFER,
        MIXER,
        RECEIVER,
        COLONY,
        FEED,
        IN_BUS,
        OUT_BUS,
        RETURN,
        AISLE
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

    public static final List<Cell> BLOCKS;
    public static final List<Cell> AISLE;
    public static final List<Cell> COLONY = Collections.unmodifiableList(
        Arrays.asList(
            new Cell(0, 0, -2, Part.COLONY),
            new Cell(0, 0, -3, Part.FEED),
            new Cell(-1, 0, -2, Part.IN_BUS),
            new Cell(1, 0, -2, Part.OUT_BUS),
            new Cell(0, 0, -1, Part.RETURN)));

    static {
        List<Cell> blocks = new ArrayList<>();
        List<Cell> aisle = new ArrayList<>();
        // Each layer is viewed from above, west to east and north to south, building from the floor up.
        String[][] layers = { { "FBBBF", "FBBBF", "FIBOF" }, { "RSCSR", "G   G", "W   M" },
            { "RGTGR", "G   G", "L   H" }, { "RRLRR", "FGGGF", "RRTRR" } };
        for (int layer = 0; layer < layers.length; layer++) {
            for (int row = 0; row < layers[layer].length; row++) {
                String line = layers[layer][row];
                for (int col = 0; col < line.length(); col++) {
                    Cell cell = new Cell(col - 2, layer - 1, row, part(line.charAt(col)));
                    if (cell.part == Part.AISLE) aisle.add(cell);
                    else blocks.add(cell);
                }
            }
        }
        BLOCKS = Collections.unmodifiableList(blocks);
        AISLE = Collections.unmodifiableList(aisle);
    }

    private GallerySpan() {}

    /** Local coordinates include the old colony's northern feed, even though no fluid is drawn from it. */
    public static boolean fits(int x, int y, int z, int height) {
        return (x & 15) >= 2 && (x & 15) <= 13
            && (z & 15) >= 3
            && (z & 15) <= 13
            && height >= 4
            && y >= 1
            && y < Math.min(height, 256) - 2;
    }

    private static Part part(char key) {
        switch (key) {
            case 'F':
                return Part.FRAME;
            case 'B':
                return Part.BUS;
            case 'I':
                return Part.INLET;
            case 'O':
                return Part.OUTLET;
            case 'R':
                return Part.RIB;
            case 'S':
                return Part.SHELL;
            case 'C':
                return Part.DESK;
            case 'G':
                return Part.GLASS;
            case 'W':
                return Part.BUFFER;
            case 'M':
                return Part.MIXER;
            case 'T':
                return Part.TRACE;
            case 'L':
                return Part.LAMP;
            case 'H':
                return Part.RECEIVER;
            case ' ':
                return Part.AISLE;
            default:
                throw new IllegalArgumentException("Invalid gallery part");
        }
    }
}
