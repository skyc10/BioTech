package biotech.core.planet;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** One team roster shared by the ranch and maintenance dock. Every occupied berth remains reserved at sea. */
public final class StellarRanch {

    public static final int VERSION = 1;
    public static final String SUPPLY = "biotech:short_supply";
    public static final String SURVEY = "biotech:long_survey";
    public static final String READY = "biotech:ready";
    public static final String AWAY = "biotech:at_sea";
    public static final String LOST = "biotech:contact_lost";
    public static final String RECALLED = "biotech:recalled";
    public static final String SERVICE = "biotech:maintenance";

    public static final class Berth {

        public final UUID whale;
        public final UUID mission;
        public final String mode;
        public final String state;
        public final long departure;
        public final long due;
        public final long docked;

        public Berth(UUID whale, UUID mission, String mode, String state, long departure, long due, long docked) {
            this.whale = Objects.requireNonNull(whale);
            this.mission = mission;
            this.mode = mode;
            this.state = state;
            this.departure = departure;
            this.due = due;
            this.docked = docked;
        }

        private Berth state(String next) {
            return new Berth(whale, mission, mode, next, departure, due, docked);
        }

        private boolean absent() {
            return AWAY.equals(state) || LOST.equals(state) || RECALLED.equals(state);
        }
    }

    private final UUID team;
    private final int capacity;
    private final long supplyTicks;
    private final long surveyTicks;
    private final Map<UUID, Berth> berths = new LinkedHashMap<>();
    private final Set<UUID> receipts = new LinkedHashSet<>();
    private boolean paying;

    public StellarRanch(UUID team, int capacity, long supplyTicks, long surveyTicks) {
        this.team = Objects.requireNonNull(team);
        if (capacity < 1 || supplyTicks <= 0 || surveyTicks <= supplyTicks) {
            throw new IllegalArgumentException("Invalid berths or voyage times");
        }
        this.capacity = capacity;
        this.supplyTicks = supplyTicks;
        this.surveyTicks = surveyTicks;
    }

    /** Register an existing, serviced vessel verified by the server, never a projected whale. */
    public boolean register(UUID owner, UUID whale) {
        if (paying || !team.equals(owner) || whale == null || berths.containsKey(whale) || berths.size() >= capacity) {
            return false;
        }
        berths.put(whale, new Berth(whale, null, null, READY, 0, 0, 0));
        return true;
    }

    public Berth berth(UUID whale) {
        return berths.get(whale);
    }

    /** Only the selected berth changes. Its relief can sail while another vessel undergoes maintenance. */
    public boolean depart(UUID owner, UUID whale, UUID mission, String mode, long now, BooleanSupplier paySupplies) {
        Berth berth = berths.get(whale);
        if (paying || !team.equals(owner)
            || berth == null
            || !READY.equals(berth.state)
            || mission == null
            || receipts.contains(mission)
            || now < 0) return false;
        long duration = SUPPLY.equals(mode) ? supplyTicks : SURVEY.equals(mode) ? surveyTicks : 0;
        if (duration == 0 || Long.MAX_VALUE - duration < now || !pay(paySupplies)) return false;
        receipts.add(mission);
        berths.put(whale, new Berth(whale, mission, mode, AWAY, now, now + duration, 0));
        return true;
    }

    private boolean pay(BooleanSupplier cost) {
        paying = true;
        try {
            return cost.getAsBoolean();
        } finally {
            paying = false;
        }
    }

    private Berth flight(UUID owner, UUID whale, UUID mission) {
        Berth berth = berths.get(whale);
        if (paying || !team.equals(owner) || berth == null || !berth.absent() || !berth.mission.equals(mission))
            return null;
        return berth;
    }

    public boolean lost(UUID owner, UUID whale, UUID mission) {
        Berth berth = flight(owner, whale, mission);
        if (berth == null || LOST.equals(berth.state)) return false;
        berths.put(whale, berth.state(LOST));
        return true;
    }

    public boolean recall(UUID owner, UUID whale, UUID mission) {
        Berth berth = flight(owner, whale, mission);
        if (berth == null || RECALLED.equals(berth.state)) return false;
        berths.put(whale, berth.state(RECALLED));
        return true;
    }

    /** A due date never proves arrival, grants a planet discovery or creates a shipment. */
    public boolean returned(UUID owner, UUID whale, UUID mission, long now, boolean dockConfirmed) {
        Berth berth = flight(owner, whale, mission);
        if (berth == null || !dockConfirmed
            || now <= berth.departure
            || (now < berth.due && !RECALLED.equals(berth.state))) return false;
        berths.put(whale, new Berth(whale, mission, berth.mode, SERVICE, berth.departure, berth.due, now));
        return true;
    }

    /** Only a completed long mission with a verified field report can hand findings to a research adapter. */
    public boolean surveyed(UUID owner, UUID whale, UUID mission, boolean verifiedReport) {
        Berth berth = berths.get(whale);
        return team.equals(owner) && berth != null
            && SERVICE.equals(berth.state)
            && SURVEY.equals(berth.mode)
            && berth.mission.equals(mission)
            && berth.docked >= berth.due
            && verifiedReport;
    }

    public boolean service(UUID owner, UUID whale, UUID mission, BooleanSupplier consumeParts) {
        Berth berth = berths.get(whale);
        if (paying || !team.equals(owner)
            || berth == null
            || !SERVICE.equals(berth.state)
            || !berth.mission.equals(mission)
            || !pay(consumeParts)) return false;
        berths.put(whale, new Berth(whale, null, null, READY, 0, 0, 0));
        return true;
    }

    /** Direct input to Genesis.Checks. A lost contact and a recall without a docking report both block launch. */
    public Set<UUID> whalesAway() {
        Set<UUID> away = new LinkedHashSet<>();
        for (Berth berth : berths.values()) if (berth.absent()) away.add(berth.whale);
        return Collections.unmodifiableSet(away);
    }

    public List<Berth> berths() {
        return Collections.unmodifiableList(new ArrayList<>(berths.values()));
    }

    public Set<UUID> receipts() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(receipts));
    }

    /** Existing due dates survive balance changes. Reject unknown states rather than implying an empty harbour. */
    public static StellarRanch restore(int version, UUID team, int capacity, long shortTicks, long longTicks,
        Collection<Berth> roster, Collection<UUID> receipts) {
        StellarRanch result = new StellarRanch(team, capacity, shortTicks, longTicks);
        if (version != VERSION || roster.size() > capacity) throw new IllegalArgumentException("Unknown roster");
        for (UUID id : receipts) {
            if (id == null || !result.receipts.add(id)) throw new IllegalArgumentException("Invalid voyage ticket");
        }
        Set<UUID> active = new LinkedHashSet<>();
        for (Berth berth : roster) {
            if (result.berths.put(berth.whale, berth) != null) throw new IllegalArgumentException("Duplicate whale");
            if (READY.equals(berth.state)) {
                if (berth.mission != null || berth.mode != null
                    || berth.departure != 0
                    || berth.due != 0
                    || berth.docked != 0) {
                    throw new IllegalArgumentException("Occupied standby berth");
                }
            } else if ((!berth.absent() && !SERVICE.equals(berth.state))
                || (!SUPPLY.equals(berth.mode) && !SURVEY.equals(berth.mode))
                || !result.receipts.contains(berth.mission)
                || !active.add(berth.mission)
                || berth.departure < 0
                || berth.due <= berth.departure
                || (berth.absent() ? berth.docked != 0 : berth.docked <= berth.departure)) {
                    throw new IllegalArgumentException("Invalid voyage");
                }
        }
        return result;
    }
}
