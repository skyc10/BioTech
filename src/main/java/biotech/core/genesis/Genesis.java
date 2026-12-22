package biotech.core.genesis;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * One team's first ark. The server verifies ownership and supplies live evidence and paid work receipts.
 * Only logical references board the ark. Ground structures, original seeds and world data never move.
 */
public final class Genesis {

    public static final int VERSION = 1;
    public static final String ARK = "biotech:life_ark";
    public static final String OLD_FRIEND = "biotech:we_made_it";
    public static final String ORIGIN = "biotech:where_it_began";
    public static final String LOOP = "biotech:causal_loop";
    public static final String SEED_COPY = "biotech:seed_catalogue_copy";

    public enum Role {

        SERPENT("biotech:world_serpent"),
        VINE("biotech:babel_vine"),
        RANCH("biotech:stellar_ranch"),
        OBSERVER("biotech:thousand_eyes"),
        CROWN("biotech:eternal_corona"),
        WOMB("biotech:cosmic_womb");

        public final String id;

        Role(String id) {
            this.id = id;
        }

        static Role fromId(String id) {
            for (Role role : values()) {
                if (role.id.equals(id)) return role;
            }
            throw new IllegalArgumentException("Unknown ground module " + id);
        }
    }

    /** The stable role and the unique physical instance are separate, including in storage. */
    public static final class Module {

        public final String role;
        public final UUID id;
        public final long builtAt;

        public Module(String role, UUID id, long builtAt) {
            this.role = Objects.requireNonNull(role, "role");
            this.id = Objects.requireNonNull(id, "module");
            if (builtAt < 0) throw new IllegalArgumentException("Negative module completion time");
            this.builtAt = builtAt;
        }
    }

    /** Rebuilt from all team records on the logical server thread. Only ground modules are released on cancel. */
    public static final class Reservations {

        private final Map<UUID, UUID> modules = new HashMap<>();
        private final Set<UUID> plans = new HashSet<>();
        private final Set<UUID> recipients = new HashSet<>();

        private boolean claim(UUID plan, Collection<Module> requested) {
            if (plans.contains(plan)) return false;
            for (Module module : requested) {
                if (modules.containsKey(module.id)) return false;
            }
            plans.add(plan);
            for (Module module : requested) modules.put(module.id, plan);
            return true;
        }

        private void release(UUID plan, Collection<Module> held) {
            for (Module module : held) modules.remove(module.id, plan);
        }

        /** Check every other possible conflict before claiming any of a restored team's six modules. */
        private boolean restore(Genesis ark, UUID pending) {
            if (!Collections.disjoint(plans, ark.cancelled)
                || (ark.universe != null && recipients.contains(ark.universe.id))) return false;
            if (pending != null && !ark.reserve(pending)) return false;
            if (ark.launch != null && !claim(ark.launch, ark.modules.values())) return false;
            plans.addAll(ark.cancelled);
            if (ark.universe != null) recipients.add(ark.universe.id);
            return true;
        }
    }

    /** Current observations only. Exclude all offline or unverified balances from onlineTowerEnergy. */
    public static final class Checks {

        public final Set<UUID> online;
        public final Set<UUID> whalesAway;
        public final boolean routeReady;
        public final boolean ordersVerified;
        public final long solarEnergy;
        public final long onlineTowerEnergy;
        public final long ignitionNeed;
        public final long backupEnergy;
        public final long instrumentNeed;
        public final long pumpNeed;

        public Checks(Collection<UUID> online, Collection<UUID> whalesAway, boolean routeReady, boolean ordersVerified,
            long solarEnergy, long onlineTowerEnergy, long ignitionNeed, long backupEnergy, long instrumentNeed,
            long pumpNeed) {
            if (solarEnergy < 0 || onlineTowerEnergy < 0
                || ignitionNeed <= 0
                || backupEnergy < 0
                || instrumentNeed <= 0
                || pumpNeed <= 0) {
                throw new IllegalArgumentException("Invalid ignition or black start budget");
            }
            this.online = ids(online);
            this.whalesAway = ids(whalesAway);
            this.routeReady = routeReady;
            this.ordersVerified = ordersVerified;
            this.solarEnergy = solarEnergy;
            this.onlineTowerEnergy = onlineTowerEnergy;
            this.ignitionNeed = ignitionNeed;
            this.backupEnergy = backupEnergy;
            this.instrumentNeed = instrumentNeed;
            this.pumpNeed = pumpNeed;
        }
    }

