package biotech.core.structure;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

/** The prototype's complete volume. Layers run bottom to top, rows north to south, columns west to east. */
public final class FlytrapShape {

    private static final String[] STALK = { "F...F", ".....", "..S..", ".....", "F...F" };
    private static final String[][] LAYERS = { { "FFIFF", "FFFFF", "EFSFM", "FFFFF", "FOKLF" }, STALK, STALK, STALK,
        { "..F..", ".GGG.", "FGGGF", ".GGG.", "..F.." } };
    private static final Map<Facing, List<Cell>> ROTATIONS = new EnumMap<>(Facing.class);

    static {
        for (Facing front : Facing.values()) {
            List<Cell> cells = new ArrayList<>();
            for (int y = 0; y < LAYERS.length; y++) {
                for (int z = 0; z < LAYERS[y].length; z++) {
                    String row = LAYERS[y][z];
                    for (int x = 0; x < row.length(); x++) {
                        cells.add(new Cell(front, x - 2, y, z - 4, Role.fromSymbol(row.charAt(x))));
                    }
                }
            }
            ROTATIONS.put(front, Collections.unmodifiableList(cells));
        }
    }

    private FlytrapShape() {}

    public static List<Cell> cells(Facing front) {
        return ROTATIONS.get(Objects.requireNonNull(front, "front"));
    }

    /** One row of the south-facing construction guide, with zero-based height and row from the north edge. */
    public static String row(int y, int z) {
        return LAYERS[y][z];
    }

    public static int count(Role role) {
        int count = 0;
        for (Cell cell : cells(Facing.SOUTH)) {
            if (cell.role == role) count++;
        }
        return count;
    }

    /** Returns the first unmet requirement, including obstructed air, or null if every position matches. */
    public static Cell firstMismatch(Facing front, Predicate<Cell> matches) {
        for (Cell cell : cells(front)) {
            if (!matches.test(cell)) return cell;
        }
        return null;
    }

    public enum Facing {

        SOUTH(0, 1),
        WEST(-1, 0),
        NORTH(0, -1),
        EAST(1, 0);

        private final int x;
        private final int z;

        Facing(int x, int z) {
            this.x = x;
            this.z = z;
        }
    }

    public enum Role {

        AIR('.'),
        FRAME('F'),
        GLASS('G'),
        STEM('S'),
        INPUT('I'),
        OUTPUT('O'),
        ENERGY('E'),
        MAINTENANCE('M'),
        LEAF('L'),
        CONTROLLER('K');

        public final char symbol;

        Role(char symbol) {
            this.symbol = symbol;
        }

        private static Role fromSymbol(char symbol) {
            for (Role role : values()) {
                if (role.symbol == symbol) return role;
            }
            throw new IllegalArgumentException("Unknown shape symbol " + symbol);
        }
    }

    /** Signed offsets relative to the controller, whose south-facing blueprint position is (2, 0, 4). */
    public static final class Cell {

        public final int dx;
        public final int dy;
        public final int dz;
        public final Role role;

        private Cell(Facing front, int x, int y, int z, Role role) {
            // The local east and south axes rotate together, preserving handedness.
            this.dx = x * front.z + z * front.x;
            this.dy = y;
            this.dz = z * front.z - x * front.x;
            this.role = role;
        }
    }
}
