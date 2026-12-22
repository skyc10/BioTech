package biotech.presentation.genesis;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import biotech.core.genesis.WorksiteTrace;
import biotech.core.genesis.WorksiteTrace.Access;
import biotech.core.genesis.WorksiteTrace.Frame;
import biotech.core.genesis.WorksiteTrace.Site;

/** The eye, memory towers and replay share the same already-authorized observations. */
public final class WorksiteView {

    public final Frame actual;
    /** Inclusive end of the observation or gap beginning at actual.tick. */
    public final long through;
    public final Map<UUID, Set<UUID>> downstream;
    /** Absent entries mean no estimate. An explicit zero means the measured supply met that scenario's demand. */
    public final Map<UUID, Long> firstShortfall;
    public final Map<UUID, Long> secondShortfall;

    public WorksiteView(Frame frame) {
        this(frame, frame.tick, Collections.emptyMap(), Collections.emptyMap());
    }

    private WorksiteView(Frame frame, long through, Map<UUID, Long> first, Map<UUID, Long> second) {
        actual = Objects.requireNonNull(frame, "authorized worksite frame");
        this.through = through;
        Map<UUID, Set<UUID>> consumers = new LinkedHashMap<>();
        for (UUID id : frame.sites.keySet()) consumers.put(id, new LinkedHashSet<>());
        frame.sites.forEach(
            (consumer, site) -> {
                for (UUID supplier : site.upstream) consumers.get(supplier)
                    .add(consumer);
            });
        consumers.replaceAll((id, nodes) -> Collections.unmodifiableSet(nodes));
        downstream = Collections.unmodifiableMap(consumers);
        firstShortfall = estimates(frame.sites, first);
        secondShortfall = estimates(frame.sites, second);
    }

    public boolean mayShowStory(boolean playerIdle) {
        return playerIdle && actual.clear();
    }

    /** Compare two proposed supply schedules on the same recorded interval. No changes are applied to the network. */
    public static List<WorksiteView> compare(WorksiteTrace trace, Access access, long from, long to, long maxAge,
        Map<UUID, Long> first, Map<UUID, Long> second) {
        List<Frame> frames = trace.replay(access, from, to, maxAge);
        if (frames == null) return null;
        List<WorksiteView> views = new ArrayList<>();
        for (int i = 0; i < frames.size(); i++) {
            long end = i + 1 == frames.size() ? to : frames.get(i + 1).tick - 1;
            views.add(new WorksiteView(frames.get(i), end, first, second));
        }
        return Collections.unmodifiableList(views);
    }

    private static Map<UUID, Long> estimates(Map<UUID, Site> sites, Map<UUID, Long> requested) {
        Map<UUID, Long> result = new LinkedHashMap<>();
        sites.forEach((id, site) -> {
            Long demand = requested.get(id);
            if (demand != null && site.measured != null) result.put(id, site.estimatedShortfall(demand));
        });
        return Collections.unmodifiableMap(result);
    }
}
