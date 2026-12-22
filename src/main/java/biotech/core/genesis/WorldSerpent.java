package biotech.core.genesis;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import biotech.core.campaign.ProjectGate.Site;

/** One server observation of the physical line. Routing never transfers cargo or grants a slot. */
public final class WorldSerpent {

    public enum Cargo {
        BULK,
        EXPRESS,
        BLACK_START
    }

    /** Clockwise endpoints. A link remains part of the installed ring during maintenance. */
    public static final class Section {

        public final UUID from;
        public final UUID to;
        public final boolean online;
        public final int freeFreightLanes;
        public final boolean startupAvailable;

        /** One physical lane is permanently reserved, even when idle. Report its availability separately. */
        public Section(UUID from, UUID to, boolean online, int lanes, int busyFreight, boolean startupAvailable) {
            if (from == null || to == null || from.equals(to) || lanes < 1 || busyFreight < 0 || busyFreight >= lanes) {
                throw new IllegalArgumentException("Invalid serpent section");
            }
            this.from = from;
            this.to = to;
            this.online = online;
            this.freeFreightLanes = lanes - 1 - busyFreight;
            this.startupAvailable = startupAvailable;
        }
    }

    public static final class Path {

        public final List<UUID> stops;
        public final boolean clockwise;
        public final boolean detour;

        private Path(List<UUID> stops, boolean clockwise, boolean detour) {
            this.stops = Collections.unmodifiableList(stops);
            this.clockwise = clockwise;
            this.detour = detour;
        }
    }

    public final UUID id;
    public final UUID team;
    public final boolean closed;
    public final int offline;
    private final boolean operating;
    private final boolean freightReady;
    private final Map<UUID, Section> forward = new HashMap<>();
    private final Map<UUID, Section> reverse = new HashMap<>();

    /** Only contiguous physical links can close a ring. The final section must return to the first stop. */
    public WorldSerpent(UUID id, Site site, List<Section> sections) {
        this.id = Objects.requireNonNull(id);
        team = site.team;
        operating = Genesis.Role.SERPENT.id.equals(site.machine) && site.authorized && site.loaded && site.formed;
        freightReady = site.outputReady;
        if (sections.isEmpty()) throw new IllegalArgumentException("Missing serpent line");
        UUID start = sections.get(0).from;
        UUID cursor = start;
        int broken = 0;
        for (Section section : sections) {
            if (!cursor.equals(section.from) || forward.put(section.from, section) != null
                || reverse.put(section.to, section) != null) {
                throw new IllegalArgumentException("Disconnected or repeated serpent section");
            }
            if (!section.online) ++broken;
            cursor = section.to;
        }
        closed = cursor.equals(start);
        offline = broken;
    }

    boolean operating(UUID owner) {
        return operating && team.equals(owner);
    }

    /** A maintained link may be bypassed only on a completed ring. Never spend the last lane on urgent cargo. */
    public Path route(UUID owner, UUID from, UUID to, Cargo cargo, int lanes) {
        if (!operating(owner) || from == null
            || to == null
            || from.equals(to)
            || cargo == null
            || lanes < 1
            || (cargo == Cargo.BLACK_START ? lanes != 1 : !freightReady)) return null;
        boolean clockwise = cargo == Cargo.BULK;
        Path direct = follow(from, to, cargo, lanes, clockwise, false);
        if (direct != null || !closed || offline != 1) return direct;
        return follow(from, to, cargo, lanes, !clockwise, true);
    }

    private Path follow(UUID from, UUID to, Cargo cargo, int lanes, boolean clockwise, boolean detour) {
        List<UUID> stops = new ArrayList<>();
        UUID cursor = from;
        stops.add(cursor);
        while (!cursor.equals(to)) {
            Section section = (clockwise ? forward : reverse).get(cursor);
            if (section == null || !section.online) return null;
            if (cargo == Cargo.BLACK_START ? !section.startupAvailable : section.freeFreightLanes < lanes) return null;
            cursor = clockwise ? section.to : section.from;
            if (cursor.equals(from)) return null;
            stops.add(cursor);
        }
        return new Path(stops, clockwise, detour);
    }
}
