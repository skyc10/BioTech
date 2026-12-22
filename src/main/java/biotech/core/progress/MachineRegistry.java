package biotech.core.progress;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Authoritative mechanical histories. An item carries the plate ID, never the history or its ownership. */
public final class MachineRegistry {

    private final Map<UUID, Plate> plates = new LinkedHashMap<>();
    private final Map<UUID, UUID> occupied = new HashMap<>();

    public static final class Plate {

        public final UUID id;
        public final UUID team;
        public final String name;
        public final long firstSeen;
        private final List<String> locations;
        private UUID host;
        private long units;
        private long lastSequence;

        private Plate(UUID id, UUID team, UUID host, String name, long firstSeen, long units, long sequence,
            List<String> locations) {
            this.id = id;
            this.team = team;
            this.host = host;
            this.name = name;
            this.firstSeen = firstSeen;
            this.units = units;
            this.lastSequence = sequence;
            this.locations = new ArrayList<>(locations);
        }

        public UUID host() {
            return host;
        }

        public long units() {
            return units;
        }

        /** Check the full order before charging or dispensing. The sequence never exceeds the unit count. */
        public boolean canCredit(int count) {
            return count > 0 && units <= Long.MAX_VALUE - count;
        }

        public long lastSequence() {
            return lastSequence;
        }

        public List<String> locations() {
            return Collections.unmodifiableList(locations);
        }

        private boolean boundTo(UUID team, UUID host) {
            return this.team.equals(team) && this.host != null && this.host.equals(host);
        }

        private boolean at(String location) {
            return location != null && location.equals(locations.get(locations.size() - 1));
        }

        private Plate withOwner(UUID owner) {
            return new Plate(id, owner, host, name, firstSeen, units, lastSequence, locations);
        }
    }

    public Plate plate(UUID id) {
        return plates.get(id);
    }

    public Collection<Plate> entries() {
        return Collections.unmodifiableCollection(plates.values());
    }

    /** A team merger changes ownership, never the active host, last location or the next valid work sequence. */
    public void transferTeam(UUID consumed, UUID surviving) {
        if (consumed == null || surviving == null || consumed.equals(surviving)) {
            throw new IllegalArgumentException("Invalid team transfer");
        }
        plates.replaceAll((id, plate) -> consumed.equals(plate.team) ? plate.withOwner(surviving) : plate);
    }

    /** Restore trusted world data only. Duplicate bindings or impossible counters invalidate the save. */
    public void restore(UUID id, UUID team, UUID host, String name, long firstSeen, long units, long sequence,
        List<String> locations) {
        if (id == null || team == null
            || plates.containsKey(id)
            || occupied.containsKey(host)
            || blank(name)
            || firstSeen < 0
            || sequence < 0
            || units < sequence
            || (units == 0) != (sequence == 0)
            || locations.isEmpty()
            || locations.stream()
                .anyMatch(MachineRegistry::blank)) {
            throw new IllegalArgumentException("Invalid plate or duplicate host: " + id);
        }
        plates.put(id, new Plate(id, team, host, name, firstSeen, units, sequence, locations));
        if (host != null) {
            occupied.put(host, id);
        }
    }

    /** Only a null ID may create a record. Rebinding never trusts a carried nickname or registration time. */
    public UUID bind(UUID id, UUID team, UUID host, String nickname, String location, long registeredAt) {
        if (team == null || host == null || blank(location)) {
            return null;
        }
        if (id == null) {
            if (occupied.containsKey(host) || blank(nickname) || registeredAt < 0) {
                return null;
            }
            UUID fresh = UUID.randomUUID();
            restore(fresh, team, host, nickname, registeredAt, 0, 0, Collections.singletonList(location));
            return fresh;
        }

        Plate plate = plates.get(id);
        if (plate == null || !plate.team.equals(team)) {
            return null;
        }
        boolean samePlace = plate.at(location);
        if (plate.host != null) {
            return host.equals(plate.host) && samePlace ? id : null;
        }
        if (occupied.containsKey(host)) {
            return null;
        }
        plate.host = host;
        occupied.put(host, id);
        if (!samePlace) {
            plate.locations.add(location);
        }
        return id;
    }

    public boolean bound(UUID id, UUID team, UUID host) {
        Plate plate = plates.get(id);
        return plate != null && plate.boundTo(team, host);
    }

    /** Only the last registered position is live. A copied host ID at an earlier or different position is inert. */
    public boolean bound(UUID id, UUID team, UUID host, String location) {
        Plate plate = plates.get(id);
        return plate != null && plate.boundTo(team, host) && plate.at(location);
    }

    public boolean unbind(UUID id, UUID team, UUID host) {
        if (!bound(id, team, host)) {
            return false;
        }
        plates.get(id).host = null;
        occupied.remove(host);
        return true;
    }

    /** A single host can complete only the next job. A cancelled job does not consume its sequence number. */
    public boolean work(UUID id, UUID team, UUID host, long sequence, int units) {
        if (!bound(id, team, host) || sequence <= 0) {
            return false;
        }
        Plate plate = plates.get(id);
        if (sequence - 1 != plate.lastSequence || !plate.canCredit(units)) {
            return false;
        }
        plate.units += units;
        plate.lastSequence = sequence;
        return true;
    }

    private static boolean blank(String text) {
        return text == null || text.trim()
            .isEmpty();
    }
}
