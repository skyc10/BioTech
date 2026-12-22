package biotech.core.progress;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import biotech.core.batch.Talent;

/** One team account. Single-player uses the same server-issued team identity. */
public final class TeamProgress {

    public static final String SPECIES = "biotech:platinum_flytrap";
    private static final String FIRST_BATCH = "biotech:first_flytrap_batch";
    private static final String FIRST_BOOSTED = "biotech:first_boosted_flytrap_batch";

    public final String species;
    private int points;
    private final Set<String> talents;
    private final Set<String> milestones;
    private final List<String> story;

    public TeamProgress() {
        this(SPECIES, 0, Collections.emptySet(), Collections.emptySet(), Collections.emptyList());
    }

    /** Keep unrecognized IDs verbatim. Only known talents on the supported species can be used. */
    public TeamProgress(String species, int points, Collection<String> talents, Collection<String> milestones,
        List<String> story) {
        if (species == null || species.isEmpty() || points < 0) {
            throw new IllegalArgumentException("Invalid species or EP");
        }
        this.species = species;
        this.points = points;
        this.talents = new LinkedHashSet<>(talents);
        this.milestones = new LinkedHashSet<>(milestones);
        this.story = Collections.unmodifiableList(new ArrayList<>(story));
    }

    public int points() {
        return points;
    }

    public Set<String> talents() {
        return Collections.unmodifiableSet(talents);
    }

    public Set<String> milestones() {
        return Collections.unmodifiableSet(milestones);
    }

    public List<String> story() {
        return story;
    }

    public boolean active() {
        return SPECIES.equals(species);
    }

    /** Combine without mutating either account. Reject unsupported species and unrepresentable balances. */
    public TeamProgress merged(TeamProgress incoming, int reward, int cost) {
        if (!active() || incoming == null || !incoming.active() || reward <= 0 || cost <= 0) {
            return null;
        }
        List<String> history = new ArrayList<>(story);
        history.addAll(incoming.story);
        TeamProgress result = new TeamProgress(species, 0, talents, milestones, history);
        result.milestones.addAll(incoming.milestones);
        result.talents.addAll(incoming.talents);

        long balance = result.entitlement(reward, cost);
        // Only unit-price histories that reconcile exactly can safely refund a duplicate talent purchase.
        // With two milestones, overlapping claims mean one team's claims are a subset of the other's.
        if (reward != 1 || cost != 1
            || points != entitlement(reward, cost)
            || incoming.points != incoming.entitlement(reward, cost)) {
            boolean overlap = (milestones.contains(FIRST_BATCH) && incoming.milestones.contains(FIRST_BATCH))
                || (milestones.contains(FIRST_BOOSTED) && incoming.milestones.contains(FIRST_BOOSTED));
            long available = overlap ? Math.max(points, incoming.points) : (long) points + incoming.points;
            balance = Math.min(balance, available);
        }
        if (balance > Integer.MAX_VALUE) return null;
        result.points = (int) balance;
        return result;
    }

    private long entitlement(int reward, int cost) {
        int claims = (milestones.contains(FIRST_BATCH) ? 1 : 0) + (milestones.contains(FIRST_BOOSTED) ? 1 : 0);
        int purchases = (learned(Talent.GROWTH) ? 1 : 0) + (learned(Talent.EFFICIENCY) ? 1 : 0);
        return Math.max(0L, (long) claims * reward - (long) purchases * cost);
    }

    /** Trial and normal completion must use this same path. A boosted batch has its own milestone. */
    public boolean award(boolean boosted, int reward) {
        if (!active() || reward <= 0 || reward > Integer.MAX_VALUE - points) {
            return false;
        }
        if (!milestones.add(boosted ? FIRST_BOOSTED : FIRST_BATCH)) {
            return false;
        }
        points += reward;
        return true;
    }

    public boolean learned(Talent talent) {
        return active() && talent != null && talent != Talent.NONE && talents.contains(talent.id);
    }

    /** Changing the expressed talent on a machine is separate and never debits this account. */
    public boolean learn(Talent talent, int cost) {
        if (!active() || talent == null || talent == Talent.NONE || cost <= 0 || cost > points) {
            return false;
        }
        if (!talents.add(talent.id)) {
            return false;
        }
        points -= cost;
        return true;
    }
}
