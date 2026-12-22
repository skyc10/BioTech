package biotech.core.industry.street;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * One station's actual transfer at a single adjacent port. A pair records two observations of the same
 * port and variant. It cannot identify an individual item, infer a process or entitle anyone to stock.
 */
public final class StreetVisit {

    public final UUID owner, team;
    public final String station, item;
    public final int dimension, x, y, z, busX, busZ, meta, amount;
    public final long tick;

    public StreetVisit(UUID owner, UUID team, int dimension, int x, int y, int z, long tick, String station, int busX,
        int busZ, String item, int meta, int amount) {
        if (owner == null || team == null
            || tick < 0
            || !known(station)
            || Math.abs((long) x - busX) + Math.abs((long) z - busZ) != 1
            || item == null
            || item.isEmpty()
            || meta < 0
            || amount <= 0) throw new IllegalArgumentException("Invalid street visit");
        this.owner = owner;
        this.team = team;
        this.dimension = dimension;
        this.x = x;
        this.y = y;
        this.z = z;
        this.tick = tick;
        this.station = station;
        this.busX = busX;
        this.busZ = busZ;
        this.item = item;
        this.meta = meta;
        this.amount = amount;
    }

    private static boolean known(String station) {
        return "worker_nest".equals(station) || "prism_bench".equals(station)
            || "graft_bed".equals(station)
            || "tide_wharf".equals(station);
    }

    private boolean sameRoute(StreetVisit other) {
        return owner.equals(other.owner) && team.equals(other.team)
            && dimension == other.dimension
            && y == other.y
            && item.equals(other.item)
            && meta == other.meta;
    }

    private boolean sameBus(StreetVisit other) {
        return busX == other.busX && busZ == other.busZ;
    }

    /** Normalize one side of one transfer. Sum a shared port once, but preserve distinct destinations. */
    public static List<StreetVisit> ports(List<StreetVisit> entries) {
        if (entries.isEmpty() || entries.size() > 2) throw new IllegalArgumentException("Invalid street port count");
        StreetVisit a = entries.get(0);
        if (entries.size() == 1) return Collections.singletonList(a);
        StreetVisit b = entries.get(1);
        if (!a.sameRoute(b) || !a.station.equals(b.station) || a.x != b.x || a.z != b.z || a.tick != b.tick)
            throw new IllegalArgumentException("Mixed street transfer");
        int total = Math.addExact(a.amount, b.amount);
        if (!a.sameBus(b)) return Collections.unmodifiableList(new ArrayList<>(entries));
        return Collections.singletonList(
            new StreetVisit(
                a.owner,
                a.team,
                a.dimension,
                a.x,
                a.y,
                a.z,
                a.tick,
                a.station,
                a.busX,
                a.busZ,
                a.item,
                a.meta,
                total));
    }

    public static final class Pair {

        public final StreetVisit first, second;

        private Pair(StreetVisit first, StreetVisit second) {
            this.first = first;
            this.second = second;
        }
    }

    /** At most one plaque per successful action, even when two buses happen to match. */
    public static Pair link(List<StreetVisit> deposits, List<StreetVisit> withdrawals) {
        for (StreetVisit a : deposits) {
            for (StreetVisit b : withdrawals) {
                if (a.sameRoute(b) && a.sameBus(b)
                    && a.tick < b.tick
                    && !a.station.equals(b.station)
                    && (a.x != b.x || a.z != b.z)) return new Pair(a, b);
            }
        }
        return null;
    }
}
