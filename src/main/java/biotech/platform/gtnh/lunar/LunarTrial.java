package biotech.platform.gtnh.lunar;

import static biotech.content.gtnh.lunar.LunarProgram.ESSENCE;
import static biotech.content.gtnh.lunar.LunarProgram.FRUIT;
import static biotech.content.gtnh.lunar.LunarProgram.ORIGIN;
import static biotech.content.gtnh.lunar.LunarProgram.SILVER;
import static biotech.content.gtnh.lunar.LunarProgram.WATER;
import static biotech.core.planet.PlanetArchive.MOON;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashSet;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import biotech.content.gtnh.lunar.LunarProgram;
import biotech.content.plan.Era;
import biotech.content.plan.HabitatPlan;
import biotech.core.campaign.Progression.Proof;
import biotech.core.campaign.ProjectGate.Site;
import biotech.core.industry.IndustryLedger;
import biotech.core.industry.IndustryLedger.Result;
import biotech.core.industry.ProcessRoute;
import biotech.core.planet.GoldenRealm;
import biotech.core.planet.PlanetArchive;
import biotech.core.planet.PlanetArchive.Event;
import biotech.core.planet.PlanetArchive.Source;
import biotech.core.planet.PlanetRecipe;
import biotech.core.planet.StarGarden;
import biotech.core.planet.StarGarden.Chamber;
import biotech.core.planet.StarGarden.Target;
import biotech.platform.gtnh.planet.PlanetData;

/** Server-only, synchronous one-sample operations. The two physical supplies are never credited as reusable stock. */
public final class LunarTrial {

    public enum Progress {
        EMPTY,
        VISITED,
        STUDIED,
        DELIVERED
    }

    /** Check paid firsts without requiring the original dimension to be online, or opening a new account. */
    public static Progress progress(PlanetData data, UUID owner) {
        if (data == null) return Progress.EMPTY;
        if (!data.available() || !data.archive().team.equals(owner)) return null;
        PlanetArchive archive = data.archive();
        String home = archive.home();
        if (home != null && (!home.startsWith(LunarProgram.SITE) || !LunarProgram.known(home))) return null;
        int dimension = home == null ? 0 : Integer.parseInt(home.substring(LunarProgram.SITE.length()));
        LunarTrial trial = new LunarTrial(data, dimension, Long.MAX_VALUE);
        if (trial.delivered()) {
            Chamber chamber = trial.garden.chamber(chamberId(owner));
            return archive.hasOrigin(ORIGIN) && chamber != null
                && chamber.order == null
                && chamber.routes.equals(Collections.singletonList(FRUIT.id)) ? Progress.DELIVERED : null;
        }
        if (trial.garden.target(FRUIT.output) != null || archive.hasOrigin(ORIGIN)) return null;
        if (trial.researched()) return Progress.STUDIED;
        if (home != null || archive.researched(MOON)) return null;
        if (trial.visited()) return Progress.VISITED;
        return archive.history()
            .isEmpty() ? Progress.EMPTY : null;
    }

    private static UUID chamberId(UUID team) {
        return UUID.nameUUIDFromBytes(("biotech:lunar_trial/" + team).getBytes(StandardCharsets.UTF_8));
    }

    UUID owner() {
        return archive.team;
    }

    private final PlanetArchive archive;
    private final StarGarden garden;
    private final String location;
    private final long at;

    LunarTrial(PlanetData data, int dimension, long at) {
        this.archive = data.archive();
        this.garden = data.garden();
        this.location = LunarProgram.SITE + dimension;
        this.at = at;
    }

    /** Caller verified the visitor, world provider, live dimension, lunar terrain and both field samples. */
    boolean visit(UUID visitor) {
        return visitor != null && location.equals(LunarProgram.SITE + LunarProgram.MOON_DIMENSION)
            && at >= 0
            && archive.land(MOON, LunarProgram.LANDING + visitor, at);
    }

    boolean visited() {
        Event visit = archive.first(PlanetArchive.LANDING, MOON);
        return visit != null && visit.at <= at
            && visit.evidence.startsWith(LunarProgram.LANDING)
            && LunarProgram.known(visit.evidence);
    }

    boolean home() {
        return location.equals(archive.home()) && LunarProgram.known(location);
    }

    private boolean current() {
        for (Event event : archive.history()) if (event.at > at) return false;
        return at >= 0;
    }

    boolean canStudy() {
        return visited() && current()
            && LunarProgram.known(location)
            && archive.home() == null
            && archive.first(PlanetArchive.FOUND, MOON) == null
            && !archive.researched(MOON);
    }

