package biotech.presentation.construction;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import biotech.core.construction.BuildEstimate;

/** A single authorized reading. It carries no warehouse, job or player handles. */
public final class NestingView {

    public enum Advice {
        UNAVAILABLE,
        BLOCKED,
        REVIEW,
        RETURN,
        RESET,
        INSPECT,
        NURSERY,
        POWER,
        PREVIEW,
        PAUSED,
        ACTIVE
    }

    public final Advice advice;
    public final String drawing;
    public final int floor;
    public final BuildEstimate estimate;
    public final Map<String, Long> stock;

    public static NestingView notice(Advice advice) {
        return new NestingView(advice, "", 0, null, Collections.emptyMap());
    }

    public NestingView(Advice advice, String drawing, int floor, BuildEstimate estimate, Map<String, Long> stock) {
        this.advice = advice;
        this.drawing = drawing;
        this.floor = floor;
        this.estimate = estimate;
        this.stock = Collections.unmodifiableMap(new LinkedHashMap<>(stock));
    }
}
