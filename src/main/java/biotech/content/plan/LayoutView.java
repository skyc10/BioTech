package biotech.content.plan;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import biotech.content.plan.AssemblyPlan.Cell;

/** A disposable view of the local placement guide. Never used to authorize a structure or a transaction. */
public final class LayoutView {

    public enum State {
        MATCH,
        MISSING,
        WRONG,
        CLEAR,
        BLOCKED,
        UNKNOWN,
        REFERENCE
    }

    /** Direction of the front face where the original device requires one. */
    public enum Face {
        ANY,
        NORTH,
        SOUTH,
        WEST,
        EAST,
        UP,
        DOWN
    }

    public static final class Mark {

        public final Cell cell;
        public final State state;
        public final Face face;

        public Mark(Cell cell, State state, Face face) {
            if (cell == null || state == null || face == null) throw new IllegalArgumentException("Invalid placement");
            this.cell = cell;
            this.state = state;
            this.face = face;
        }

        public boolean attention() {
            return state == State.MISSING || state == State.WRONG || state == State.BLOCKED;
        }
    }

    public final AssemblyPlan plan;
    public final int x, y, z;
    /** Null shows all relative heights. The list is already filtered by the current mode. */
    public final Integer layer;
    public final boolean missingOnly, withExtras;
    public final List<Mark> marks;
    /** Selected hint, in marks, or null if nothing needs attention. */
    public final Mark focus;
    /** Counts for the entire chosen build, including hidden layers. */
    public final int total, matched, missing, wrong, unknown;

    public LayoutView(AssemblyPlan plan, int x, int y, int z, Integer layer, boolean missingOnly, boolean withExtras,
        List<Mark> marks, Mark focus, int total, int matched, int missing, int wrong, int unknown) {
        this.plan = plan;
        this.x = x;
        this.y = y;
        this.z = z;
        this.layer = layer;
        this.missingOnly = missingOnly;
        this.withExtras = withExtras;
        this.marks = Collections.unmodifiableList(new ArrayList<>(marks));
        this.focus = focus;
        this.total = total;
        this.matched = matched;
        this.missing = missing;
        this.wrong = wrong;
        this.unknown = unknown;
    }
}
