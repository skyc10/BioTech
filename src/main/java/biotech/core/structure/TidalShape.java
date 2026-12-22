package biotech.core.structure;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import biotech.core.structure.FlytrapShape.Facing;

/**
 * Coordinates relative to the registration backplane, one block south of R. A main installation is a
 * T05 with its north bus touching the relay of T03. A separate T04 has its own backplane and single cell.
 */
public final class TidalShape {

    /** A second pod sits one service aisle east of the first, in the unrotated south-facing plan. */
    public static final int BRANCH_OFFSET = 6;

    public enum Role {

        AIR('.'),
        FRAME('F'),
        GLASS('G'),
        CELL('C'),
        BUS('B'),
        RELAY('R'),
        INPUT('I'),
        OUTPUT('O'),
        BACKPLANE('P');

        public final char symbol;

        Role(char symbol) {
            this.symbol = symbol;
        }

        static Role of(char symbol) {
            for (Role role : values()) if (role.symbol == symbol) return role;
            throw new IllegalArgumentException("Invalid tidal symbol");
        }
    }

    public static final class Cell {

        public final int dx, dy, dz;
        public final Role role;

        private Cell(Facing facing, int x, int y, int z, Role role) {
            int dx = x, dz = z;
            for (int i = 0; i < facing.ordinal(); i++) {
                int next = -dz;
                dz = dx;
                dx = next;
            }
            this.dx = dx;
            this.dy = y;
            this.dz = dz;
            this.role = role;
        }
    }

    private static final String[][] PORT = { { "FFF", "FIF", "FFF" }, { "FOF", "GBG", "FRF" },
        { "FFF", "FFF", "FFF" } };
    private static final Map<Facing, List<TidalShape>> FORMS = new EnumMap<>(Facing.class);

    static {
        for (Facing facing : Facing.values()) {
            List<TidalShape> forms = new ArrayList<>();
            for (int sections = 0; sections <= 8; ++sections) forms.add(new TidalShape(facing, sections));
            FORMS.put(facing, forms);
        }
    }

    public final Facing facing;
    public final int sections;
    public final List<Cell> cells;
    /** The T03 port or T04 enclosure only, without the separate registration backplane. */
    public final List<Cell> port;
    /** A T05 at this height plus its lead to the existing backplane. It has no second controller or GT hatches. */
    public final List<Cell> branchCells;

    /** Zero sections designates the independent black-start box. */
    public static TidalShape of(Facing facing, int sections) {
        if (facing == null || sections < 0 || sections > 8) throw new IllegalArgumentException("Invalid tidal form");
        return FORMS.get(facing)
            .get(sections);
    }

    public boolean backup() {
        return sections == 0;
    }

    public Cell firstMismatch(Predicate<Cell> matches) {
        for (Cell cell : cells) if (!matches.test(cell)) return cell;
        return null;
    }

    private TidalShape(Facing facing, int sections) {
        this.facing = facing;
        this.sections = sections;
        List<Cell> cells = new ArrayList<>();
        cells.add(new Cell(facing, 0, 0, 0, Role.BACKPLANE));
        int portStart = cells.size();
        for (int y = 0; y < 3; y++) {
            for (int z = 0; z < 3; z++) {
                for (int x = 0; x < 3; x++) {
                    Role role = Role.of(PORT[y][z].charAt(x));
                    if (backup() && role == Role.BUS) role = Role.CELL;
                    cells.add(new Cell(facing, x - 1, y - 1, z - (backup() ? 3 : 8), role));
                }
            }
        }
        port = Collections.unmodifiableList(new ArrayList<>(cells.subList(portStart, cells.size())));
        List<Cell> branch = new ArrayList<>();
        if (!backup()) {
            for (int x = 1; x <= BRANCH_OFFSET; ++x) branch.add(new Cell(facing, x, 0, 0, Role.BUS));
            for (int y = 0; y <= 4 * sections; y++) {
                for (int z = 0; z < 5; z++) {
                    for (int x = 0; x < 5; x++) {
                        Role role = pod(x, y, z, sections);
                        cells.add(new Cell(facing, x - 2, y - 1, z - 5, role));
                        branch.add(new Cell(facing, x - 2 + BRANCH_OFFSET, y - 1, z - 5, role));
                    }
                }
            }
        }
        this.cells = Collections.unmodifiableList(cells);
        this.branchCells = Collections.unmodifiableList(branch);
    }

    private static Role pod(int x, int y, int z, int sections) {
        if (y == 0 || y == 4 * sections) return Role.FRAME;
        if (x == 2 && y == 1 && z == 0) return Role.BUS;
        if (x == 2 && y == 1 && z == 4) return Role.RELAY;
        boolean edgeX = x == 0 || x == 4, edgeZ = z == 0 || z == 4;
        if (edgeX || edgeZ) return y % 4 == 0 || (edgeX && edgeZ) ? Role.FRAME : Role.GLASS;
        return y % 4 == 1 ? Role.CELL : Role.AIR;
    }
}
