package biotech.presentation.genesis;

import biotech.core.genesis.Civilization;
import biotech.core.genesis.Genesis;
import biotech.core.genesis.Universe;
import biotech.core.genesis.ark.LaunchPad;
import biotech.core.progress.TeamProgress;

/** Team-facing facts only. Neither player names, booking IDs nor the status of private correspondence leave the ark. */
public final class ArkHistory {

    public final long treeSections, arkSections;
    public final boolean reserved;
    public final int cancellations;
    public final Departure departure;
    public final boolean created, oldFriend;
    public final long paidWork, totalWork, nextCost;

    public ArkHistory(Genesis ark) {
        Genesis.Snapshot state = ark.snapshot();
        treeSections = ark.treeSections();
        arkSections = ark.arkSections();
        reserved = state.activePlan != null;
        cancellations = state.cancelled.size();
        departure = state.civilization == null ? null : new Departure(state.civilization);
        Universe universe = state.universe;
        created = universe != null;
        oldFriend = ark.achievements()
            .contains(Genesis.OLD_FRIEND);
        paidWork = created ? universe.work : 0;
        totalWork = created ? universe.cost.total : 0;
        nextCost = created ? LaunchPad.nextCost(universe) : 0;
    }

    /** A historical balance is never a spendable account. Missing legacy evidence stays absent. */
    public static final class Departure {

        public final long when;
        public final String seed;
        public final Integer points, talents;
        public final Long firstSeen, work;

        private Departure(Civilization home) {
            when = home.completedTick;
            seed = home.seedKey;
            TeamProgress account = home.progress();
            points = account == null ? null : account.points();
            talents = account == null ? null
                : account.talents()
                    .size();
            firstSeen = home.firstMachine == null ? null : home.firstMachine.firstSeen;
            work = home.firstMachine == null ? null : home.firstMachine.work;
        }
    }
}