    /** A non-consuming rehearsal. Each deficit and every offline role remains visible independently. */
    public static final class Preview {

        public final Set<String> missing;
        public final Set<String> offline;
        public final Set<UUID> whalesAway;
        public final boolean reserved;
        public final boolean routeReady;
        public final boolean ordersVerified;
        public final long sailDeficit;
        public final long solarUse;
        public final long towerUse;
        public final long ignitionDeficit;
        public final long instrumentDeficit;
        public final long pumpDeficit;

        private Preview(Genesis ark, UUID plan, Checks checks) {
            Set<String> absent = new LinkedHashSet<>();
            Set<String> unloaded = new LinkedHashSet<>();
            for (Role role : Role.values()) {
                Module module = ark.modules.get(role);
                if (module == null) absent.add(role.id);
                else if (!checks.online.contains(module.id)) unloaded.add(role.id);
            }
            missing = Collections.unmodifiableSet(absent);
            offline = Collections.unmodifiableSet(unloaded);
            whalesAway = checks.whalesAway;
            reserved = plan != null && plan.equals(ark.activePlan);
            routeReady = checks.routeReady && online(Role.SERPENT) && online(Role.VINE);
            ordersVerified = checks.ordersVerified && online(Role.OBSERVER);
            sailDeficit = Math.max(0, ark.fullSailSections - ark.arkSections());

            // The crown feeds ignition, and only the unmet load may draw from the towers.
            solarUse = online(Role.CROWN) ? Math.min(checks.solarEnergy, checks.ignitionNeed) : 0;
            towerUse = Math.min(checks.onlineTowerEnergy, checks.ignitionNeed - solarUse);
            ignitionDeficit = checks.ignitionNeed - solarUse - towerUse;

            // Simulate isolation of the main grid. The separate reserve may run only instruments and the fuel pump.
            long instruments = Math.min(checks.backupEnergy, checks.instrumentNeed);
            instrumentDeficit = checks.instrumentNeed - instruments;
            pumpDeficit = Math.max(0, checks.pumpNeed - (checks.backupEnergy - instruments));
        }

        private boolean online(Role role) {
            return !missing.contains(role.id) && !offline.contains(role.id);
        }

        public boolean ready() {
            return reserved && missing.isEmpty()
                && offline.isEmpty()
                && whalesAway.isEmpty()
                && routeReady
                && ordersVerified
                && sailDeficit == 0
                && ignitionDeficit == 0
                && instrumentDeficit == 0
                && pumpDeficit == 0;
        }

        public UUID lastWhale() {
            return whalesAway.size() == 1 ? whalesAway.iterator()
                .next() : null;
        }
    }

    public final UUID team;
    public final long fullSailSections;
    private final Reservations reservations;
    private final Map<Role, Module> modules = new EnumMap<>(Role.class);
    private final Set<UUID> cancelled = new LinkedHashSet<>();
    private long sequence;
    private long woven;
    private long tree;
    private UUID activePlan;
    private UUID launch;
    private Civilization civilization;
    private Universe universe;
    private List<UUID> loadout = Collections.emptyList();

    /** Isolated single-team world. Multiplayer callers share the world reservation index. */
    public Genesis(UUID team, long fullSailSections) {
        this(team, fullSailSections, new Reservations());
    }

    public Genesis(UUID team, long fullSailSections, Reservations reservations) {
        this.team = Objects.requireNonNull(team, "team");
        this.reservations = Objects.requireNonNull(reservations, "reservations");
        if (fullSailSections <= 0) throw new IllegalArgumentException("A whole sail needs at least one section");
        this.fullSailSections = fullSailSections;
    }

    /** One receipt per paid weaving order. Sending a strip to the tree removes it from the ark's supply. */
    public boolean weave(long next, long paidSections, long toDysonTree) {
        if (next <= 0 || next - 1 != sequence
            || paidSections <= 0
            || toDysonTree < 0
            || toDysonTree > paidSections
            || paidSections > Long.MAX_VALUE - woven) return false;
        sequence = next;
        woven += paidSections;
        tree += toDysonTree;
        return true;
    }

    public long treeSections() {
        return tree;
    }

    public long arkSections() {
        return woven - tree - (launch == null ? 0 : fullSailSections);
    }

