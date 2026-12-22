package biotech.core.industry.district;

import java.util.UUID;

/**
 * Three observations of the player's own hand-offs. No inference about production between observations,
 * no entitlement to a product. Absent observations have the value -1, including on partial routes.
 */
public final class WindowVisit {

    public enum Status {
        GLASS,
        PLATES,
        BOTH,
        WINDOW,
        NO_GLASS,
        NO_PLATES,
        COMPLETE
    }

    public final UUID owner, team;
    public final int dimension, x, y, z;
    public final long glass, plates, window;

    public WindowVisit(UUID owner, UUID team, int dimension, int x, int y, int z, long glass, long plates,
        long window) {
        if (owner == null || team == null
            || glass < -1
            || plates < -1
            || window < -1
            || (glass < 0 && plates < 0 && window < 0)
            || (plates >= 0 && plates <= glass)
            || (window >= 0 && window <= Math.max(glass, plates)))
            throw new IllegalArgumentException("Invalid window visit");
        this.owner = owner;
        this.team = team;
        this.dimension = dimension;
        this.x = x;
        this.y = y;
        this.z = z;
        this.glass = glass;
        this.plates = plates;
        this.window = window;
    }

    /** A repeat, clock reversal or change of site starts a separate slip, even when the new step is a receipt. */
    public static WindowVisit record(WindowVisit last, UUID owner, UUID team, int dimension, int x, int y, int z,
        long tick, WindowOrder step) {
        if (tick < 0) throw new IllegalArgumentException("Invalid hand-off time");
        boolean follows = last != null && last.owner.equals(owner)
            && last.team.equals(team)
            && last.dimension == dimension
            && last.x == x
            && last.y == y
            && last.z == z
            && last.window < 0
            && tick > Math.max(last.glass, last.plates);
        switch (step) {
            case CUT:
                return new WindowVisit(owner, team, dimension, x, y, z, tick, -1, -1);
            case ASSEMBLE:
                long first = follows && last.plates < 0 ? last.glass : -1;
                return new WindowVisit(owner, team, dimension, x, y, z, first, tick, -1);
            case DELIVER:
                return new WindowVisit(
                    owner,
                    team,
                    dimension,
                    x,
                    y,
                    z,
                    follows ? last.glass : -1,
                    follows ? last.plates : -1,
                    tick);
            default:
                throw new IllegalArgumentException("No successful hand-off");
        }
    }

    public Status status() {
        if (window < 0) return plates < 0 ? Status.GLASS : glass < 0 ? Status.PLATES : Status.BOTH;
        if (glass < 0) return plates < 0 ? Status.WINDOW : Status.NO_GLASS;
        return plates < 0 ? Status.NO_PLATES : Status.COMPLETE;
    }
}
