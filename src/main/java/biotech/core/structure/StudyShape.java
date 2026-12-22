package biotech.core.structure;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import biotech.core.structure.FlytrapShape.Facing;

/** Sparse layers in local coordinates. Slot zero is explicit clearance, omitted cells are never inspected. */
public final class StudyShape {

    public static final int RADIUS = 32;
    public static final int PAGE_SIZE = 256;
    private static final int SAMPLE_SIZE = 3;

    public final int width, height, depth, anchorX, anchorY, anchorZ;
    private final byte[][] rows;

    /** Four unsigned bytes per run in layer order: Z, first X, length, palette slot. */
    public StudyShape(int width, int depth, int anchorX, int anchorY, int anchorZ, int slots, byte[][] layers) {
        this.width = width;
        this.depth = depth;
        height = layers.length;
        this.anchorX = anchorX;
        this.anchorY = anchorY;
        this.anchorZ = anchorZ;
        if (!axis(width, anchorX) || !axis(height, anchorY) || !axis(depth, anchorZ) || slots < 1 || slots > 255) {
            throw new IllegalArgumentException("Invalid study bounds");
        }
        rows = new byte[height][];
        for (int y = 0; y < height; y++) {
            byte[] data = layers[y].clone();
            if ((data.length & 3) != 0) throw new IllegalArgumentException("Incomplete run");
            int end = 0;
            for (int i = 0; i < data.length; i += 4) {
                int z = data[i] & 255;
                int x = data[i + 1] & 255;
                int n = data[i + 2] & 255;
                int slot = data[i + 3] & 255;
                if (z >= depth || x + n > width || n == 0 || slot > slots || z * width + x < end) {
                    throw new IllegalArgumentException("Invalid or overlapping run");
                }
                end = z * width + x + n;
            }
            rows[y] = data;
        }
    }

    private static boolean axis(int size, int anchor) {
        return size <= 255 && anchor >= 0 && anchor < size;
    }

    public enum Status {
        MATCH,
        MISMATCH,
        UNREAD
    }

    public interface Probe {

        Status check(int x, int y, int z, int slot);
    }

    public static final class Difference {

        public final int x, y, z, slot;

        private Difference(int x, int y, int z, int slot) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.slot = slot;
        }
    }

    /** Counts describe one page near the observer, with separate totals for the whole layer and nearby positions. */
    public static final class Report {

        public final int total, nearby, pages, matched, different, unread;
        public final List<Difference> examples;

        private Report(int total, int nearby, int matched, int different, int unread, List<Difference> examples) {
            this.total = total;
            this.nearby = nearby;
            pages = Math.max(1, (nearby + PAGE_SIZE - 1) / PAGE_SIZE);
            this.matched = matched;
            this.different = different;
            this.unread = unread;
            this.examples = Collections.unmodifiableList(examples);
        }
    }

    public final class Placement {

        public final int x, y, z;
        public final Facing facing;
        private final int eastX, eastZ;

        private Placement(int x, int y, int z, Facing facing) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.facing = facing;
            eastX = facing == Facing.SOUTH ? 1 : facing == Facing.NORTH ? -1 : 0;
            eastZ = facing == Facing.WEST ? 1 : facing == Facing.EAST ? -1 : 0;
        }

        /** Validate the entire uncropped model before doing any reads, including empty top and side margins. */
        public boolean fits(int horizontalLimit, int worldHeight) {
            if (horizontalLimit <= 0 || y < anchorY || (long) y - anchorY + height > worldHeight) return false;
            for (int dx : new int[] { -anchorX, width - 1 - anchorX }) {
                for (int dz : new int[] { -anchorZ, depth - 1 - anchorZ }) {
                    long wx = (long) x + dx * eastX - dz * eastZ;
                    long wz = (long) z + dx * eastZ + dz * eastX;
                    if (wx < -horizontalLimit || wx >= horizontalLimit
                        || wz < -horizontalLimit
                        || wz >= horizontalLimit) return false;
                }
            }
            return true;
        }

        /** Page numbers start at one. Only the probe touches the outside world, at most PAGE_SIZE times. */
        public Report inspect(int layer, int page, double px, double py, double pz, Probe probe) {
            if (layer < 0 || layer >= height
                || page < 1
                || page > (width * depth + PAGE_SIZE - 1) / PAGE_SIZE
                || !Double.isFinite(px)
                || !Double.isFinite(py)
                || !Double.isFinite(pz)) {
                throw new IllegalArgumentException("Invalid inspection window");
            }
            int start = (page - 1) * PAGE_SIZE;
            int total = 0, nearby = 0, matched = 0, different = 0, unread = 0;
            List<Difference> examples = new ArrayList<>();
            byte[] data = rows[layer];
            int wy = y + layer - anchorY;
            double dy = wy + 0.5 - py;
            for (int i = 0; i < data.length; i += 4) {
                int dz = (data[i] & 255) - anchorZ;
                int dx = (data[i + 1] & 255) - anchorX;
                int length = data[i + 2] & 255;
                int slot = data[i + 3] & 255;
                total += length;
                for (int n = 0; n < length; n++, dx++) {
                    int wx = x + dx * eastX - dz * eastZ;
                    int wz = z + dx * eastZ + dz * eastX;
                    double rx = wx + 0.5 - px, rz = wz + 0.5 - pz;
                    if (rx * rx + dy * dy + rz * rz > RADIUS * RADIUS) continue;
                    int index = nearby++;
                    if (index < start || index >= start + PAGE_SIZE) continue;
                    switch (probe.check(wx, wy, wz, slot)) {
                        case MATCH:
                            matched++;
                            break;
                        case MISMATCH:
                            different++;
                            if (examples.size() < SAMPLE_SIZE) examples.add(new Difference(wx, wy, wz, slot));
                            break;
                        case UNREAD:
                            unread++;
                            break;
                    }
                }
            }
            if (start > 0 && start >= nearby) throw new IllegalArgumentException("Page outside nearby area");
            return new Report(total, nearby, matched, different, unread, examples);
        }
    }

    public Placement place(int x, int y, int z, Facing facing) {
        if (facing == null) throw new IllegalArgumentException("No direction");
        Placement placement = new Placement(x, y, z, facing);
        if (!placement.fits(Integer.MAX_VALUE, Integer.MAX_VALUE)) throw new IllegalArgumentException("Overflow");
        return placement;
    }
}
