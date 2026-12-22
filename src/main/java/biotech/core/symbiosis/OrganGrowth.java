package biotech.core.symbiosis;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import biotech.core.batch.WorkOrder;
import biotech.core.progress.MachineRegistry;
import biotech.core.progress.MachineRegistry.Plate;
import biotech.core.symbiosis.OrganRules.Frame;
import biotech.core.symbiosis.OrganRules.Stage;

/**
 * Server-side extension of one MachineRegistry. That registry alone owns bindings and delivered work.
 * One slot is the original controller's host UUID. A future garden supplies a separate host UUID per slot.
 */
public final class OrganGrowth {

    public static final int VERSION = 1;

    /** Versioned supplement to a real plate. Configuration blueprints never include this record. */
    public static final class State {

        public final int version;
        public final UUID plate;
        public final String family;
        public final String frame;
        public final String stage;
        public final Set<String> achievements;
        public final UUID display;

        public State(int version, UUID plate, String family, String frame, String stage,
            Collection<String> achievements, UUID display) {
            if (version != VERSION || plate == null
                || OrganRules.blank(family)
                || OrganRules.blank(frame)
                || OrganRules.blank(stage)
                || achievements == null
                || achievements.stream()
                    .anyMatch(OrganRules::blank)) {
                throw new IllegalArgumentException("Invalid organ record");
            }
            this.version = version;
            this.plate = plate;
            this.family = family;
            this.frame = frame;
            this.stage = stage;
            Set<String> earned = new LinkedHashSet<>(achievements);
            if (earned.size() != achievements.size()) throw new IllegalArgumentException("Repeated organ achievement");
            this.achievements = Collections.unmodifiableSet(earned);
            this.display = display;
        }

        private State withDisplay(UUID exhibit) {
            return new State(version, plate, family, frame, stage, achievements, exhibit);
        }
    }

    /** The server resolves this physical position from a loaded slot and validates machine compatibility. */
    public static final class Slot {

        public final UUID plate;
        public final UUID host;
        public final String location;

        public Slot(UUID plate, UUID host, String location) {
            if (plate == null || host == null || OrganRules.blank(location)) {
                throw new IllegalArgumentException("Missing physical organ binding");
            }
            this.plate = plate;
            this.host = host;
            this.location = location;
        }
    }

    public static final class Progress {

        public final long work;
        public final long experience;
        public final long excess;
        public final int bonusPercent;
        public final Stage breakthrough;

        private Progress(OrganRules rules, State state, Stage stage, long work) {
            this.work = work;
            long total = work;
            for (String id : state.achievements) {
                long credit = rules.achievements.getOrDefault(id, 0L);
                total += Math.min(Long.MAX_VALUE - total, credit);
            }
            experience = total;
            long threshold = stage.maxBonusPercent * rules.workPerPercent;
            excess = Math.max(0, experience - threshold);
            bonusPercent = (int) Math.min(stage.maxBonusPercent, experience / rules.workPerPercent);
            breakthrough = experience >= threshold && state.display == null ? rules.next(stage) : null;
        }
    }

    @FunctionalInterface
    public interface Payment {

        /** The server atomically debits this exact material cost, using (plate, targetStage) as the receipt key. */
        boolean consume(UUID plate, String targetStage, String material, int amount);
    }

    private final MachineRegistry machines;
    private final OrganRules rules;
    private final Map<UUID, State> records = new LinkedHashMap<>();
    private boolean paying;

    public OrganGrowth(MachineRegistry machines, OrganRules rules) {
        if (machines == null || rules == null) throw new IllegalArgumentException("Missing registry or rules");
        this.machines = machines;
        this.rules = rules;
    }

    /** Attach only to an actual machine. Reapplying a template cannot create a plate or copy a veteran's growth. */
    public boolean track(UUID team, UUID plate, String family, Frame frame) {
        if (paying || !owned(team, plate) || records.containsKey(plate) || frame == null || OrganRules.blank(family)) {
            return false;
        }
        String first = rules.stages.get(0).id;
        records.put(plate, new State(VERSION, plate, family, frame.id, first, Collections.emptySet(), null));
        return true;
    }

    /** Called only after the server transfers the old plate to a compatible replacement in this idle slot. */
    public boolean replaceFrame(UUID team, Slot slot, Frame replacement) {
        State state = live(team, slot);
        if (paying || state == null
            || replacement == null
            || replacement.id.equals(state.frame)
            || progress(team, state.plate) == null) return false;
        records.put(
            state.plate,
            new State(VERSION, state.plate, state.family, replacement.id, state.stage, state.achievements, null));
        return true;
    }

    /** Load registry records first. Unknown frame and stage IDs are retained but cannot contribute. */
    public void restore(State state) {
        Plate plate = state == null ? null : machines.plate(state.plate);
        if (paying || plate == null
            || records.containsKey(state.plate)
            || (state.display != null && !state.display.equals(plate.host()))) {
            throw new IllegalArgumentException("Unregistered, duplicate or unbound exhibit");
        }
        // Paid tiers survive balance changes, but a plate that never worked cannot have earned a known bonus.
        if (plate.units() == 0) {
            Stage stage = rules.find(state.stage);
            if ((stage != null && stage != rules.stages.get(0))
                || !Collections.disjoint(state.achievements, rules.achievements.keySet())) {
                throw new IllegalArgumentException("Growth credit without delivered work");
            }
        }
        records.put(state.plate, state);
    }

