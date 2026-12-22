package biotech.core.industry.water;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** West is negative X. Existing cutters two blocks north are optional and never counted as new materials. */
public final class WaterLayout {

    public enum Part {
        POOL,
        KIDNEY,
        SOURCE,
        BUFFER
    }

    public static final int PITCH = 2;
    public static final int CUTTER_Z = -2;
    public static final List<Cell> POOL = row(false);
    public static final List<Cell> KIDNEY = row(true);

    private WaterLayout() {}

    public static final class Cell {

        public final int x, y = 0, z = 0;
        public final Part part;

        private Cell(int x, Part part) {
            this.x = x;
            this.part = part;
        }
    }

    private static List<Cell> row(boolean paired) {
        List<Cell> cells = new ArrayList<>();
        if (paired) {
            pool(cells, -PITCH);
            cells.add(new Cell(0, Part.KIDNEY));
            pool(cells, PITCH);
        } else pool(cells, 0);
        return Collections.unmodifiableList(cells);
    }

    private static void pool(List<Cell> cells, int x) {
        cells.add(new Cell(x - 1, Part.SOURCE));
        cells.add(new Cell(x, Part.POOL));
        cells.add(new Cell(x + 1, Part.BUFFER));
    }
}
