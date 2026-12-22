package biotech.core.structure;

import java.util.HashMap;
import java.util.Map;

import biotech.core.structure.FlytrapShape.Cell;
import biotech.core.structure.FlytrapShape.Facing;
import biotech.core.structure.FlytrapShape.Role;

/** A1 without a game world. The asymmetric floor distinguishes a rotation from a reflection. */
public final class FlytrapShapeTest {

    private FlytrapShapeTest() {}

    public static void main(String[] args) {
        require(FlytrapShape.count(Role.AIR) == 72, "Air count");
        require(FlytrapShape.count(Role.FRAME) == 34, "Frame count");
        require(FlytrapShape.count(Role.GLASS) == 9, "Glass count");
        require(FlytrapShape.count(Role.STEM) == 4, "Stem count");
        Role[] ports = { Role.INPUT, Role.OUTPUT, Role.LEAF, Role.ENERGY, Role.MAINTENANCE, Role.CONTROLLER };
        for (Role role : ports) require(FlytrapShape.count(role) == 1, "Count of " + role);

        for (Cell cell : FlytrapShape.cells(Facing.SOUTH)) {
            String row = FlytrapShape.row(cell.dy, cell.dz + 4);
            require(row.charAt(cell.dx + 2) == cell.role.symbol, "Guide differs from shape");
        }
        checkVolume(Facing.SOUTH, 0, -4, -1, 0, -2, -2);
        checkVolume(Facing.WEST, 4, 0, 0, -1, 2, -2);
        checkVolume(Facing.NORTH, 0, 4, 1, 0, 2, 2);
        checkVolume(Facing.EAST, -4, 0, 0, 1, -2, 2);
        System.out.println("FlytrapShapeTest passed: A1 four rotations, 53 occupied, 72 air, 500 single-cell faults");
    }

    private static void checkVolume(Facing front, int inputX, int inputZ, int outputX, int outputZ, int energyX,
        int energyZ) {
        Map<String, Role> world = new HashMap<>();
        for (Cell cell : FlytrapShape.cells(front)) {
            String position = at(cell.dx, cell.dy, cell.dz);
            require(world.put(position, cell.role) == null, "Duplicate " + position);
        }
        require(world.size() == 125, "Incomplete volume");
        require(world.get(at(0, 0, 0)) == Role.CONTROLLER, "Controller moved");
        require(world.get(at(inputX, 0, inputZ)) == Role.INPUT, "Wrong back face");
        require(world.get(at(outputX, 0, outputZ)) == Role.OUTPUT, "Mirrored output");
        require(world.get(at(-outputX, 0, -outputZ)) == Role.LEAF, "Mirrored leaf port");
        require(world.get(at(energyX, 0, energyZ)) == Role.ENERGY, "Mirrored energy hatch");
        int centerX = inputX / 2;
        int centerZ = inputZ / 2;
        require(world.get(at(inputX - energyX, 0, inputZ - energyZ)) == Role.MAINTENANCE, "Mirrored maintenance");
        for (int y = 0; y < 4; y++) {
            require(world.get(at(centerX, y, centerZ)) == Role.STEM, "Discontinuous stem");
        }
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                Role base = world.get(at(centerX + x, 0, centerZ + z));
                require(base != null && base != Role.AIR, "Gap in base");
                boolean corner = Math.abs(x) == 2 && Math.abs(z) == 2;
                for (int y = 1; y <= 3; y++) {
                    if (x != 0 || z != 0) {
                        Role expected = corner ? Role.FRAME : Role.AIR;
                        require(world.get(at(centerX + x, y, centerZ + z)) == expected, "Pillars or air");
                    }
                }
                boolean glass = Math.abs(x) < 2 && Math.abs(z) < 2;
                Role crown = glass ? Role.GLASS : x == 0 || z == 0 ? Role.FRAME : Role.AIR;
                require(world.get(at(centerX + x, 4, centerZ + z)) == crown, "Crown");
            }
        }

        require(inspect(front, world) == null, "Failed valid structure");
        for (Cell cell : FlytrapShape.cells(front)) {
            String position = at(cell.dx, cell.dy, cell.dz);
            world.put(position, cell.role == Role.AIR ? Role.FRAME : Role.AIR);
            require(inspect(front, world) == cell, "Missed fault at " + front + " " + position);
            world.put(position, cell.role);
        }
        world.put(at(outputX, 0, outputZ), Role.LEAF);
        world.put(at(-outputX, 0, -outputZ), Role.OUTPUT);
        require(inspect(front, world) != null, "Accepted reversed ports");
    }

    private static Cell inspect(Facing front, Map<String, Role> world) {
        return FlytrapShape.firstMismatch(front, cell -> world.get(at(cell.dx, cell.dy, cell.dz)) == cell.role);
    }

    private static String at(int dx, int dy, int dz) {
        return (dx - 13) + "," + (dy + 62) + "," + (dz + 16);
    }

    private static void require(boolean valid, String failure) {
        if (!valid) throw new AssertionError(failure);
    }
}
