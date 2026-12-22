package biotech.content.plan;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import biotech.core.construction.BuildPlan.Step;
import biotech.core.structure.FlytrapShape;
import biotech.core.structure.FlytrapShape.Cell;
import biotech.core.structure.FlytrapShape.Facing;
import biotech.core.structure.FlytrapShape.Role;

/** Actual structural coordinates only. Nothing here is sourced from a decorative study or a projection card. */
public final class FlytrapDrawing {

    public static final String FRAME = "biotech:flytrap_frame";
    public static final String GLASS = "biotech:flytrap_glass";
    public static final String STEM = "biotech:flytrap_stem";
    public static final long STEP_EU = 32;
    public static final int VERSION = 1;

    public enum Type {

        CROWN("biotech:flytrap_crown"),
        SHELL("biotech:flytrap_shell"),
        CHILD("biotech:flytrap_child");

        public final String key;

        Type(String key) {
            this.key = key;
        }

        public static Type of(String key) {
            for (Type type : values()) if (type.key.equals(key)) return type;
            throw new IllegalArgumentException("Unknown drawing");
        }
    }

    // The sample is two independent halves of the real crown. Coordinates are relative to its centre.
    private static final int[][] SAMPLE = { { -2, 3, -2 }, { 2, 3, -2 }, { 0, 4, -2 }, { -2, 4, 0 }, { 0, 4, -1 },
        { -1, 4, 0 }, { -2, 3, 2 }, { 2, 3, 2 }, { 0, 4, 2 }, { 2, 4, 0 }, { 0, 4, 1 }, { 1, 4, 0 } };

    public final Type type;
    public final Facing facing;
    public final int kx, y, kz, centerX, centerZ;
    public final List<Step> steps;

    public FlytrapDrawing(Type type, Facing facing, int centerX, int y, int centerZ) {
        this.type = type;
        this.centerX = centerX;
        this.centerZ = centerZ;
        this.facing = facing;
        this.y = y;
        int dx = facing == Facing.WEST ? -1 : facing == Facing.EAST ? 1 : 0;
        int dz = facing == Facing.NORTH ? -1 : facing == Facing.SOUTH ? 1 : 0;
        kx = Math.addExact(centerX, dx * 2);
        kz = Math.addExact(centerZ, dz * 2);
        List<Cell> cells = FlytrapShape.cells(facing);
        Set<Cell> selected = new HashSet<>();
        List<Step> ordered = new ArrayList<>();
        for (int[] pos : SAMPLE) {
            // FlytrapShape stores every rotation in the same layer / row / column order.
            Cell cell = cells.get(pos[1] * 25 + (pos[2] + 2) * 5 + pos[0] + 2);
            if (!selected.add(cell) || (ordered.size() % 6 < 4 ? Role.FRAME : Role.GLASS) != cell.role) {
                throw new IllegalStateException("Crown no longer agrees with production structure");
            }
            append(ordered, cell);
        }
        if (type != Type.CROWN) {
            for (Cell cell : cells) {
                if (!selected.contains(cell) && material(cell.role) != null) append(ordered, cell);
            }
            if (ordered.size() != 47) throw new IllegalStateException("Review changed production bill of materials");
        }
        steps = Collections.unmodifiableList(ordered);
    }

    /** A child starts on a wholly vacant site. Once confirmed, its owner may fit the controller and five ports. */
    public boolean requiresAir(Role role, boolean preview) {
        return type != Type.CROWN && (role == Role.AIR || preview && type == Type.CHILD);
    }

    /** Entire machines reserve the air and hand-fitted ports too. An isolated sample reserves only its 12 cells. */
    public boolean overlaps(FlytrapDrawing other) {
        if (type != Type.CROWN && other.type == Type.CROWN) return other.overlaps(this);
        if (type != Type.CROWN)
            return Math.abs((long) centerX - other.centerX) <= 4 && Math.abs((long) centerZ - other.centerZ) <= 4
                && Math.abs((long) y - other.y) <= 4;
        for (Step step : steps) {
            if (other.type != Type.CROWN) {
                if (Math.abs((long) step.x - other.centerX) <= 2 && Math.abs((long) step.z - other.centerZ) <= 2
                    && step.y >= other.y
                    && step.y <= (long) other.y + 4) return true;
            } else {
                for (Step b : other.steps) if (step.x == b.x && step.y == b.y && step.z == b.z) return true;
            }
        }
        return false;
    }

    private void append(List<Step> ordered, Cell cell) {
        ordered.add(
            new Step(
                Math.addExact(kx, cell.dx),
                Math.addExact(y, cell.dy),
                Math.addExact(kz, cell.dz),
                1 + ordered.size() / 6,
                material(cell.role)));
    }

    public static String material(Role role) {
        switch (role) {
            case FRAME:
                return FRAME;
            case GLASS:
                return GLASS;
            case STEM:
                return STEM;
            default:
                return null;
        }
    }
}
