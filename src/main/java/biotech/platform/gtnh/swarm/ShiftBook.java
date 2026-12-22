package biotech.platform.gtnh.swarm;

import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongPredicate;

import net.minecraft.util.ChunkCoordinates;

import biotech.content.gtnh.swarm.SwarmRecipes;
import biotech.core.power.Resonance;
import biotech.core.power.StationBook;

/**
 * One book for a loaded world. The short-lived reservation binds the actual station instances.
 * No pending reservation or stock balance is reconstructed from story evidence after an unload.
 */
final class ShiftBook {

    static final class Hold {

        final UUID team, operator, order;
        final long start, reservationEU, deliveryEU;
        final int kits;
        private final WeakReference<Object> connection;
        private final Object press, turn, energy;

        private Hold(UUID team, UUID operator, long start, Object press, Object turn, Object energy, Object connection,
            int kits, long reservationEU) {
            this.team = team;
            this.operator = operator;
            this.start = start;
            this.press = press;
            this.turn = turn;
            this.energy = energy;
            this.connection = new WeakReference<>(connection);
            this.kits = kits;
            this.reservationEU = reservationEU;
            deliveryEU = SwarmRecipes.deliveryEU(kits);
            order = UUID.randomUUID();
        }

        boolean owned(UUID owner, UUID player) {
            return team.equals(owner) && operator.equals(player);
        }

        boolean binds(Object left, Object right, Object power) {
            return press == left && turn == right && energy == power;
        }

        boolean connected(Object active) {
            return active != null && connection.get() == active;
        }
    }

    private final Map<ChunkCoordinates, Hold> active = new HashMap<>();
    private final long lifetime;
    private StationBook meter;
    private long tick = -1;
    private boolean settling;

    ShiftBook(long lifetime) {
        if (lifetime < 1) throw new IllegalArgumentException("Invalid hold duration");
        this.lifetime = lifetime;
    }

    Hold current(ChunkCoordinates site, long now) {
        Hold hold = active.get(site);
        if (hold == null || (hold.connection.get() != null && now >= hold.start && now - hold.start < lifetime))
            return hold;
        active.remove(site);
        return null;
    }

    /** Pay the two stations together from a single measured hatch. Both charges belong to the same order. */
    Hold book(ChunkCoordinates site, UUID team, UUID player, long now, Object press, Object turn, Object energy,
        long available, long charge, LongPredicate debit) {
        return book(site, team, player, now, press, turn, energy, player, 1, available, charge, debit);
    }

    Hold book(ChunkCoordinates site, UUID team, UUID player, long now, Object press, Object turn, Object energy,
        Object connection, int kits, long available, LongPredicate debit) {
        if (kits < 1 || kits > SwarmRecipes.MAX_KITS) return null;
        return book(
            site,
            team,
            player,
            now,
            press,
            turn,
            energy,
            connection,
            kits,
            available,
            SwarmRecipes.reservationEU(kits),
            debit);
    }

    private Hold book(ChunkCoordinates site, UUID team, UUID player, long now, Object press, Object turn, Object energy,
        Object connection, int kits, long available, long charge, LongPredicate debit) {
        if (settling || now < 0
            || site == null
            || current(site, now) != null
            || team == null
            || player == null
            || connection == null
            || debit == null
            || press == null
            || turn == null
            || energy == null
            || press == turn
            || press == energy
            || turn == energy
            || charge <= 1
            || available < charge) return null;
        if (tick != now) {
            tick = now;
            meter = new StationBook(1000);
            active.values()
                .removeIf(hold -> now < hold.start || now - hold.start >= lifetime);
        }
        Hold hold = new Hold(team, player, now, press, turn, energy, connection, kits, charge);
        UUID hub = position(site, 0), west = position(site, -1), east = position(site, 1);
        if (!meter.open(hub, team, now, available, null) || !meter.authorize(west, team, charge)
            || !meter.authorize(east, team, charge)) return null;
        StationBook.Ticket a = meter
            .reserve(hub, hold.order, UUID.randomUUID(), west, Resonance.Line.process(charge / 2, 1, 1), 1);
        StationBook.Ticket b = meter
            .reserve(hub, hold.order, UUID.randomUUID(), east, Resonance.Line.process(charge - charge / 2, 1, 1), 1);
        if (a == null || b == null || meter.price(a) + meter.price(b) != charge || !debit.test(charge)) {
            meter.cancel(a);
            meter.cancel(b);
            return null;
        }
        if (!meter.commit(a, a.base) || !meter.commit(b, b.base)) {
            throw new IllegalStateException("Debited stations no longer match their tickets");
        }
        active.put(new ChunkCoordinates(site), hold);
        return hold;
    }

    private static UUID position(ChunkCoordinates site, int offset) {
        String key = "biotech:swarm/" + (site.posX + offset) + "/" + site.posY + "/" + site.posZ;
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
    }

    /** Consume exactly the live reservation. An old callback cannot clear its replacement. */
    boolean release(ChunkCoordinates site, Hold hold) {
        return hold != null && active.remove(site, hold);
    }

    /** Called only after all three buses agree. A rejected debit leaves the order available for a retry. */
    boolean settle(ChunkCoordinates site, Hold hold, long now, Object connection, LongPredicate debit) {
        if (settling || hold == null || current(site, now) != hold || !hold.connected(connection)) return false;
        settling = true;
        try {
            if (!debit.test(hold.deliveryEU)) return false;
            release(site, hold);
            return true;
        } catch (RuntimeException | LinkageError ambiguous) {
            release(site, hold);
            throw ambiguous;
        } finally {
            settling = false;
        }
    }

    /** A late logout from an older connection must not clear a newer operator's reservation. */
    void disconnected(UUID player, Object connection) {
        active.values()
            .removeIf(hold -> hold.operator.equals(player) && hold.connected(connection));
    }

    void removed(int x, int y, int z) {
        active.remove(new ChunkCoordinates(x, y, z));
        active.remove(new ChunkCoordinates(x, y, z - 2));
    }

    void unload(int chunkX, int chunkZ) {
        active.keySet()
            .removeIf(site -> site.posX >> 4 == chunkX && site.posZ >> 4 == chunkZ);
    }
}