    /** Submit one actual moonstone and one large moon silver ore. No other material is a first specimen. */
    boolean study(BooleanSupplier consumeBoth) {
        if (!canStudy() || !archive.research(MOON, LunarProgram.STONE, Source.FIELD, at, consumeBoth)) return false;
        require(
            archive.discover(MOON, SILVER, Source.FIELD, at) && archive.study(MOON, SILVER, at)
                && archive.home(location, false, at));
        return true;
    }

    boolean researched() {
        Event record = archive.first(PlanetArchive.ARCHIVE, MOON);
        return visited() && home()
            && current()
            && record != null
            && LunarProgram.STONE.equals(record.evidence)
            && archive.studied(MOON, SILVER);
    }

    /** A single fixed chamber per team, with an empty delivery tray filled and emptied by this interaction. */
    UUID grow(BooleanSupplier exchange) {
        if (!researched() || garden.plan() != null
            || (archive.level() != null && !archive.supports(PlanetArchive.ARRAY))) {
            return null;
        }
        UUID id = chamberId(archive.team);
        Chamber chamber = garden.chamber(id);
        Target target = garden.target(FRUIT.output);
        if (chamber == null ? target != null || !garden.chambers()
            .isEmpty()
            : chamber.order != null || !chamber.routes.equals(Collections.singletonList(FRUIT.id))
                || garden.chambers()
                    .size() != 1
                || target == null
                || target.high != 1
                || target.low != 1
                || target.delivered == Long.MAX_VALUE)
            return null;
        // The supplier performs the sole physical exchange, including one real UHV packet, on this server thread.
        if (!exchange.getAsBoolean()) return null;
        if (chamber == null) {
            archive.reach(PlanetArchive.ARRAY);
            archive.catalog(PlanetRecipe.METAL_CROP);
            garden.target(FRUIT.output, 1, 1, false);
            require(garden.attach(id, FRUIT.id));
        }
        require(garden.start(id, 0, 0, 1, recipe -> recipe == FRUIT));
        UUID order = garden.chamber(id).order;
        require(
            garden.powerDue(id) == Era.UHV.voltage && garden.tick(id, true)
                && garden.deliver(id, order, 1, 1, at) == 1);
        // The first successful local processing consumes a separate ordinary silver ingot for origin research.
        archive.catalog(ORIGIN);
        return order;
    }

    boolean delivered() {
        Target target = garden.target(FRUIT.output);
        return researched() && FRUIT.unlocked(archive) && target != null && target.delivered > 0;
    }

    /** Ground equipment serves a paid array in this home. It cannot establish any of the firsts. */
    boolean canRepeat(Proof receipt) {
        return HabitatPlan.repeat(receipt, at) && delivered() && archive.hasOrigin(ORIGIN);
    }

    /** A transient one-tick order. Its only outputs are independently identified restricted BioTech specimens. */
    UUID rebuild(long actualVoltage, BooleanSupplier exchange) {
        if (!delivered() || !archive.hasOrigin(ORIGIN) || actualVoltage < Era.UEV.voltage) return null;
        GoldenRealm realm = LunarProgram.reconstruction(archive.team);
        UUID order = UUID.randomUUID();
        // The station separately verifies a stamped ordinary sample, one measured essence portion and one water bucket.
        HashSet<String> evidence = new HashSet<>(archive.origins());
        if (archive.studied(MOON, SILVER)) evidence.add(SILVER);
        Site site = new Site(
            archive.team,
            Era.UEV.machine,
            actualVoltage,
            Era.UEV.voltage,
            true,
            true,
            true,
            false,
            true,
            evidence);
        IndustryLedger line = new IndustryLedger(Era.UEV.voltage);
        line.supply(ProcessRoute.fluid(WATER), LunarProgram.BUCKET);
        line.supply(ProcessRoute.fluid(ESSENCE), 1);
        line.capacity(realm.reconstructed, 1);
        if (realm.reserve(line, site, order) != Result.OK || !exchange.getAsBoolean()) return null;
        require(
            realm.start(line, site, order) == Result.OK && realm.paidTick(line, order, 1, Era.UEV.voltage) == Result.OK
                && line.deliver(order) == Result.OK
                && line.stock(realm.reconstructed) == 1);
        return order;
    }

    private static void require(boolean valid) {
        if (!valid) throw new IllegalStateException("Incompatible lunar trial definition");
    }
}
