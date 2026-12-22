package biotech.core.structure;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import biotech.core.structure.FlytrapShape.Facing;
import biotech.core.structure.TidalShape.Cell;
import biotech.core.structure.TidalShape.Role;

public final class TidalShapeTest {

    private TidalShapeTest() {}

    public static void main(String[] args) {
        for (int sections = 0; sections <= 8; ++sections) {
            TidalShape previous = TidalShape.of(Facing.EAST, sections);
            for (Facing facing : Facing.values()) {
                TidalShape shape = TidalShape.of(facing, sections);
                check(shape.cells.size() == (shape.backup() ? 28 : 53 + sections * 100));
                Set<String> occupied = new HashSet<>();
                Map<Role, Integer> counts = new EnumMap<>(Role.class);
                for (int index = 0; index < shape.cells.size(); ++index) {
                    Cell cell = shape.cells.get(index);
                    Cell before = previous.cells.get(index);
                    check(occupied.add(cell.dx + "," + cell.dy + "," + cell.dz));
                    check(
                        cell.role == before.role && cell.dx == -before.dz
                            && cell.dz == before.dx
                            && cell.dy == before.dy);
                    check(shape.firstMismatch(candidate -> candidate != cell) == cell);
                    counts.merge(cell.role, 1, Integer::sum);
                }
                check(counts.get(Role.BACKPLANE) == 1 && counts.get(Role.INPUT) == 1 && counts.get(Role.OUTPUT) == 1);
                check(counts.get(Role.CELL) == (shape.backup() ? 1 : sections * 9));
                check(counts.get(Role.FRAME) == (shape.backup() ? 21 : 55 + sections * 28));
                check(counts.get(Role.GLASS) == (shape.backup() ? 2 : sections * 36));
                check(counts.getOrDefault(Role.AIR, 0) == (shape.backup() ? 0 : sections * 27 - 9));
                check(counts.getOrDefault(Role.BUS, 0) == (shape.backup() ? 0 : 2));
                check(counts.get(Role.RELAY) == (shape.backup() ? 1 : 2));
                branch(shape, previous);
                previous = shape;
            }
        }
        check(role(0, 0, 0, -2) == Role.CELL && role(1, 0, 0, -7) == Role.BUS);
        check(role(1, 0, 0, -5) == Role.BUS && role(1, 0, 0, -6) == Role.RELAY);
        check(role(1, 0, -1, -7) == Role.INPUT && role(1, 0, 0, -8) == Role.OUTPUT);
        check(role(1, 0, 3, -3) == Role.FRAME && role(2, 0, 3, -3) == Role.AIR);
        check(role(8, 0, 27, -3) == Role.AIR && role(8, 0, 28, -3) == Role.CELL);
        System.out
            .println("TidalShapeTest passed: independent backup, wired port, two pods of 1-8 sections, four rotations");
    }

    private static void branch(TidalShape shape, TidalShape previous) {
        if (shape.backup()) {
            check(shape.branchCells.isEmpty());
            return;
        }
        int n = shape.sections;
        check(shape.branchCells.size() == 31 + 100 * n);
        Map<Role, Integer> counts = new EnumMap<>(Role.class);
        Set<String> occupied = new HashSet<>();
        // The tallest primary encloses all lower variants. Check every additional position against this volume.
        for (Cell cell : TidalShape.of(shape.facing, 8).cells) occupied.add(cell.dx + "," + cell.dy + "," + cell.dz);
        for (int i = 0; i < shape.branchCells.size(); ++i) {
            Cell cell = shape.branchCells.get(i), before = previous.branchCells.get(i);
            check(occupied.add(cell.dx + "," + cell.dy + "," + cell.dz));
            check(cell.role == before.role && cell.dx == -before.dz && cell.dz == before.dx && cell.dy == before.dy);
            counts.merge(cell.role, 1, Integer::sum);
            if (shape.facing == Facing.SOUTH) {
                if (i < 6) check(cell.role == Role.BUS && cell.dx == i + 1 && cell.dy == 0 && cell.dz == 0);
                else {
                    Cell original = shape.cells.get(i - 6 + 28);
                    check(
                        cell.role == original.role && cell.dx == original.dx + 6
                            && cell.dy == original.dy
                            && cell.dz == original.dz);
                }
            }
        }
        check(counts.size() == 6 && counts.get(Role.CELL) == 9 * n && counts.get(Role.FRAME) == 34 + 28 * n);
        check(counts.get(Role.GLASS) == 36 * n - 2 && counts.get(Role.AIR) == 27 * n - 9);
        check(counts.get(Role.RELAY) == 1 && counts.get(Role.BUS) == 7);
    }

    private static Role role(int sections, int x, int y, int z) {
        for (Cell cell : TidalShape.of(Facing.SOUTH, sections).cells) {
            if (cell.dx == x && cell.dy == y && cell.dz == z) return cell.role;
        }
        throw new AssertionError("Missing position");
    }

    private static void check(boolean passed) {
        if (!passed) throw new AssertionError("Tidal geometry mismatch");
    }
}