    public boolean board(Role role, UUID id, long builtAt) {
        if (role == null || id == null
            || builtAt < 0
            || activePlan != null
            || launch != null
            || modules.containsKey(role)) return false;
        for (Module module : modules.values()) {
            if (module.id.equals(id)) return false;
        }
        modules.put(role, new Module(role.id, id, builtAt));
        return true;
    }

    public boolean unboard(Role role, UUID id) {
        Module module = modules.get(role);
        if (activePlan != null || launch != null || module == null || !module.id.equals(id)) return false;
        modules.remove(role);
        return true;
    }

    Module module(Role role) {
        return modules.get(role);
    }

    public boolean reserve(UUID plan) {
        if (plan == null || activePlan != null
            || launch != null
            || cancelled.contains(plan)
            || modules.size() != Role.values().length
            || !reservations.claim(plan, modules.values())) return false;
        activePlan = plan;
        return true;
    }

    public Preview preview(UUID plan, Checks checks) {
        return new Preview(this, plan, checks);
    }

    public boolean cancel(UUID plan) {
        if (plan == null || !plan.equals(activePlan)) return false;
        reservations.release(plan, modules.values());
        cancelled.add(plan);
        activePlan = null;
        return true;
    }

    /** The platform commits the indicated energy against this plan ID together with the successful launch. */
    public boolean ignite(UUID plan, Checks checks, Civilization archive) {
        if (archive == null || !team.equals(archive.team) || !preview(plan, checks).ready()) return false;
        List<UUID> order = new ArrayList<>();
        for (Module module : byCompletion()) {
            if (module.builtAt > archive.completedTick) return false;
            order.add(module.id);
        }
        civilization = archive;
        loadout = Collections.unmodifiableList(order);
        launch = plan;
        activePlan = null;
        // The six references stay with this ark. The ground machines can continue their ordinary work.
        return true;
    }

    /** Replay follows construction time even after the player changes the expedition manifest. */
    public List<Module> byCompletion() {
        List<Module> order = new ArrayList<>(modules.values());
        order.sort(
            Comparator.comparingLong((Module module) -> module.builtAt)
                .thenComparing(module -> module.id));
        return Collections.unmodifiableList(order);
    }

    public List<UUID> loadout() {
        return loadout;
    }

    public boolean rearrange(List<UUID> order) {
        if (launch == null || order == null || order.size() != modules.size()) return false;
        for (Module module : modules.values()) {
            if (!order.contains(module.id)) return false;
        }
        loadout = Collections.unmodifiableList(new ArrayList<>(order));
        return true;
    }

    public Civilization civilization() {
        return civilization;
    }

    public Universe universe() {
        return universe;
    }

    /** Called once the creation inputs for the new simulated universe have been committed. */
    public boolean createUniverse(UUID id, Universe.Cost cost) {
        if (civilization == null || universe != null || id == null || cost == null || !reservations.recipients.add(id))
            return false;
        universe = new Universe(id, cost, 0, 0, false, false);
        return true;
    }

    public boolean advance(long next, long paidWork) {
        if (universe == null) return false;
        Universe updated = universe.advance(next, paidWork);
        if (updated == universe) return false;
        universe = updated;
        return true;
    }

    /** First team acknowledgement only. Individual reading positions belong to the story service. */
    public boolean openLetter(UUID actorTeam) {
        if (!team.equals(actorTeam) || universe == null || !universe.unread()) return false;
        universe = universe.open();
        return true;
    }

    /** One immutable catalogue entry per recipient. The original seed never enters this transaction. */
    public static final class Reply {

        public final UUID recipient;
        public final String kind = SEED_COPY;
        public final String catalogueKey;
        public final boolean sent;

        private Reply(Universe recipient, String catalogueKey) {
            this.recipient = recipient.id;
            this.catalogueKey = catalogueKey;
            sent = recipient.replied;
        }
    }

    /** The draft and the sent receipt are recoverable from the same immutable archive and recipient ID. */
    public Reply reply(UUID actorTeam) {
        if (!team.equals(actorTeam) || universe == null || !universe.opened) return null;
        return new Reply(universe, civilization.seedKey);
    }

    public boolean sendCopy(UUID actorTeam) {
        if (!team.equals(actorTeam) || universe == null || !universe.opened || universe.replied) return false;
        universe = universe.reply();
        return true;
    }

