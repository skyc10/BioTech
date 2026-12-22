package biotech.core.symbiosis;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntSupplier;

import biotech.core.batch.BatchRules;
import biotech.core.batch.Talent;
import biotech.core.batch.WorkOrder;
import biotech.core.progress.TeamProgress;

/** World-wide membership index. Machine UUIDs are controller identities, including machines with no organ. */
public final class ColonyExpressions {

    public static final int VERSION = 1;

    /** An immutable revision. The server supplies the owner's account and unlocked capacity. */
    public static final class Colony {

        public final UUID team;
        public final UUID id;
        public final int capacity;
        public final Expression.Blueprint settings;

        public Colony(UUID team, UUID id, int capacity, Expression.Blueprint settings) {
            if (team == null || id == null
                || settings == null
                || Expression.cost(Talent.fromId(settings.mainId), Expression.SYMBIOSIS.equals(settings.supportId))
                    > capacity) {
                throw new IllegalArgumentException("Invalid colony settings");
            }
            this.team = team;
            this.id = id;
            this.capacity = capacity;
            this.settings = settings;
        }

        private Colony withOwner(UUID owner) {
            return new Colony(owner, id, capacity, settings);
        }
    }

    private static final class Membership {

        private final UUID colony;

        private Membership(UUID colony) {
            this.colony = colony;
        }
    }

    /** Short-lived server preflight. Moving out and back or changing settings invalidates uncharged quotes. */
    public static final class Quote {

        public final UUID machine;
        public final Colony colony;
        public final Expression.Supply supply;
        private final Membership membership;
        private boolean used;

        private Quote(UUID machine, Colony colony, Membership membership, Expression.Supply supply) {
            this.machine = machine;
            this.colony = colony;
            this.membership = membership;
            this.supply = supply;
        }
    }

    /** Persist the charged revision alongside the existing WorkOrder. Never look up today's settings on reload. */
    public static final class Frozen {

        public final UUID machine;
        public final Colony colony;
        public final UUID orderId;
        public final int cachedLeaves;
        private final WorkOrder order;

        public Frozen(UUID machine, Colony colony, WorkOrder order, int cachedLeaves) {
            if (machine == null || colony == null
                || order == null
                || cachedLeaves < 0
                || cachedLeaves > order.plan.additives
                || order.plan.talent != Talent.fromId(colony.settings.mainId)
                || finished(order)) {
                throw new IllegalArgumentException("Mismatched colony order");
            }
            boolean support = Expression.SYMBIOSIS.equals(colony.settings.supportId);
            if (!support && cachedLeaves > 0) {
                throw new IllegalArgumentException("Invalid cache debit");
            }
            this.machine = machine;
            this.colony = colony;
            this.order = order;
            this.orderId = order.id;
            this.cachedLeaves = cachedLeaves;
        }

        /** A transfer can occur between the final accepted item and settlement. Keep that exact order instance. */
        private Frozen(Frozen prior, UUID owner) {
            machine = prior.machine;
            colony = prior.colony.withOwner(owner);
            order = prior.order;
            orderId = prior.orderId;
            cachedLeaves = prior.cachedLeaves;
        }
    }

    private final Map<UUID, Colony> colonies = new LinkedHashMap<>();
    private final Map<UUID, Membership> members = new LinkedHashMap<>();
    private final Map<UUID, Frozen> running = new LinkedHashMap<>();
    private final Map<UUID, UUID> orders = new LinkedHashMap<>();
    private boolean charging;

    private static boolean finished(WorkOrder order) {
        return order.stage() == WorkOrder.Stage.DELIVERED || order.stage() == WorkOrder.Stage.CANCELLED;
    }

    /** Use the controller's restored order instance when constructing Frozen. No new payments occur on load. */
    public static ColonyExpressions restore(int version, Collection<Colony> colonies, Map<UUID, UUID> members,
        Collection<Frozen> running) {
        if (version != VERSION || colonies == null || members == null || running == null) {
            throw new IllegalArgumentException("Unsupported or incomplete colony record");
        }
        ColonyExpressions result = new ColonyExpressions();
        for (Colony colony : colonies) {
            if (colony == null || result.colonies.putIfAbsent(colony.id, colony) != null) {
                throw new IllegalArgumentException("Missing or repeated colony");
            }
        }
        members.forEach((machine, colony) -> {
            if (machine == null || !result.colonies.containsKey(colony)
                || result.members.putIfAbsent(machine, new Membership(colony)) != null) {
                throw new IllegalArgumentException("Orphaned or repeated membership");
            }
        });
        for (Frozen batch : running) {
            if (batch == null || finished(batch.order)
                || !result.owned(batch.colony.team, batch.colony.id)
                || !result.owned(batch.colony.team, result.colony(batch.machine))
                || result.running.putIfAbsent(batch.machine, batch) != null
                || result.orders.putIfAbsent(batch.orderId, batch.machine) != null) {
                throw new IllegalArgumentException("Foreign or repeated colony order");
            }
        }
        return result;
    }

    public Collection<Colony> colonies() {
        return Collections.unmodifiableList(new ArrayList<>(colonies.values()));
    }

