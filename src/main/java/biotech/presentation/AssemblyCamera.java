package biotech.presentation;

/** Orthographic unit cubes. World axes are east, up and south. Screen coordinates start at the viewport centre. */
public final class AssemblyCamera {

    private static final double EPSILON = 1e-10;

    public final double centerX, centerY, centerZ, scale, depthScale;
    public final Zoom zoom;
    private final double[] right, down, toward;
    private final double[] offsets;

    /** Angles in degrees, applied as yaw around Y, pitch around X, then a screen-space Y flip. */
    public AssemblyCamera(int[][] cells, double yaw, double pitch, int width, int height) {
        this(cells, yaw, pitch, width, height, Zoom.FIT);
    }

    public AssemblyCamera(int[][] cells, double yaw, double pitch, int width, int height, Zoom requested) {
        if (cells == null || cells.length == 0
            || requested == null
            || width <= 0
            || height <= 0
            || !Double.isFinite(yaw)
            || !Double.isFinite(pitch)) throw new IllegalArgumentException("Invalid assembly view");
        double y = Math.toRadians(yaw % 360);
        double p = Math.toRadians(pitch % 360);
        double cy = Math.cos(y), sy = Math.sin(y), cp = Math.cos(p), sp = Math.sin(p);
        right = new double[] { cy, 0, sy };
        down = new double[] { -sp * sy, -cp, sp * cy };
        toward = new double[] { -cp * sy, sp, cp * cy };

        // Anchor before rotation so large absolute world coordinates do not affect a small assembly's fit.
        offsets = new double[Math.multiplyExact(3, cells.length)];
        for (int i = 0; i < cells.length; i++) {
            if (cells[i] == null || cells[i].length != 3) throw new IllegalArgumentException("Expected a cell centre");
            for (int a = 0; a < 3; a++) offsets[3 * i + a] = (double) cells[i][a] - cells[0][a];
        }

        // Fit the projections of occupied cubes, including the half-block edges on both sides.
        double[] middle = new double[3], span = new double[3];
        double[][] axes = { right, down, toward };
        double fit = 38;
        for (int a = 0; a < 3; a++) {
            double[] axis = axes[a];
            double min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY;
            for (int i = 0; i < cells.length; i++) {
                double position = project(axis, i);
                min = Math.min(min, position);
                max = Math.max(max, position);
            }
            middle[a] = (min + max) / 2;
            span[a] = max - min + Math.abs(axis[0]) + Math.abs(axis[1]) + Math.abs(axis[2]);
            if (a < 2) fit = Math.min(fit, (a == 0 ? width : height) / span[a]);
        }
        scale = fit * requested.factor;
        // Zoom never moves a long row behind the panel or ahead of the tooltip plane.
        depthScale = Math.min(Math.min(9, fit), 180 / span[2]);
        // The inverse of the orthogonal view matrix is its transpose.
        double[] center = new double[3];
        for (int a = 0; a < 3; a++) {
            double shift = right[a] * middle[0] + down[a] * middle[1] + toward[a] * middle[2];
            center[a] = cells[0][a] + shift;
            for (int j = a; j < offsets.length; j += 3) offsets[j] -= shift;
        }
        centerX = center[0];
        centerY = center[1];
        centerZ = center[2];
        zoom = keepVisible(requested, width, height, span[0] * fit, span[1] * fit);
    }

    /** A diagonal or hollow assembly can leave an empty corner inside its projected bounds. */
    private Zoom keepVisible(Zoom requested, int width, int height, double footprintX, double footprintY) {
        if (requested.factor <= 1) return requested;
        Zoom bounded = requested.limit(footprintX, footprintY);
        double closest = Double.POSITIVE_INFINITY, targetX = 0, targetY = 0;
        for (int i = 0; i < offsets.length / 3; i++) {
            double x = project(right, i) * scale, y = project(down, i) * scale;
            double dx = Math.max(0, Math.abs(x + bounded.x) - width * 0.5);
            double dy = Math.max(0, Math.abs(y + bounded.y) - height * 0.5);
            double distance = dx * dx + dy * dy;
            // Every projected cube contains a disk with the radius of half a block.
            if (distance < scale * scale * 0.25) return bounded;
            if (distance < closest) {
                closest = distance;
                targetX = -x;
                targetY = -y;
            }
        }
        return new Zoom(requested.step, targetX, targetY).limit(footprintX, footprintY);
    }

    /** Three wheel steps double the size. Pan is in logical pixels relative to the viewport centre. */
    public static final class Zoom {

        public static final Zoom FIT = new Zoom(0, 0, 0);
        public final double factor, x, y;
        private final int step;

        private Zoom(int step, double x, double y) {
            this.step = step;
            factor = Math.pow(2, step / 3.0);
            this.x = x;
            this.y = y;
        }

        /** Keep the point under the pointer fixed. Returning to fit always recentres the model. */
        public Zoom scroll(int wheel, double mouseX, double mouseY) {
            int next = Math.max(-3, Math.min(6, step + Integer.signum(wheel)));
            if (next == step || !Double.isFinite(mouseX) || !Double.isFinite(mouseY)) return this;
            if (next == 0) return FIT;
            if (next < 0) return new Zoom(next, 0, 0);
            double ratio = Math.pow(2, (next - step) / 3.0);
            return new Zoom(next, mouseX + (x - mouseX) * ratio, mouseY + (y - mouseY) * ratio);
        }

        /** Use the projected footprint, not the full panel, when a rotation or layer gets narrower. */
        private Zoom limit(double width, double height) {
            if (step <= 0) return this;
            double maxX = width * (factor - 1) / 2, maxY = height * (factor - 1) / 2;
            return new Zoom(step, Math.max(-maxX, Math.min(maxX, x)), Math.max(-maxY, Math.min(maxY, y)));
        }
    }

    private double project(double[] axis, int index) {
        int j = 3 * index;
        return axis[0] * offsets[j] + axis[1] * offsets[j + 1] + axis[2] * offsets[j + 2];
    }

    /** Signed centre depth in blocks. Larger values face the viewer. */
    public double depth(int index) {
        if (index < 0 || index >= offsets.length / 3) throw new IndexOutOfBoundsException();
        return project(toward, index);
    }

    /** First visible surface under a logical pixel, or -1 in empty space. Exact ties favour the earlier cell. */
    public int pick(double screenX, double screenY) {
        if (!Double.isFinite(screenX) || !Double.isFinite(screenY)) return -1;
        double u = (screenX - zoom.x) / scale, v = (screenY - zoom.y) / scale;
        double closest = Double.NEGATIVE_INFINITY;
        int hit = -1;
        // Intersect the three axis-aligned slabs along right*u + down*v + toward*depth.
        cubes: for (int j = 0; j < offsets.length; j += 3) {
            double front = Double.POSITIVE_INFINITY, back = Double.NEGATIVE_INFINITY;
            for (int a = 0; a < 3; a++) {
                double delta = offsets[j + a] - (right[a] * u + down[a] * v);
                double direction = toward[a];
                if (Math.abs(direction) < 1e-14) {
                    if (Math.abs(delta) > 0.5 + EPSILON) continue cubes;
                } else {
                    double first = (delta - 0.5) / direction;
                    double last = (delta + 0.5) / direction;
                    front = Math.min(front, Math.max(first, last));
                    back = Math.max(back, Math.min(first, last));
                    if (front + EPSILON < back || front <= closest + EPSILON) continue cubes;
                }
            }
            closest = front;
            hit = j / 3;
        }
        return hit;
    }
}
