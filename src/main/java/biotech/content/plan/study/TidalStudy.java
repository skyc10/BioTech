package biotech.content.plan.study;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import biotech.core.structure.FlytrapShape.Facing;
import biotech.core.structure.StudyShape;
import biotech.core.structure.TidalShape;
import biotech.core.structure.TidalShape.Cell;
import biotech.core.structure.TidalShape.Role;

/** Project the production form onto the same R as the appearance card. Only this in-memory palette uses ordinals. */
public final class TidalStudy {

    private static final Map<String, TidalStudy> FORMS = new HashMap<>();
    private static final Role[] ROLES = Role.values();

    static {
        FORMS.put("T03", new TidalStudy(-1));
        FORMS.put("T04", new TidalStudy(0));
        for (int n = 1; n <= 8; n++) FORMS.put("T05-0" + n, new TidalStudy(n));
    }

    public static TidalStudy forCode(String code) {
        return FORMS.get(code);
    }

    /** -1 is the port common to all main pods. 0 is the independent starter. */
    public final int sections;
    public final StudyShape shape;
    private final int relayIndex;

    private TidalStudy(int sections) {
        this.sections = sections;
        TidalShape form = form(Facing.SOUTH);
        List<Cell> cells = new ArrayList<>(sections < 0 ? form.port : form.cells);
        // Include P (the origin) in world bounds even when checking just the 27 cells of a port.
        int x0 = 0, y0 = 0, z0 = 0, x1 = 0, y1 = 0, z1 = 0;
        Cell relay = null;
        for (Cell cell : cells) {
            x0 = Math.min(x0, cell.dx);
            y0 = Math.min(y0, cell.dy);
            z0 = Math.min(z0, cell.dz);
            x1 = Math.max(x1, cell.dx);
            y1 = Math.max(y1, cell.dy);
            z1 = Math.max(z1, cell.dz);
            if (cell.role == Role.RELAY && (sections <= 0 || !form.port.contains(cell))) {
                if (relay != null) throw new IllegalStateException("Ambiguous tidal anchor");
                relay = cell;
            }
        }
        if (relay == null || Role.AIR.ordinal() != 0) throw new IllegalStateException("Invalid tidal projection");
        relayIndex = form.cells.indexOf(relay);
        ByteArrayOutputStream[] rows = new ByteArrayOutputStream[y1 - y0 + 1];
        for (int y = 0; y < rows.length; y++) rows[y] = new ByteArrayOutputStream();
        cells.sort(
            Comparator.comparingInt((Cell c) -> c.dz)
                .thenComparingInt(c -> c.dx));
        for (Cell cell : cells) {
            ByteArrayOutputStream row = rows[cell.dy - y0];
            row.write(cell.dz - z0);
            row.write(cell.dx - x0);
            row.write(1);
            row.write(cell.role.ordinal());
        }
        byte[][] layers = new byte[rows.length][];
        for (int y = 0; y < rows.length; y++) layers[y] = rows[y].toByteArray();
        shape = new StudyShape(
            x1 - x0 + 1,
            z1 - z0 + 1,
            relay.dx - x0,
            relay.dy - y0,
            relay.dz - z0,
            ROLES.length - 1,
            layers);
    }

    private TidalShape form(Facing facing) {
        return TidalShape.of(facing, sections < 0 ? 1 : sections);
    }

    public Cell relay(Facing facing) {
        return form(facing).cells.get(relayIndex);
    }

    public Role role(int slot) {
        return ROLES[slot];
    }
}
