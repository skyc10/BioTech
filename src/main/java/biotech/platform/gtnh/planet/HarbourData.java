package biotech.platform.gtnh.planet;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;

import biotech.core.industry.IndustryLedger;
import biotech.core.planet.StellarRanch;
import biotech.core.planet.StellarRanch.Berth;
import biotech.core.planet.TidalGate;
import biotech.core.planet.TidalGate.Cargo;
import biotech.core.planet.TidalGate.Receipt;

/**
 * One team's real roster and freight route. The enclosing world store owns the source ledger and destination
 * journal. Save them together. Load the validated source ledger first and reuse it, never copy its inventory.
 */
public final class HarbourData {

    public static final int VERSION = 1;
    private static final String KIND = "biotech:harbour";

    /** Supplied by the server. Existing voyages keep their paid departure and due dates after a rate change. */
    public static final class Layout {

        final UUID team, from, to;
        final int berths, capacity, emergency;
        final long supplyTicks, surveyTicks, interval, travel;

        public Layout(UUID team, UUID from, UUID to, int berths, long supplyTicks, long surveyTicks, int capacity,
            int emergency, long interval, long travel) {
            this.team = Objects.requireNonNull(team);
            this.from = Objects.requireNonNull(from);
            this.to = Objects.requireNonNull(to);
            this.berths = berths;
            this.supplyTicks = supplyTicks;
            this.surveyTicks = surveyTicks;
            this.capacity = capacity;
            this.emergency = emergency;
            this.interval = interval;
            this.travel = travel;
        }

        public UUID owner() {
            return team;
        }

        TidalGate route(IndustryLedger source) {
            return new TidalGate(team, from, to, source, capacity, emergency, interval, travel);
        }
    }

    private final Layout layout;
    private final StellarRanch ranch;
    private final TidalGate gate;
    private final NBTBase retained;
    private final String fault;
    private final boolean recovery;

    private HarbourData(Layout layout, StellarRanch ranch, TidalGate gate, NBTBase retained, String fault,
        boolean recovery) {
        this.layout = layout;
        this.ranch = ranch;
        this.gate = gate;
        this.retained = retained;
        this.fault = fault;
        this.recovery = recovery;
    }

    /** Explicit creation only. A failed read must never become an empty roster that can pass launch checks. */
    public static HarbourData create(Layout layout, IndustryLedger source) {
        StellarRanch ranch = new StellarRanch(layout.team, layout.berths, layout.supplyTicks, layout.surveyTicks);
        return new HarbourData(layout, ranch, layout.route(source), null, "", false);
    }

    /**
     * Both predicates authenticate the saved facts against the team's authoritative records, including material
     * variants and quantities. Validate the manifest independently of its mutable delivery stage.
     * A destination lookup is read-only. BLOCKED positively confirms no transfer, while
     * UNKNOWN or null means the destination has no reliable answer. Neither lookup replaces a live port permit.
     */
    public static HarbourData read(Layout layout, NBTBase raw, IndustryLedger source, Predicate<Berth> verifiedWhale,
        Predicate<Cargo> verifiedManifest, Function<UUID, Receipt> destinationReceipt) {
        try {
            if (!(raw instanceof NBTTagCompound)) throw new IllegalArgumentException("Invalid harbour root");
            NBTTagCompound root = (NBTTagCompound) raw;
            if (root.getInteger("version") != VERSION || !KIND.equals(root.getString("kind"))
                || !layout.team.toString()
                    .equals(root.getString("team"))
                || !layout.from.toString()
                    .equals(root.getString("from"))
                || !layout.to.toString()
                    .equals(root.getString("to"))) {
                throw new IllegalArgumentException("Unknown harbour version, team or route");
            }
            StellarRanch ranch = HarbourTags.ranch(root.getCompoundTag("ranch"), layout);
            NBTTagCompound route = root.getCompoundTag("gate");
            List<Cargo> cargo = HarbourTags.cargo(route);
            int version = route.getInteger("version");
            // Version 1 receipts lacked the team and endpoints. Only an empty route can migrate unambiguously.
            boolean upgrade = version == 1 && cargo.isEmpty();
            TidalGate gate = layout.route(source)
                .restore(
                    upgrade ? TidalGate.VERSION : version,
                    layout.team,
                    layout.from,
                    layout.to,
                    cargo,
                    verifiedManifest);
            HarbourData loaded = new HarbourData(layout, ranch, gate, null, "", upgrade);
            NBTTagCompound expected = (NBTTagCompound) loaded.save();
            if (upgrade) expected.getCompoundTag("gate")
                .setInteger("version", version);
            if (!root.equals(expected)) throw new IllegalArgumentException("Incompatible harbour fields");
            for (Berth berth : ranch.berths()) {
                if (!verifiedWhale.test(berth)) throw new IllegalArgumentException("Unverified vessel");
            }
            return loaded.review(source, cargo, verifiedManifest, destinationReceipt);
        } catch (RuntimeException error) {
            return new HarbourData(null, null, null, raw == null ? null : raw.copy(), error.toString(), false);
        }
    }

