package biotech.core.industry.archipelago;

import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.UUID;

import biotech.core.industry.DispatchQueue;
import biotech.core.industry.DispatchQueue.Batch;
import biotech.core.industry.DispatchQueue.Request;
import biotech.core.industry.IndustryLedger;
import biotech.core.industry.IndustryLedger.Node;
import biotech.core.industry.IndustryLedger.Result;
import biotech.core.industry.ProcessRoute;
import biotech.core.industry.ProcessRoute.Resource;
import biotech.core.planet.StellarRanch;
import biotech.core.planet.StellarRanch.Berth;
import biotech.core.planet.TidalGate;
import biotech.core.planet.TidalGate.Permit;

/**
 * One maintenance ticket over a team's existing dispatch zone, inventory and roster. Rebind the ticket to those
 * same restored records. No stock, fleet, permit or completion flag is duplicated in the ticket.
 */
public final class SailRefit {

    public static final int VERSION = 1;

    /** Keep this identity after servicing clears the berth's incoming mission. Revalidate the loom receipt on load. */
    public static final class Ticket {

        public final int version;
        public final UUID team, whale, incoming, firstSail;

        public Ticket(int version, UUID team, UUID whale, UUID incoming, UUID firstSail) {
            if (version != VERSION) throw new IllegalArgumentException("Unknown sail ticket");
            this.version = version;
            this.team = Objects.requireNonNull(team);
            this.whale = Objects.requireNonNull(whale);
            this.incoming = Objects.requireNonNull(incoming);
            this.firstSail = Objects.requireNonNull(firstSail);
        }
    }

    /** All fields come from fresh checks of one actual cargo and both loaded, authorized stations. */
    public static final class Clearance {

        public final UUID team, cargo;
        public final Permit permit;

        public Clearance(UUID team, UUID cargo, UUID from, UUID to, int slots, boolean urgent, boolean sourceAllows,
            boolean destinationAllows, boolean freightUnlocked, boolean loaded) {
            this.team = team;
            this.cargo = cargo;
            permit = new Permit(
                team,
                cargo,
                from,
                to,
                slots,
                urgent,
                sourceAllows,
                destinationAllows,
                freightUnlocked,
                loaded);
        }
    }

    public final Ticket ticket;
    public final UUID order, reliefCargo, outboundCargo;
    public final SailKit kit;
    private final ProcessRoute support;
    private final Resource loop;
    private final DispatchQueue zone;
    private final IndustryLedger stock;
    private final StellarRanch fleet;

    public SailRefit(Ticket ticket, SailKit kit, ProcessRoute support, Resource loop, DispatchQueue zone,
        IndustryLedger stock, StellarRanch fleet) {
        this.ticket = Objects.requireNonNull(ticket);
        this.kit = Objects.requireNonNull(kit);
        this.support = Objects.requireNonNull(support);
        this.loop = Objects.requireNonNull(loop);
        this.zone = Objects.requireNonNull(zone);
        this.stock = Objects.requireNonNull(stock);
        this.fleet = Objects.requireNonNull(fleet);

        // Only the support surplus is delivered to this order. A charge returns in full to the protected loop.
        long charge = support.startup.getOrDefault(loop, 0L);
        long batch = support.netProduced(kit.brace);
        if (charge < 1 || support.outputs.getOrDefault(loop, 0L) != charge
            || support.outputs.size() != 2
            || support.startup.size() < 2
            || batch == 0
            || kit.braces % batch != 0
            || zone.snapshot().limit != batch
            || support.startup.containsKey(kit.left)
            || support.startup.containsKey(kit.right)
            || support.startup.containsKey(kit.brace)) {
            throw new IllegalArgumentException("Unpaired support recipe, charge or batch size");
        }
        String key = "biotech:sail_refit/" + VERSION
            + "/"
            + ticket.team
            + "/"
            + ticket.whale
            + "/"
            + ticket.incoming
            + "/"
            + ticket.firstSail
            + "|"
            + support.id
            + "|"
            + kit.left.id
            + "|"
            + kit.right.id
            + "|"
            + kit.brace.id
            + "|"
            + kit.braces;
        order = id(key);
        reliefCargo = id(key + "|relief");
        outboundCargo = id(key + "|outbound");
    }

    private static UUID id(String key) {
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
    }

    private boolean servicing() {
        Berth berth = fleet.berth(ticket.whale);
        return berth != null && StellarRanch.SERVICE.equals(berth.state) && ticket.incoming.equals(berth.mission);
    }

