package biotech.core.genesis;

import java.util.Objects;
import java.util.UUID;

/** Immutable culture dish. Only a paid work receipt advances it. No elapsed real time or loaded dimension is needed. */
public final class Universe {

    public static final String CREATED = "biotech:universe_created";
    public static final String STEAM = "biotech:steam";
    public static final String ELECTRICITY = "biotech:electricity";
    public static final String STORAGE = "biotech:digital_storage";
    public static final String DESIGN = "biotech:life_technology";
    public static final String NEW_EVE = "biotech:new_eve";

    public static final class Cost {

        public final long steam;
        public final long electricity;
        public final long storage;
        public final long design;
        public final long total;

        /** Incremental costs are fixed when creation is paid for. Reject an unrepresentable lifetime total. */
        public Cost(long steam, long electricity, long storage, long design) {
            if (steam <= 0 || electricity <= 0 || storage <= 0 || design <= 0) {
                throw new IllegalArgumentException("Each era requires positive work");
            }
            this.steam = steam;
            this.electricity = electricity;
            this.storage = storage;
            this.design = design;
            total = Math.addExact(Math.addExact(steam, electricity), Math.addExact(storage, design));
        }
    }

    public final UUID id;
    public final Cost cost;
    public final long sequence;
    public final long work;
    public final boolean opened;
    public final boolean replied;

    /** Stored as part of the owning Genesis snapshot. An unopened message can never have a reply. */
    public Universe(UUID id, Cost cost, long sequence, long work, boolean opened, boolean replied) {
        this.id = Objects.requireNonNull(id, "universe");
        this.cost = Objects.requireNonNull(cost, "cost");
        if (sequence < 0 || work < sequence
            || (work == 0) != (sequence == 0)
            || work > cost.total
            || (opened && work != cost.total)
            || (replied && !opened)) {
            throw new IllegalArgumentException("Invalid universe progress");
        }
        this.sequence = sequence;
        this.work = work;
        this.opened = opened;
        this.replied = replied;
    }

    public String stage() {
        if (replied) return NEW_EVE;
        if (work == cost.total) return DESIGN;
        if (work >= cost.total - cost.design) return STORAGE;
        if (work >= cost.steam + cost.electricity) return ELECTRICITY;
        return work >= cost.steam ? STEAM : CREATED;
    }

    public boolean unread() {
        return work == cost.total && !opened;
    }

    Universe advance(long next, long paid) {
        if (next <= 0 || next - 1 != sequence || paid <= 0 || paid > cost.total - work) return this;
        return new Universe(id, cost, next, work + paid, false, false);
    }

    Universe open() {
        return unread() ? new Universe(id, cost, sequence, work, true, false) : this;
    }

    Universe reply() {
        return opened && !replied ? new Universe(id, cost, sequence, work, true, true) : this;
    }
}