    /** Never turn uncertainty into a retry or treat a missing acknowledgement as successful delivery. */
    private HarbourData review(IndustryLedger source, List<Cargo> cargo, Predicate<Cargo> verifiedManifest,
        Function<UUID, Receipt> receipts) {
        List<Cargo> checked = new ArrayList<>();
        boolean changed = false;
        for (Cargo c : cargo) {
            if (!TidalGate.BOOKED.equals(c.stage)) {
                Receipt proof = receipts.apply(c.shipment);
                if (TidalGate.DELIVERED.equals(c.stage) && proof != Receipt.ACCEPTED) {
                    throw new IllegalArgumentException("Unconfirmed destination receipt");
                }
                if (TidalGate.SAILING.equals(c.stage) && proof != Receipt.BLOCKED) {
                    // The receiver may already have the goods even when the local save predates its acknowledgement.
                    c = new Cargo(
                        c.order,
                        c.shipment,
                        c.slots,
                        c.urgent,
                        c.contents,
                        TidalGate.VERIFY,
                        c.departure,
                        c.arrival,
                        Math.addExact(c.attempt, 1));
                    changed = true;
                }
            }
            checked.add(c);
        }
        if (!changed) return this;
        TidalGate held = layout.route(source)
            .restore(TidalGate.VERSION, layout.team, layout.from, layout.to, checked, verifiedManifest);
        return new HarbourData(layout, ranch, held, null, "", true);
    }

    public boolean available() {
        return ranch != null;
    }

    /** A cached record cannot be reopened as a different route, even for the same team. */
    public boolean matches(Layout requested) {
        return layout != null && requested != null
            && layout.team.equals(requested.team)
            && layout.from.equals(requested.from)
            && layout.to.equals(requested.to);
    }

    /** Mark the owning world store dirty once if an unsafe retry was converted to a receipt check. */
    public boolean needsSave() {
        return recovery;
    }

    public String fault() {
        return fault;
    }

    public StellarRanch ranch() {
        if (!available()) throw new IllegalStateException(fault);
        return ranch;
    }

    public TidalGate gate() {
        if (!available()) throw new IllegalStateException(fault);
        return gate;
    }

    public NBTBase save() {
        if (!available()) return retained == null ? null : retained.copy();
        NBTTagCompound root = new NBTTagCompound();
        root.setInteger("version", VERSION);
        root.setString("kind", KIND);
        root.setString("team", layout.team.toString());
        root.setString("from", layout.from.toString());
        root.setString("to", layout.to.toString());
        root.setTag("ranch", HarbourTags.save(ranch));
        root.setTag("gate", HarbourTags.save(gate));
        return root;
    }
}
