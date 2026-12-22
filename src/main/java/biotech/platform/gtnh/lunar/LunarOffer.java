package biotech.platform.gtnh.lunar;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Per-player, transient consent. Neither the world, the player nor an inventory is retained across clicks. */
final class LunarOffer {

    final int slot;
    private final UUID team, plate, host;
    private final String station;
    private final long at;

    LunarOffer(UUID team, UUID plate, UUID host, String station, int slot, long at) {
        this.team = team;
        this.plate = plate;
        this.host = host;
        this.station = station;
        this.slot = slot;
        this.at = at;
    }

    boolean current(UUID team, UUID plate, UUID host, String station, long now) {
        return at >= 0 && now >= at
            && now - at <= 200
            && this.team.equals(team)
            && this.plate.equals(plate)
            && this.host.equals(host)
            && this.station.equals(station);
    }

    static UUID receipt(UUID plate) {
        return UUID.nameUUIDFromBytes(("biotech:home_survey/" + plate).getBytes(StandardCharsets.UTF_8));
    }
}