    public State state(UUID plate) {
        return records.get(plate);
    }

    boolean owned(UUID team, UUID plate) {
        Plate known = machines.plate(plate);
        return known != null && known.team.equals(team);
    }

    State live(UUID team, Slot slot) {
        if (slot == null || !machines.bound(slot.plate, team, slot.host, slot.location)) return null;
        State state = records.get(slot.plate);
        return state == null || state.display != null ? null : state;
    }

    /** Uses current registry ownership after team mergers and never credits the same work a second time. */
    public Progress progress(UUID team, UUID plate) {
        State state = records.get(plate);
        if (state == null || !owned(team, plate) || Frame.find(state.frame) == null) return null;
        Stage stage = rules.find(state.stage);
        return stage == null ? null
            : new Progress(
                rules,
                state,
                stage,
                machines.plate(plate)
                    .units());
    }

    /**
     * Optional guarded entry to the existing registry commit. Use once at delivery, with the original slot and
     * sequence persisted at charge time. For a P1 machine that already calls MachineRegistry.work, read progress
     * directly instead, since both paths share that counter.
     */
    public boolean commit(UUID team, Slot chargedSlot, long sequence, WorkOrder order) {
        State state = live(team, chargedSlot);
        return !paying && state != null
            && order != null
            && order.plan.hasOrgan
            && order.stage() == WorkOrder.Stage.DELIVERED
            && progress(team, state.plate) != null
            && machines.work(state.plate, team, chargedSlot.host, sequence, order.plan.units);
    }

    /** The authoritative achievement listener supplies a confirmed event for this working machine. */
    public boolean achieve(UUID team, Slot slot, String event) {
        State state = live(team, slot);
        if (paying || state == null
            || !rules.achievements.containsKey(event)
            || state.achievements.contains(event)
            || progress(team, state.plate) == null
            || machines.plate(state.plate)
                .units() == 0)
            return false;
        Set<String> earned = new LinkedHashSet<>(state.achievements);
        earned.add(event);
        records.put(state.plate, new State(VERSION, state.plate, state.family, state.frame, state.stage, earned, null));
        return true;
    }

    public boolean advance(UUID team, Slot slot, String expectedStage, Payment payment) {
        State state = live(team, slot);
        if (paying || state == null || payment == null) return false;
        Progress current = progress(team, state.plate);
        Stage target = current == null ? null : current.breakthrough;
        if (target == null || !target.id.equals(expectedStage)) return false;
        State advanced = new State(
            VERSION,
            state.plate,
            state.family,
            state.frame,
            target.id,
            state.achievements,
            null);
        paying = true;
        try {
            if (!payment.consume(state.plate, target.id, target.material, target.amount)) return false;
            records.put(state.plate, advanced);
            return true;
        } finally {
            paying = false;
        }
    }

    /** Detach the production slot first. Reserve the exhibit in the same registry so a copy cannot bind elsewhere. */
    public boolean retire(UUID team, Slot exhibit) {
        if (paying || exhibit == null || !owned(team, exhibit.plate)) return false;
        State state = records.get(exhibit.plate);
        if (state == null || state.display != null
            || machines.plate(state.plate)
                .host() != null)
            return false;
        if (machines.bind(state.plate, team, exhibit.host, null, exhibit.location, 0) == null) return false;
        records.put(state.plate, state.withDisplay(exhibit.host));
        return true;
    }

    public boolean withdraw(UUID team, Slot exhibit) {
        if (paying || exhibit == null || !machines.bound(exhibit.plate, team, exhibit.host, exhibit.location)) {
            return false;
        }
        State state = records.get(exhibit.plate);
        if (state == null || !exhibit.host.equals(state.display)) return false;
        if (!machines.unbind(state.plate, team, exhibit.host)) return false;
        records.put(state.plate, state.withDisplay(null));
        return true;
    }

    /**
     * A same-family performance estimate in hundredths. Keep precision through sorting and weight application,
     * then apply the host's whole-point cap. This value never modifies recipe eligibility, voltage or P1 discounts.
     */
    public long performanceHundredths(UUID team, String family, int slots, int hostCap, Slot... installed) {
        if (team == null || OrganRules.blank(family)
            || slots < 1
            || slots > OrganRules.MAX_SLOTS
            || hostCap < 0
            || installed == null
            || installed.length > slots) {
            throw new IllegalArgumentException("Invalid host capacity or slot count");
        }
        Set<UUID> plates = new HashSet<>();
        long[] scores = new long[installed.length];
        for (int i = 0; i < installed.length; i++) {
            State state = live(team, installed[i]);
            if (state == null || !family.equals(state.family) || !plates.add(state.plate)) {
                throw new IllegalArgumentException("Inactive, incompatible or repeated organ");
            }
            Progress current = progress(team, state.plate);
            if (current == null) throw new IllegalArgumentException("Unknown frame or stage");
            scores[i] = Frame.find(state.frame).base * (100L + current.bonusPercent);
        }
        Arrays.sort(scores);
        long total = 0;
        for (int rank = 0; rank < scores.length; rank++) {
            total += scores[scores.length - 1 - rank] * OrganRules.weight(rank);
        }
        return Math.min(hostCap * 100L, total / 100);
    }
}
