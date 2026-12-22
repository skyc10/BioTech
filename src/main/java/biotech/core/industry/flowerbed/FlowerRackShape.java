package biotech.core.industry.flowerbed;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import biotech.core.structure.FlytrapShape;
import biotech.core.structure.FlytrapShape.Facing;

/** Positive X is east, positive Z south. The controller faces the operator on the southern edge. */
public final class FlowerRackShape {

    public enum Part {

        DESK('K'),
        LEFT('A'),
        RIGHT('B'),
        SAMPLE('S'),
        RECOVERY('O'),
        FRAME('F'),
        RIB('R'),
        GLASS('G'),
        LAMP('L'),
        AIR('.');

        private final char key;

        Part(char key) {
            this.key = key;
        }

        private static Part of(char key) {
            for (Part part : values()) if (part.key == key) return part;
            throw new IllegalArgumentException("Invalid rack material");
        }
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

    public static final class Guard {

        public final int x, z;

        private Guard(int x, int z) {
            this.x = x;
            this.z = z;
        }
    }

    private static final String[][] ROWS = { { "FAFBF", "SGRGO", "FRKRF" }, { "F...F", "R...R", "FGLGF" } };
    public static final List<Cell> CELLS = layout();
    public static final List<Guard> CONTROLLERS = possibleControllers();

    private FlowerRackShape() {}

    private static List<Cell> layout() {
        List<Cell> result = new ArrayList<>();
        for (int y = 0; y < ROWS.length; ++y) {
            for (int row = 0; row < ROWS[y].length; ++row) {
                String line = ROWS[y][row];
                for (int i = 0; i < line.length(); ++i)
                    result.add(new Cell(i - 2, y, row - 2, Part.of(line.charAt(i))));
            }
        }
        return Collections.unmodifiableList(result);
    }

    /**
     * A live T02 can still hold a cached bus while its surroundings are being rebuilt. Its GT port has no
     * crafting icon. Reject any controller position which could still refer to one of these four buses.
     */
    private static List<Guard> possibleControllers() {
        List<Guard> result = new ArrayList<>();
        for (Cell rack : CELLS) {
            boolean input = rack.part == Part.LEFT || rack.part == Part.RIGHT;
            if (!input && rack.part != Part.SAMPLE && rack.part != Part.RECOVERY) continue;
            for (Facing direction : Facing.values()) {
                for (FlytrapShape.Cell plant : FlytrapShape.cells(direction)) {
                    if (input ? plant.role == FlytrapShape.Role.INPUT || plant.role == FlytrapShape.Role.LEAF
                        : plant.role == FlytrapShape.Role.OUTPUT) {
                        result.add(new Guard(rack.x - plant.dx, rack.z - plant.dz));
                    }
                }
            }
        }
        return Collections.unmodifiableList(result);
    }

    public static boolean fits(int x, int y, int z, int height) {
        if (y < 0 || y >= height - 1) return false;
        int localX = x & 15, localZ = z & 15;
        for (Cell cell : CELLS) if (outside(localX + cell.x, localZ + cell.z)) return false;
        for (Guard guard : CONTROLLERS) if (outside(localX + guard.x, localZ + guard.z)) return false;
        return true;
    }

    private static boolean outside(int x, int z) {
        return x < 0 || x >= 16 || z < 0 || z >= 16;
    }
}
