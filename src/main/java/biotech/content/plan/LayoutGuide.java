package biotech.content.plan;

import java.util.ArrayList;
import java.util.List;

import biotech.content.plan.AssemblyPlan.Cell;
import biotech.content.plan.LayoutView.Mark;

/** Player-selected layers and targets for one read-only drawing. Contains no game or rendering types. */
public final class LayoutGuide {

    public final AssemblyPlan plan;
    public final int x, y, z;
    private Integer layer;
    private boolean filtered, extras;
    private List<Mark> samples;
    private LayoutView view;

    public LayoutGuide(AssemblyPlan plan, int x, int y, int z, List<Mark> observations) {
        this.plan = plan;
        this.x = x;
        this.y = y;
        this.z = z;
        extras = plan.kit == StructureKit.BAMBOO;
        observe(observations);
    }

    public LayoutView view() {
        return view;
    }

    /** Keep the same snapshot between changes so the client can reuse measured text. */
    public void observe(List<Mark> observations) {
        if (samples != null && same(observations)) return;
        samples = new ArrayList<>(observations);
        update(view == null ? -1 : LayoutFocus.cycle(view, 0));
    }

    private boolean same(List<Mark> incoming) {
        if (samples.size() != incoming.size()) return false;
        for (int i = 0; i < samples.size(); i++) {
            Mark a = samples.get(i), b = incoming.get(i);
            if (a == b) continue;
            if (a == null || b == null || a.cell != b.cell || a.face != b.face || a.state != b.state) return false;
        }
        return true;
    }

    /** False leaves the current guide exactly as it was. */
    public boolean change(LayoutRequest request) {
        int selected = LayoutFocus.cycle(view, 0);
        switch (request.kind) {
            case LAYER:
                if (!includes(request.layer)) return false;
                layer = request.layer;
                break;
            case FILTER:
                filtered = !filtered;
                break;
            case EXTRAS:
                if (plan.kit != StructureKit.BAMBOO) return false;
                extras = !extras;
                if (!includes(layer)) layer = null;
                break;
            case NEXT:
            case PREV:
                selected = LayoutFocus.cycle(view, request.kind == LayoutRequest.Kind.NEXT ? 1 : -1);
                break;
            default:
                return false;
        }
        update(selected);
        return true;
    }

    private boolean includes(Integer y) {
        if (y == null) return true;
        for (Cell cell : plan.cells) if (cell.y == y && (extras || !cell.optional)) return true;
        return false;
    }

    private void update(int selected) {
        view = LayoutFocus.view(plan, x, y, z, samples, layer, filtered, extras, selected);
    }
}