    public Set<String> achievements() {
        Set<String> earned = new LinkedHashSet<>();
        if (civilization != null) earned.add(ARK);
        if (universe != null) {
            if (civilization.firstMachine != null) earned.add(OLD_FRIEND);
            if (universe.opened) earned.add(ORIGIN);
            if (universe.replied) earned.add(LOOP);
        }
        return Collections.unmodifiableSet(earned);
    }

    /** Explicit ending policy for adapters. Neither launch nor reply resets the source world. */
    public boolean retainsWorld() {
        return true;
    }

    private static Set<UUID> ids(Collection<UUID> source) {
        Set<UUID> copy = new LinkedHashSet<>();
        for (UUID id : source) copy.add(Objects.requireNonNull(id, "ID"));
        return Collections.unmodifiableSet(copy);
    }

    /** Stored by the platform. Online balances and outstanding vessels must be checked anew after reload. */
    public static final class Snapshot {

        public final int version;
        public final UUID team;
        public final long fullSailSections;
        public final long sequence;
        public final long woven;
        public final long tree;
        public final List<Module> modules;
        public final Set<UUID> cancelled;
        public final UUID activePlan;
        public final UUID launch;
        public final List<UUID> loadout;
        public final Civilization civilization;
        public final Universe universe;

        public Snapshot(int version, UUID team, long fullSailSections, long sequence, long woven, long tree,
            Collection<Module> modules, Collection<UUID> cancelled, UUID activePlan, UUID launch, List<UUID> loadout,
            Civilization civilization, Universe universe) {
            this.version = version;
            this.team = team;
            this.fullSailSections = fullSailSections;
            this.sequence = sequence;
            this.woven = woven;
            this.tree = tree;
            this.modules = Collections.unmodifiableList(new ArrayList<>(modules));
            this.cancelled = ids(cancelled);
            this.activePlan = activePlan;
            this.launch = launch;
            this.loadout = Collections.unmodifiableList(new ArrayList<>(loadout));
            this.civilization = civilization;
            this.universe = universe;
        }
    }

    public Snapshot snapshot() {
        return new Snapshot(
            VERSION,
            team,
            fullSailSections,
            sequence,
            woven,
            tree,
            modules.values(),
            cancelled,
            activePlan,
            launch,
            loadout,
            civilization,
            universe);
    }

    public static Genesis restore(Snapshot saved) {
        return restore(saved, new Reservations());
    }

    /** Reject contradictory or newer records without changing the source. Keep rejected records in platform storage. */
    public static Genesis restore(Snapshot saved, Reservations reservations) {
        if (saved.version != VERSION) throw new IllegalArgumentException("Unknown genesis format " + saved.version);
        Genesis result = new Genesis(saved.team, saved.fullSailSections, reservations);
        if (saved.sequence < 0 || saved.sequence > saved.woven
            || (saved.woven == 0) != (saved.sequence == 0)
            || saved.tree < 0
            || saved.tree > saved.woven) {
            throw new IllegalArgumentException("Inconsistent sail balances");
        }
        result.sequence = saved.sequence;
        result.woven = saved.woven;
        result.tree = saved.tree;
        for (Module module : saved.modules) {
            if (module == null || !result.board(Role.fromId(module.role), module.id, module.builtAt)) {
                throw new IllegalArgumentException("Duplicate or invalid ground module");
            }
        }
        result.cancelled.addAll(saved.cancelled);
        if (saved.launch != null) {
            if (saved.activePlan != null || saved.cancelled.contains(saved.launch)
                || saved.civilization == null
                || !result.team.equals(saved.civilization.team)
                || result.modules.size() != Role.values().length
                || result.arkSections() < saved.fullSailSections) {
                throw new IllegalArgumentException("Inconsistent ignition record");
            }
            for (Module module : saved.modules) {
                if (module.builtAt > saved.civilization.completedTick) {
                    throw new IllegalArgumentException("Module built after launch");
                }
            }
            result.launch = saved.launch;
            result.civilization = saved.civilization;
            result.universe = saved.universe;
            if (!result.rearrange(saved.loadout)) throw new IllegalArgumentException("Invalid expedition loadout");
        } else if (saved.civilization != null || saved.universe != null || !saved.loadout.isEmpty()) {
            throw new IllegalArgumentException("Unexpected pre-launch archive");
        }
        // Claim shared resources last so a malformed save never leaves a half-reserved group behind.
        if (!reservations.restore(result, saved.activePlan)) {
            throw new IllegalArgumentException("Conflicting ignition plan, ground module or universe");
        }
        return result;
    }
}
