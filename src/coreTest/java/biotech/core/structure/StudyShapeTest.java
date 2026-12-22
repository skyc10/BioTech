package biotech.core.structure;

import java.util.HashSet;
import java.util.Set;

import biotech.core.structure.FlytrapShape.Facing;
import biotech.core.structure.StudyShape.Placement;
import biotech.core.structure.StudyShape.Probe;
import biotech.core.structure.StudyShape.Report;
import biotech.core.structure.StudyShape.Status;

public final class StudyShapeTest {

    private StudyShapeTest() {}

    public static void main(String[] args) {
        byte[] full = new byte[65 * 4];
        for (int z = 0; z < 65; z++) {
            full[z * 4] = (byte) z;
            full[z * 4 + 2] = 65;
            full[z * 4 + 3] = 1;
        }
        StudyShape shape = new StudyShape(65, 65, 32, 0, 32, 1, new byte[][] { full });
        full[2] = 0;
        Placement view = shape.place(-1, 100, -1, Facing.WEST);
        Set<Integer> cells = new HashSet<>();
        Probe probe = (x, y, z, slot) -> {
            int dx = x + 1, dz = z + 1;
            require(y == 100 && slot == 1 && dx * dx + dz * dz <= 1024, "Read beyond scope");
            require(cells.add(dx * 100 + dz), "Repeated page");
            if (dx == 0) return Status.UNREAD;
            if (dx < 0) return Status.MISMATCH;
            return Status.MATCH;
        };
        int unread = 0, wrong = 0;
        for (int page = 1; page <= 13; page++) {
            int before = cells.size();
            Report result = view.inspect(0, page, -0.5, 100.5, -0.5, probe);
            int inspected = cells.size() - before;
            require(inspected == Math.min(256, 3209 - before), "Page cap");
            require(result.nearby == 3209 && result.pages == 13 && result.total == 4225, "Layer counts");
            require(result.matched + result.different + result.unread == inspected, "Missing status");
            require(result.examples.size() == Math.min(3, result.different), "Mismatch sample limit");
            for (StudyShape.Difference entry : result.examples) require(entry.x < -1, "Exposed hidden cell");
            unread += result.unread;
            wrong += result.different;
        }
        require(cells.size() == 3209 && unread == 65 && wrong == 1572, "All nearby pages");
        require(view.inspect(0, 1, 0, 133, 0, probe).nearby == 0, "Read distant layer");
        reject(() -> view.inspect(0, 14, -0.5, 100.5, -0.5, probe));
        reject(() -> view.inspect(0, Integer.MAX_VALUE, 0, 0, 0, probe));
        reject(() -> view.inspect(0, 1, Double.NaN, 0, 0, probe));
        reject(() -> view.inspect(-1, 1, 0, 0, 0, probe));
        reject(() -> shape.place(Integer.MAX_VALUE, 10, 0, Facing.SOUTH));
        reject(() -> shape.place(Integer.MIN_VALUE, 10, 0, Facing.NORTH));
        reject(() -> invalid(new byte[] { 0, 0, 1 }));
        reject(() -> invalid(new byte[] { 0, 0, 0, 1 }));
        reject(() -> invalid(new byte[] { 0, 0, 1, 2 }));
        reject(() -> invalid(new byte[] { 0, 0, 1, 1, 0, 0, 1, 0 }));
        reject(() -> invalid(new byte[] { 0, 4, 2, 1 }));
        System.out.println("StudyShapeTest passed: 32-block sphere, 13 pages, unread cells, bounds and invalid runs");
    }

    private static void invalid(byte[] run) {
        new StudyShape(5, 1, 0, 0, 0, 1, new byte[][] { run });
    }

    private static void reject(Runnable invalid) {
        try {
            invalid.run();
            throw new AssertionError("Invalid input accepted");
        } catch (IllegalArgumentException expected) {
            // Expected before a read.
        }
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}
