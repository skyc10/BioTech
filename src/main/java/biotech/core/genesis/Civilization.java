package biotech.core.genesis;

import java.util.Collection;
import java.util.Objects;
import java.util.UUID;

import biotech.core.progress.MachineRegistry.Plate;
import biotech.core.progress.TeamProgress;

/** Immutable departure record. The original seed and the home remain under the control of the source world. */
public final class Civilization {

    public final UUID team;
    public final String homeKey;
    public final String destinationKey;
    public final String seedKey;
    public final long completedTick;
    public final Memory firstMachine;
    private final TeamProgress progress;

    public Civilization(UUID team, String homeKey, String destinationKey, String seedKey, long completedTick) {
        this(team, homeKey, destinationKey, seedKey, completedTick, null, null);
    }

    /** The caller reads the team's account and registry on the same logical server tick as ignition. */
    public Civilization(UUID team, String homeKey, String destinationKey, String seedKey, long completedTick,
        TeamProgress progress, Memory firstMachine) {
        this.team = Objects.requireNonNull(team, "team");
        this.homeKey = required(homeKey);
        this.destinationKey = required(destinationKey);
        this.seedKey = required(seedKey);
        if (completedTick < 0 || (progress != null && !progress.active())
            || (firstMachine != null && (!team.equals(firstMachine.team) || firstMachine.firstSeen > completedTick))) {
            throw new IllegalArgumentException("Invalid civilization history");
        }
        this.completedTick = completedTick;
        this.progress = copy(progress);
        this.firstMachine = firstMachine;
    }

    /** A missing account is unknown, never an invented starting species or a fabricated reward balance. */
    public TeamProgress progress() {
        return copy(progress);
    }

    private static TeamProgress copy(TeamProgress account) {
        return account == null ? null
            : new TeamProgress(
                account.species,
                account.points(),
                account.talents(),
                account.milestones(),
                account.story());
    }

    private static String required(String value) {
        if (value == null || value.trim()
            .isEmpty()) throw new IllegalArgumentException("Missing archive value");
        return value;
    }

    /** Museum and unbound machines count. There is no history before the first recorded observation. */
    public static Memory earliest(UUID team, Collection<Plate> records) {
        Plate first = null;
        for (Plate plate : records) {
            if (!plate.team.equals(team)) continue;
            if (first == null || plate.firstSeen < first.firstSeen
                || (plate.firstSeen == first.firstSeen && plate.id.compareTo(first.id) < 0)) {
                first = plate;
            }
        }
        return first == null ? null : new Memory(first.team, first.id, first.name, first.firstSeen, first.units());
    }

    public static final class Memory {

        public final UUID team;
        public final UUID id;
        public final String name;
        public final long firstSeen;
        public final long work;

        public Memory(UUID team, UUID id, String name, long firstSeen, long work) {
            this.team = Objects.requireNonNull(team, "machine team");
            this.id = Objects.requireNonNull(id, "machine ID");
            this.name = required(name);
            if (firstSeen < 0 || work < 0) throw new IllegalArgumentException("Invalid machine record");
            this.firstSeen = firstSeen;
            this.work = work;
        }
    }
}