    public Map<UUID, UUID> memberships() {
        Map<UUID, UUID> result = new LinkedHashMap<>();
        members.forEach((machine, binding) -> result.put(machine, binding.colony));
        return Collections.unmodifiableMap(result);
    }

    public Collection<Frozen> running() {
        return Collections.unmodifiableList(new ArrayList<>(running.values()));
    }

    public UUID colony(UUID machine) {
        Membership membership = members.get(machine);
        return membership == null ? null : membership.colony;
    }

    private boolean owned(UUID team, UUID colony) {
        Colony current = colonies.get(colony);
        return current != null && current.team.equals(team);
    }

    /**
     * Called by the authenticated team merger. Reissue the consumed team's revisions to expire unpaid quotes.
     * Paid orders retain their own settings even if the machine moved or the colony was retuned in the meantime.
     */
    public boolean transferTeam(UUID consumed, UUID surviving) {
        if (charging || consumed == null || surviving == null || consumed.equals(surviving)) return false;
        boolean changed = false;
        for (Map.Entry<UUID, Colony> entry : colonies.entrySet()) {
            Colony colony = entry.getValue();
            if (consumed.equals(colony.team)) {
                entry.setValue(colony.withOwner(surviving));
                changed = true;
            }
        }
        if (changed) {
            running
                .replaceAll((id, batch) -> consumed.equals(batch.colony.team) ? new Frozen(batch, surviving) : batch);
        }
        return changed;
    }

    /** Create or replace a selection. The immutable earlier revision stays attached to all orders that used it. */
    public boolean configure(UUID team, UUID id, TeamProgress account, int capacity, Expression.Blueprint settings) {
        if (charging || (colonies.containsKey(id) && !owned(team, id))) return false;
        Colony replacement = new Colony(team, id, capacity, settings);
        settings.apply(account, capacity);
        colonies.put(id, replacement);
        return true;
    }

    /**
     * The server passes the controller's actual team. Null previous means join, null next means leave.
     * Moving a live machine between owned colonies is safe. Unassigning it waits for settlement.
     */
    public boolean move(UUID team, UUID machine, UUID previous, UUID next) {
        if (charging || team == null || machine == null) return false;
        if (previous == null) {
            if (members.containsKey(machine)) return false;
        } else if (!previous.equals(colony(machine)) || !owned(team, previous)) return false;
        if (next == null) {
            if (previous == null || running.containsKey(machine)) return false;
            members.remove(machine);
        } else {
            if (!owned(team, next) || next.equals(previous)) return false;
            members.put(machine, new Membership(next));
        }
        return true;
    }

    public Quote quote(UUID team, UUID machine, TeamProgress account, BatchRules rules, int baseTicks, long basePower,
        int units, int localLeaves, IntSupplier cache, int parallelLimit, boolean hasOrgan, boolean spareTail,
        boolean highPriority) {
        if (charging || running.containsKey(machine) || !owned(team, colony(machine))) return null;
        Membership binding = members.get(machine);
        Colony current = colonies.get(binding.colony);
        Expression expression = current.settings.apply(account, current.capacity);
        Expression.Supply supply = expression.planWithCache(
            rules,
            baseTicks,
            basePower,
            units,
            localLeaves,
            cache,
            parallelLimit,
            hasOrgan,
            spareTail,
            highPriority);
        return new Quote(machine, current, binding, supply);
    }

    @FunctionalInterface
    public interface Charge {

        /** Validate and debit this order's exact local and cached costs atomically, on the logical server. */
        boolean consume(UUID order, Quote quote);
    }

    /**
     * The platform rolls the actual result once. Publish the order only after all inputs are paid.
     * A stale quote, occupied machine or reused in-flight order ID is rejected before the callback.
     */
    public WorkOrder begin(Quote quote, UUID orderId, int rolled, Charge charge) {
        if (charging || quote == null
            || orderId == null
            || rolled < 0
            || quote.used
            || charge == null
            || quote.membership != members.get(quote.machine)
            || quote.colony != colonies.get(quote.colony.id)
            || running.containsKey(quote.machine)
            || orders.containsKey(orderId)) return null;
        WorkOrder order = WorkOrder.start(orderId, quote.supply.plan, rolled);
        Frozen batch = new Frozen(quote.machine, quote.colony, order, quote.supply.cached);
        quote.used = true;
        charging = true;
        try {
            if (!charge.consume(orderId, quote)) return null;
            // Supersede all other quotes from the same preflight window, even after this order settles.
            members.put(quote.machine, new Membership(quote.colony.id));
            running.put(quote.machine, batch);
            orders.put(orderId, quote.machine);
            return order;
        } finally {
            charging = false;
        }
    }

    public Frozen active(UUID team, UUID machine) {
        Frozen batch = running.get(machine);
        return batch != null && batch.colony.team.equals(team) ? batch : null;
    }

    /** The original order must finish or be canceled. Frozen and partially delivered orders keep the lock. */
    public boolean settle(UUID team, UUID machine, WorkOrder order) {
        if (charging) return false;
        Frozen batch = active(team, machine);
        if (batch == null || order != batch.order || !finished(order)) return false;
        running.remove(machine);
        orders.remove(order.id);
        return true;
    }
}
