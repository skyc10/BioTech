package biotech.content.plan;

import biotech.content.plan.story.EvePath.Project;
import biotech.content.plan.story.EvePath.State;

/** Private first-order guide. A team receipt is history, never authorization to start another order. */
public final class FirstRun {

    public enum Mode {
        UNKNOWN,
        COMPLETE,
        AWAY,
        HARBOUR,
        REBOOK,
        FINISHED,
        GUIDE
    }

    public final Era tier, target;
    public final Mode mode;
    public final Project project;
    public final boolean recorded;

    /** Only the bare command follows team progress. Never interpret a count or arbitrary product ID as a tier. */
    public static Era parse(String... args) {
        if (args.length == 1 && "run".equalsIgnoreCase(args[0])) return null;
        if (args.length == 2 && "run".equalsIgnoreCase(args[0]) && args[1].matches("[a-zA-Z]{2,3}")) {
            for (Era era : Era.values()) if (era.label.equalsIgnoreCase(args[1])) return era;
        }
        throw new IllegalArgumentException("Expected run [tier]");
    }

    public FirstRun(State state, Era requested) {
        project = state.project;
        target = state.target();
        tier = requested == null ? target : requested;
        recorded = tier != null && state.has(tier);
        if (project == Project.UNAVAILABLE) mode = Mode.UNKNOWN;
        else if (tier == null) mode = Mode.COMPLETE;
        else if (tier == Era.MAX && recorded) mode = Mode.FINISHED;
        else if (tier.ordinal() >= Era.UHV.ordinal() && state.away) mode = Mode.AWAY;
        else if ((tier == Era.UMV || tier == Era.UXV) && project == Project.HARBOUR) mode = Mode.HARBOUR;
        else if (tier == Era.UXV && project == Project.REBOOK) mode = Mode.REBOOK;
        else mode = Mode.GUIDE;
    }

    /** Link only to a physical kit matching this station. UMV previews the complete launch site. */
    public StructureKit kit() {
        if (tier == null) return null;
        switch (tier) {
            case HV:
                return StructureKit.EDEN;
            case EV:
                return StructureKit.T02;
            case IV:
                return StructureKit.METAL_GARDEN;
            case LUV:
                return StructureKit.PLATINUM_COLONY;
            case ZPM:
                return StructureKit.SWARM_DISPATCHER;
            case UV:
                return StructureKit.PLATINUM_DEVOURER;
            case UHV:
                return StructureKit.PLANET_ARRAY;
            case UEV:
                return StructureKit.GOLDEN_REALM;
            case UIV:
                return StructureKit.SAIL;
            case UMV:
            case UXV:
                return StructureKit.ARK;
            case MAX:
                return StructureKit.COSMIC_DISH;
            default:
                return null;
        }
    }
}
