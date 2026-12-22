package biotech.core.genesis.ark;

import java.util.UUID;

import biotech.core.genesis.Genesis;

/** One transient handover. The server verifies both people and the physical pad again at countersignature. */
public final class Watch {

    public final UUID lead;
    private final UUID team, plan;
    private final long offered;

    private Watch(UUID team, UUID plan, UUID lead, long offered) {
        this.team = team;
        this.plan = plan;
        this.lead = lead;
        this.offered = offered;
    }

    public static Watch offer(Genesis ark, UUID lead, long tick) {
        UUID plan = ark.snapshot().activePlan;
        if (plan == null || lead == null || tick < 0) return null;
        return new Watch(ark.team, plan, lead, tick);
    }

    public boolean accepts(Genesis ark, UUID currentTeam, UUID member, long tick, long duration) {
        return team.equals(currentTeam) && team.equals(ark.team)
            && member != null
            && !lead.equals(member)
            && tick >= offered
            && tick - offered <= duration
            && plan.equals(ark.snapshot().activePlan);
    }
}
