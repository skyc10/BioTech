package biotech.core.planet;

import java.util.Objects;
import java.util.UUID;

/** A project keeps its original site. Each traveller has one independently replaceable return point. */
public final class HomeRoute {

    public static final int VERSION = 1;

    public static final class Site {

        public final String home;
        public final int x, y, z;
        public final long at;

        public Site(String home, int x, int y, int z, long at) {
            this.home = PlanetArchive.key(home);
            if (at < 0) throw new IllegalArgumentException("Invalid home visit");
            this.x = x;
            this.y = y;
            this.z = z;
            this.at = at;
        }
    }

    /** The token alone conveys neither a destination nor an entitlement. The adapter verifies the live session. */
    public static final class Pass {

        public final UUID team, traveller, token;
        public final Site destination;

        public Pass(UUID team, UUID traveller, UUID token, Site destination) {
            this.team = Objects.requireNonNull(team);
            this.traveller = Objects.requireNonNull(traveller);
            this.token = Objects.requireNonNull(token);
            this.destination = Objects.requireNonNull(destination);
        }
    }

    public final UUID project;
    public final Site first;
    public final long studiedAt;

    public HomeRoute(UUID project, long studiedAt, Site first) {
        this.project = Objects.requireNonNull(project);
        this.first = Objects.requireNonNull(first);
        if (studiedAt < 0 || first.at < studiedAt) throw new IllegalArgumentException("Missing home research");
        this.studiedAt = studiedAt;
    }

    /** The selected project can survive a team merge. Its original research and home must still agree. */
    public boolean matches(UUID owner, String home, long research, long now) {
        return project.equals(owner) && first.home.equals(home) && research == studiedAt && first.at <= now;
    }

    public boolean valid(Pass pass) {
        return pass != null && first.home.equals(pass.destination.home) && first.at <= pass.destination.at;
    }

    /** Only the server can supply the preceding record, never a copy sent back by the client. */
    public boolean replace(Pass previous, Pass next) {
        return valid(next) && (previous == null || valid(previous) && next.traveller.equals(previous.traveller)
            && !next.token.equals(previous.token)
            && next.destination.at >= previous.destination.at);
    }

    public Site read(Pass latest, UUID team, UUID actor, UUID token, long now) {
        return valid(latest) && latest.team.equals(team)
            && latest.traveller.equals(actor)
            && latest.token.equals(token)
            && latest.destination.at <= now ? latest.destination : null;
    }
}
