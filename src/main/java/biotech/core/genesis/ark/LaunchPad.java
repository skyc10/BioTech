package biotech.core.genesis.ark;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import biotech.core.genesis.Genesis;
import biotech.core.genesis.Genesis.Checks;
import biotech.core.genesis.Genesis.Module;
import biotech.core.genesis.Genesis.Role;
import biotech.core.genesis.Genesis.Snapshot;
import biotech.core.genesis.Universe;

/** Six fixed berths around the ark. Their observed identities, ownership and balances come from the server. */
public final class LaunchPad {

    public static final List<LaunchPad> BERTHS = Collections.unmodifiableList(
        Arrays.asList(
            new LaunchPad(Role.SERPENT, -1, -1),
            new LaunchPad(Role.VINE, 1, -1),
            new LaunchPad(Role.RANCH, -1, 0),
            new LaunchPad(Role.OBSERVER, 1, 0),
            new LaunchPad(Role.CROWN, -1, 1),
            new LaunchPad(Role.WOMB, 1, 1)));

    public final Role role;
    public final int x, z;

    private LaunchPad(Role role, int x, int z) {
        this.role = role;
        this.x = x;
        this.z = z;
    }

    /** A failed rehearsal must leave neither a partial booking nor a fictitious cancelled plan in the archive. */
    public static boolean rehearse(Genesis ark, UUID plan, Map<Role, UUID> observed, long time, Checks checks) {
        Snapshot state = ark.snapshot();
        if (state.launch != null || state.activePlan != null
            || !state.modules.isEmpty()
            || observed.size() != BERTHS.size()
            || checks == null
            || time < 0
            || plan == null) return false;
        Genesis trial = Genesis.restore(state);
        if (!book(trial, plan, observed, time) || !trial.preview(plan, checks)
            .ready()) return false;
        // The private rehearsal cannot detect another team's claim. Acquire the real world lease last.
        if (book(ark, plan, observed, time)) return true;
        unboard(ark);
        return false;
    }

    private static boolean book(Genesis ark, UUID plan, Map<Role, UUID> observed, long time) {
        for (LaunchPad berth : BERTHS) {
            if (!ark.board(berth.role, observed.get(berth.role), time)) return false;
        }
        return ark.reserve(plan);
    }

    /** A second pad with the same six roles is not the pad which passed rehearsal. */
    public static boolean matches(Genesis ark, Map<Role, UUID> observed) {
        Snapshot state = ark.snapshot();
        if (state.activePlan == null || observed.size() != BERTHS.size() || state.modules.size() != BERTHS.size())
            return false;
        for (LaunchPad berth : BERTHS) {
            boolean present = false;
            for (Module module : state.modules) {
                if (module.role.equals(berth.role.id) && module.id.equals(observed.get(berth.role))) present = true;
            }
            if (!present) return false;
        }
        return true;
    }

    /** The owning team can release a reservation even after a berth has been dismantled. The sail stays paid. */
    public static boolean cancel(Genesis ark, UUID plan) {
        if (!ark.cancel(plan)) return false;
        unboard(ark);
        return true;
    }

    private static void unboard(Genesis ark) {
        for (Module module : ark.byCompletion()) {
            for (LaunchPad berth : BERTHS) {
                if (module.role.equals(berth.role.id)) ark.unboard(berth.role, module.id);
            }
        }
    }

    /** Charge only the missing part of the next era, always using the original universe's price schedule. */
    public static long nextCost(Universe universe) {
        Universe.Cost cost = universe.cost;
        if (universe.work < cost.steam) return cost.steam - universe.work;
        if (universe.work < cost.steam + cost.electricity) return cost.steam + cost.electricity - universe.work;
        if (universe.work < cost.total - cost.design) return cost.total - cost.design - universe.work;
        return cost.total - universe.work;
    }
}
