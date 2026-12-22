package biotech.content.plan;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import biotech.content.plan.AssemblyPlan.Cell;
import biotech.content.plan.LayoutView.Face;
import biotech.content.plan.LayoutView.Mark;
import biotech.content.plan.LayoutView.State;

/** Client observations for a placement guide. These counts cannot establish machine validity or readiness. */
public final class LayoutFocus {

    // A stable sort keeps blueprint order within each group, including after rotating the flytrap.
    private static final Comparator<Mark> ORDER = Comparator.comparingInt((Mark mark) -> mark.cell.y)
        .thenComparingInt(mark -> mark.state == State.WRONG || mark.state == State.BLOCKED ? 0 : 1);

    private LayoutFocus() {}

    /** A layer only changes visibility. Enabling extras also changes the scope of the whole-build counts. */
    public static LayoutView view(AssemblyPlan plan, int x, int y, int z, List<Mark> marks, Integer layer,
        boolean missingOnly, boolean withExtras, int selected) {
        // Only the active plan's cells can supply observations. A previous rotation may have the same indices.
        Map<Cell, Mark> samples = new IdentityHashMap<>(plan.cells.size());
        for (Mark mark : marks) {
            if (mark != null) samples.merge(mark.cell, mark, LayoutFocus::combine);
        }
        int total = 0, matched = 0, missing = 0, wrong = 0, unknown = 0;
        List<Mark> visible = new ArrayList<>();
        Mark focus = null;
        for (int i = 0; i < plan.cells.size(); ++i) {
            Cell cell = plan.cells.get(i);
            if (cell.optional && !withExtras) continue;
            Mark mark = observation(cell, samples.get(cell));
            if (cell.piece != null) ++total;
            switch (mark.state) {
                case MATCH:
                    ++matched;
                    break;
                case MISSING:
                    ++missing;
                    break;
                case WRONG:
                case BLOCKED:
                    ++wrong;
                    break;
                case UNKNOWN:
                    ++unknown;
                    break;
                case CLEAR:
                    continue;
                case REFERENCE:
                    break;
            }
            if (layer != null && layer != cell.y) continue;
            if (missingOnly && !mark.attention() && mark.state != State.UNKNOWN) continue;
            visible.add(mark);
            if (selected == i && mark.attention()) focus = mark;
        }
        visible.sort(ORDER);
        if (focus == null) {
            for (Mark mark : visible) {
                if (mark.attention()) {
                    focus = mark;
                    break;
                }
            }
        }
        return new LayoutView(
            plan,
            x,
            y,
            z,
            layer,
            missingOnly,
            withExtras,
            visible,
            focus,
            total,
            matched,
            missing,
            wrong,
            unknown);
    }

    /** Return a plan index, even on a filtered layer. Unknown locations are never a suggestion to place a block. */
    public static int cycle(LayoutView view, int direction) {
        if (view.focus == null) return -1;
        int count = view.marks.size();
        int step = Integer.signum(direction);
        int start = view.marks.indexOf(view.focus);
        for (int n = 1; n <= count; ++n) {
            Mark mark = view.marks.get(Math.floorMod(start + step * n, count));
            if (mark.attention()) return view.plan.cells.indexOf(mark.cell);
        }
        return -1;
    }

    private static Mark combine(Mark a, Mark b) {
        if (a.state == b.state && a.face == b.face) return a;
        return new Mark(a.cell, State.UNKNOWN, Face.ANY);
    }

    private static Mark observation(Cell cell, Mark sample) {
        if (cell.piece == null && !cell.air) {
            if (sample != null && sample.state == State.REFERENCE) return sample;
            return new Mark(cell, State.REFERENCE, Face.ANY);
        }
        if (sample == null) return new Mark(cell, State.UNKNOWN, Face.ANY);
        State state = sample.state;
        if (state == State.UNKNOWN) return sample;
        boolean valid = cell.air ? state == State.CLEAR || state == State.BLOCKED
            : state == State.MATCH || state == State.MISSING || state == State.WRONG;
        return valid ? sample : new Mark(cell, State.UNKNOWN, sample.face);
    }
}
