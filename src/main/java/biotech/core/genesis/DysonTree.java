package biotech.core.genesis;

/** One dispatch of the shared mirror field. The platform supplies rates and pays for actual production. */
public final class DysonTree {

    public final long powerMirrors;
    public final long fruitMirrors;
    public final long loomMirrors;
    public final long idleMirrors;

    public DysonTree(long available, long power, long fruit, long loom) {
        if (power < 0 || fruit < 0
            || loom < 0
            || available < power
            || available - power < fruit
            || available - power - fruit < loom) {
            throw new IllegalArgumentException("Invalid mirror allocation");
        }
        powerMirrors = power;
        fruitMirrors = fruit;
        loomMirrors = loom;
        idleMirrors = available - power - fruit - loom;
    }

    /** Preview only. Weaving cannot exceed either the assigned mirrors or the complete units of available fibre. */
    public Output plan(long powerPerMirror, long fruitPerMirror, long sectionsPerMirror, long fibre, long perSection) {
        if (powerPerMirror < 0 || fruitPerMirror < 0 || sectionsPerMirror < 0 || fibre < 0 || perSection <= 0) {
            throw new IllegalArgumentException("Invalid stellar production rates");
        }
        long sections = Math.min(Math.multiplyExact(loomMirrors, sectionsPerMirror), fibre / perSection);
        return new Output(
            Math.multiplyExact(powerMirrors, powerPerMirror),
            Math.multiplyExact(fruitMirrors, fruitPerMirror),
            sections,
            sections * perSection);
    }

    public static final class Output {

        public final long power;
        public final long fruit;
        public final long sections;
        public final long fibreUsed;

        private Output(long power, long fruit, long sections, long fibreUsed) {
            this.power = power;
            this.fruit = fruit;
            this.sections = sections;
            this.fibreUsed = fibreUsed;
        }
    }
}