    private boolean accepted() {
        Request request = zone.request(order);
        return request != null && kit.brace.equals(request.product) && request.target == kit.braces;
    }

    private boolean protectedLoop() {
        // Never set or lower someone else's floor to get this ticket through.
        return stock.snapshot().floors.getOrDefault(loop, 0L) >= support.startup.get(loop);
    }

    public Result offer(UUID actor, boolean authorized) {
        if (!ticket.team.equals(actor) || !authorized) return Result.DENIED;
        if (zone.request(order) != null || stock.stage(order) != null) return Result.DUPLICATE;
        if (!servicing()) return Result.WRONG_STAGE;
        if (!protectedLoop()) return Result.NOT_ALLOWED;
        return zone.offer(order, kit.brace, kit.braces, false, true);
    }

    /** A branch may start only its own next batch. A rush order cannot displace a paid batch. */
    public Result start(UUID actor, UUID batch, Node branch) {
        if (!ticket.team.equals(actor) || !branch.authorized()) return Result.DENIED;
        Batch next = zone.next();
        if (!servicing() || !accepted() || next == null || !next.order.equals(order) || !next.id.equals(batch)) {
            return Result.WRONG_STAGE;
        }
        if (!protectedLoop()) return Result.NOT_ALLOWED;
        return zone.start(stock, batch, support, branch, stock.toolWall());
    }

    /**
     * The industrial controller reports actual paid progress to IndustryLedger.advance. Close the queue only on a
     * production receipt. If saved between local delivery and queue acknowledgement, resume without a second debit.
     */
    public Result finish(UUID actor, UUID batch, boolean authorized) {
        if (!ticket.team.equals(actor) || !authorized) return Result.DENIED;
        Batch current = zone.current();
        // Cancelling a queued tail can reduce the target. Its already paid batch still owns the loop charge.
        if (current == null || !current.order.equals(order)
            || !current.id.equals(batch)
            || !current.product.equals(kit.brace)
            || zone.request(order).target > kit.braces) {
            return Result.WRONG_STAGE;
        }
        if (!stock.produced(batch)) {
            Result delivered = stock.deliver(batch);
            if (delivered != Result.OK) return delivered;
        }
        return zone.finish(stock, batch);
    }

    private boolean complete() {
        return accepted() && zone.request(order).completed == kit.braces;
    }

    /** The berth owns the local exchange. No part leaves stock until both sail halves are present. */
    public Result install(UUID actor, boolean authorized, boolean receiverReady) {
        if (!ticket.team.equals(actor) || !authorized) return Result.DENIED;
        if (stock.stage(order) != null) return Result.DUPLICATE;
        if (!servicing() || !complete()) return Result.WRONG_STAGE;
        if (!receiverReady) return Result.OUTPUT_BLOCKED;
        if (!protectedLoop()) return Result.NOT_ALLOWED;
        Result[] result = { Result.DENIED };
        boolean serviced = fleet.service(actor, ticket.whale, ticket.incoming, () -> {
            result[0] = kit.handover(stock, order, true, true);
            return result[0] == Result.OK;
        });
        return serviced ? Result.OK : result[0];
    }

    public boolean installed() {
        return complete() && fleet.receipts()
            .contains(ticket.incoming)
            && !servicing()
            && IndustryLedger.DELIVERED.equals(stock.stage(order))
            && !stock.produced(order);
    }

    /**
     * The relief may leave during service. The original vessel needs its installation receipt first.
     * Each leg carries a separate paid cargo, never the sails that have already been mounted. Book the real
     * industrial output with gate.book(clearance.permit) before local delivery and refresh clearance at departure.
     */
    public boolean depart(UUID vessel, TidalGate gate, Clearance clearance, long now, boolean releasePartial) {
        if (clearance == null || !ticket.team.equals(clearance.team) || !accepted()) return false;
        boolean relief = !ticket.whale.equals(vessel);
        UUID cargo = relief ? reliefCargo : outboundCargo;
        if (!cargo.equals(clearance.cargo) || !stock.produced(cargo)) return false;
        if (relief) {
            if (!servicing() || now < fleet.berth(ticket.whale).docked) return false;
        } else if (!installed()) return false;
        return fleet.depart(
            ticket.team,
            vessel,
            cargo,
            StellarRanch.SUPPLY,
            now,
            () -> gate.depart(clearance.permit, now, releasePartial));
    }
}
