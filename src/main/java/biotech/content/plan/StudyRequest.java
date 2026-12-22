package biotech.content.plan;

import java.util.Locale;
import java.util.Map;

import biotech.content.plan.study.TidalStudy;
import biotech.core.structure.FlytrapShape.Facing;
import biotech.core.structure.StudyShape;
import biotech.core.structure.StudyShape.Placement;
import biotech.core.structure.TidalShape.Cell;

/** One immutable inspection window. Absolute anchor coordinates, local zero-based Y and a one-based page. */
public final class StudyRequest {

    public enum Mode {
        ORIGINAL,
        APPEARANCE,
        MACHINE
    }

    public final StudyPlan plan;
    public final Mode mode;
    public final Placement placement;
    public final TidalStudy tidal;
    public final int controlX, controlY, controlZ;
    public final int layer, page;

    public static boolean supportsMachine(String code) {
        return "T02".equals(code) || TidalStudy.forCode(code) != null;
    }

    public StudyRequest(Map<String, StudyPlan> plans, String[] arguments) {
        if (arguments.length < 5 || arguments.length > 6) throw new IllegalArgumentException("Expected 5 or 6 args");
        String[] model = arguments[0].toUpperCase(Locale.ROOT)
            .split(":", -1);
        plan = plans.get(model[0]);
        if (model.length > 2 || plan == null) throw new IllegalArgumentException("Study code");
        mode = model.length == 2 ? Mode.valueOf(model[1]) : plan.code.equals("T02") ? Mode.MACHINE : Mode.APPEARANCE;
        if (mode == Mode.MACHINE && !supportsMachine(plan.code))
            throw new IllegalArgumentException("No machine contract");
        Facing facing = Facing.valueOf(arguments[1].toUpperCase(Locale.ROOT));
        tidal = mode == Mode.MACHINE ? TidalStudy.forCode(plan.code) : null;
        StudyShape shape = tidal == null ? plan.shape : tidal.shape;
        placement = shape.place(number(arguments[2]), number(arguments[3]), number(arguments[4]), facing);
        Cell relay = tidal == null ? null : tidal.relay(facing);
        controlX = relay == null ? placement.x : placement.x - relay.dx;
        controlY = relay == null ? placement.y : placement.y - relay.dy;
        controlZ = relay == null ? placement.z : placement.z - relay.dz;
        String[] window = arguments.length == 6 ? arguments[5].split(":", -1) : new String[0];
        layer = window.length == 0 ? shape.anchorY : number(window[0]);
        page = window.length < 2 ? 1 : number(window[1]);
        if (window.length > 2 || layer < 0
            || layer >= shape.height
            || page < 1
            || page > (shape.width * shape.depth + StudyShape.PAGE_SIZE - 1) / StudyShape.PAGE_SIZE) {
            throw new IllegalArgumentException("Invalid layer or page");
        }
    }

    private static int number(String value) {
        if (!value.matches("-?[0-9]{1,10}")) throw new IllegalArgumentException("Expected integer");
        return Integer.parseInt(value);
    }
}
