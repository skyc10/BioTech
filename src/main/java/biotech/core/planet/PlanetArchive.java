package biotech.core.planet;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import biotech.core.progress.MachineRegistry;

/** Team-owned firsts. Only a trusted server adapter may attest a visit, completed quest or physical specimen. */
public final class PlanetArchive {

    public static final int VERSION = 1;
    public static final String MOON = "biotech:moon";
    public static final String LUV = "biotech:lunar_chamber";
    public static final String ARRAY = "biotech:planetary_array";
    public static final String GARDEN = "biotech:star_garden";
    public static final String HOME = "biotech:home";
    public static final String PRIVATE_HOME = "biotech:private_home";
    public static final String LANDING = "biotech:landing";
    public static final String BACKFILL = "biotech:landing_quest";
    public static final String ARCHIVE = "biotech:planet_archive";
    public static final String FOUND = "biotech:field_discovery";
    public static final String STUDIED = "biotech:resource_studied";
    public static final String NEW_SKY = "biotech:new_sky";
    public static final String CROSSING = "biotech:crossing_the_stars";
    public static final String RETURN = "biotech:familiar_dust";
    public static final String MOONLIGHT = "biotech:moonlight";
    public static final String ELEVATOR_PART = "biotech:elevator_part";
    public static final String CONNECTED = "biotech:connected_to_stars";
    public static final String LOCAL_POD = "biotech:first_local_pod";
    public static final String LOCAL_PRODUCT = "biotech:first_local_product";
    public static final String STAY_HOME = "biotech:stay_home_tonight";

    /** Source classification is supplied by the content adapter. Only field material qualifies for research. */
    public enum Source {

        FIELD,
        LOCAL,
        QUEST,
        UNIQUE,
        BREAKTHROUGH
    }

    /** Evidence from a completed job, including a job credited to an installed organ by its actual host. */
    public enum Work {

        LOCAL,
        IMPORTED_SAMPLE,
        IMPORTED_SAMPLE_AFTER_VISIT,
        ELEVATOR_COMPONENT
    }

    /** Compact chronological evidence. A backfill records the verification time, never an invented landing date. */
    public static final class Event {

        public final String id;
        public final String subject;
        public final String evidence;
        public final long at;
        public final UUID plate;
        public final UUID host;
        public final long sequence;

        public Event(String id, String subject, String evidence, long at, UUID plate, UUID host) {
            this(id, subject, evidence, at, plate, host, 0);
        }

        public Event(String id, String subject, String evidence, long at, UUID plate, UUID host, long sequence) {
            this.id = key(id);
            this.subject = key(subject);
            this.evidence = Objects.requireNonNull(evidence);
            if (evidence.trim()
                .isEmpty() || at < 0
                || (plate == null) != (host == null)
                || sequence < 0
                || (plate == null && sequence != 0)) {
                throw new IllegalArgumentException("Invalid planetary evidence");
            }
            this.at = at;
            this.plate = plate;
            this.host = host;
            this.sequence = sequence;
        }
    }

    public final UUID team;
    private final List<Event> history = new ArrayList<>();
    private final Set<String> origins = new LinkedHashSet<>();
    private String level;
    private Event home;
    private boolean charging;

    public PlanetArchive(UUID team) {
        this.team = Objects.requireNonNull(team);
    }

    /** The caller keeps the original payload on failure. Unknown event keys survive but grant no known milestone. */
    public static PlanetArchive restore(int version, UUID team, String level, Collection<String> origins,
        List<Event> history) {
        if (version != VERSION) throw new IllegalArgumentException("Unsupported archive version");
        PlanetArchive result = new PlanetArchive(team);
        if (level != null) result.level = key(level);
        for (String origin : origins) {
            if (!result.catalog(origin)) throw new IllegalArgumentException("Invalid or duplicate origin");
        }
        Event backfill = null;
        for (Event event : history) {
            if (backfill != null
                && (!ARCHIVE.equals(event.id) || !backfill.subject.equals(event.subject) || backfill.at != event.at)) {
                throw new IllegalArgumentException("Unpaired legacy proof");
            }
            backfill = BACKFILL.equals(event.id) ? event : null;
            if (HOME.equals(event.id) || PRIVATE_HOME.equals(event.id)) {
                String previous = result.home == null ? event.subject : result.home.subject;
                if (!previous.equals(event.evidence) || !result.canMove(event.subject, event.at)) {
                    throw new IllegalArgumentException("Invalid home history");
                }
                result.home = event;
            }
            if (backfill != null && result.explored(event.subject)) {
                throw new IllegalArgumentException("Duplicate legacy proof");
            }
            if (LANDING.equals(event.id) && !result.canLand(event.subject, event.at)) {
                throw new IllegalArgumentException("Duplicate first landing");
            }
            if (FOUND.equals(event.id) && !result.canDiscover(event.subject, event.evidence, event.at)) {
                throw new IllegalArgumentException("Unproven or duplicate mineral discovery");
            }
            if (ARCHIVE.equals(event.id)
                && (!result.exploredBy(event.subject, event.at) || GoldenRealm.isReconstructed(event.evidence)
                    || result.researched(event.subject))) {
                throw new IllegalArgumentException("Unproven or duplicate archive");
            }
            if (STUDIED.equals(event.id) && !result.canStudy(event.subject, event.evidence, event.at)) {
                throw new IllegalArgumentException("Unproven mineral research");
            }
            if (LOCAL_POD.equals(event.id) && (!MOON.equals(event.subject) || !result.researchedBy(MOON, event.at)
                || result.first(LOCAL_POD, MOON) != null)) {
                throw new IllegalArgumentException("Unproven or duplicate local pod");
            }
            if (LOCAL_PRODUCT.equals(event.id)
                && (!MOON.equals(event.subject) || !occurred(result.first(LOCAL_POD, MOON), event.at)
                    || result.first(LOCAL_PRODUCT, MOON) != null)) {
                throw new IllegalArgumentException("Unproven or duplicate local product");
            }
            if (STAY_HOME.equals(event.id) && !result.researchedBy(event.subject, event.at)) {
                throw new IllegalArgumentException("Unproven local supply");
            }
            if (NEW_SKY.equals(event.id) || CROSSING.equals(event.id)
                || RETURN.equals(event.id)
                || ELEVATOR_PART.equals(event.id)
                || CONNECTED.equals(event.id)
                || MOONLIGHT.equals(event.id)) {
                String location = MOONLIGHT.equals(event.id) ? event.evidence : event.subject;
                if (!result.atHome(location, event.at)
                    || ((MOONLIGHT.equals(event.id) || CROSSING.equals(event.id) || RETURN.equals(event.id))
                        && !result.researchedBy(MOON, event.at))) {
                    throw new IllegalArgumentException("Misplaced or premature machine credit");
                }
            }
            result.history.add(event);
        }
        if (backfill != null) throw new IllegalArgumentException("Unpaired legacy proof");
        return result;
    }

    static String key(String value) {
        if (value == null || value.indexOf(':') <= 0 || value.endsWith(":") || !value.equals(value.trim())) {
            throw new IllegalArgumentException("Missing logical key");
        }
        return value;
    }

    public List<Event> history() {
        return Collections.unmodifiableList(new ArrayList<>(history));
    }

    public Set<String> origins() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(origins));
    }

    public String level() {
        return level;
    }

    private static int rank(String level) {
        if (LUV.equals(level)) return 1;
        if (ARRAY.equals(level)) return 2;
        if (GARDEN.equals(level)) return 3;
        return 0;
    }

    /** Record the highest verified capability, including a verified late-game save. */
    public boolean reach(String capability) {
        if (rank(capability) <= rank(level) || (level != null && rank(level) == 0)) return false;
        level = capability;
        return true;
    }

    public boolean supports(String capability) {
        return rank(capability) > 0 && rank(level) >= rank(capability);
    }

    public boolean catalog(String origin) {
        return !GoldenRealm.isReconstructed(origin) && origins.add(key(origin));
    }

    public boolean hasOrigin(String origin) {
        return origins.contains(origin);
    }

    public String home() {
        return home == null ? null : home.subject;
    }

    private boolean canMove(String location, long at) {
        return (home == null || at >= home.at) && !location.equals(home());
    }

    private boolean atHome(String location, long at) {
        return home != null && at >= home.at && home.subject.equals(location);
    }

    /** A location key identifies this base, including its dimension. No terrain or remote world is accessed. */
    public boolean home(String location, boolean privateBase, long at) {
        if (!canMove(key(location), at)) return false;
        home = new Event(
            privateBase ? PRIVATE_HOME : HOME,
            location,
            home == null ? location : home.subject,
            at,
            null,
            null);
        history.add(home);
        return true;
    }

    public Event first(String id, String subject) {
        for (Event event : history) {
            if (id.equals(event.id) && subject.equals(event.subject)) return event;
        }
        return null;
    }

    private Event recorded(String id, String subject, String evidence) {
        for (Event event : history) {
            if (id.equals(event.id) && subject.equals(event.subject) && evidence.equals(event.evidence)) return event;
        }
        return null;
    }

    private boolean explored(String planet) {
        return exploredBy(planet, Long.MAX_VALUE);
    }

    private static boolean occurred(Event event, long at) {
        return event != null && event.at <= at;
    }

    private boolean exploredBy(String planet, long at) {
        return occurred(first(LANDING, planet), at) || occurred(first(BACKFILL, planet), at);
    }

    private boolean canLand(String planet, long at) {
        Event prior = first(BACKFILL, planet);
        return first(LANDING, planet) == null && (prior == null || prior.at <= at);
    }

    public boolean land(String planet, String environment, long at) {
        if (charging || !canLand(planet, at)) return false;
        history.add(new Event(LANDING, planet, key(environment), at, null, null));
        return true;
    }

    /** Reissue a lost record from this permanent entry. Reissuing never invokes the specimen charge. */
    public boolean researched(String planet) {
        return researchedBy(planet, Long.MAX_VALUE);
    }

    boolean researchedBy(String planet, long at) {
        return occurred(first(ARCHIVE, planet), at);
    }

    /** The callback verifies provenance, matches this planet and consumes one genuine field specimen atomically. */
    public boolean research(String planet, String specimen, long at, BooleanSupplier consumeFieldSpecimen) {
        return research(planet, specimen, Source.FIELD, at, consumeFieldSpecimen);
    }

    public boolean research(String planet, String specimen, Source source, long at, BooleanSupplier consume) {
        if (source != Source.FIELD || GoldenRealm.isReconstructed(specimen)
            || !exploredBy(planet, at)
            || researched(planet)) return false;
        Event record = new Event(ARCHIVE, planet, key(specimen), at, null, null);
        if (!charge(consume)) return false;
        history.add(record);
        return true;
    }

    /** For a legacy team the callback must verify its completed landing quest AND charge the corresponding sample. */
    public boolean backfill(String planet, String completedQuest, String specimen, Source source, long at,
        BooleanSupplier verifyAndConsume) {
        if (source != Source.FIELD || GoldenRealm.isReconstructed(specimen) || explored(planet) || researched(planet))
            return false;
        Event proof = new Event(BACKFILL, planet, key(completedQuest), at, null, null);
        Event record = new Event(ARCHIVE, planet, key(specimen), at, null, null);
        if (!charge(verifyAndConsume)) return false;
        history.add(proof);
        history.add(record);
        return true;
    }

    private boolean charge(BooleanSupplier consume) {
        if (charging) return false;
        charging = true;
        try {
            return consume.getAsBoolean();
        } finally {
            charging = false;
        }
    }

    public boolean discover(String planet, String mineral, Source source, long at) {
        if (charging || source != Source.FIELD || !canDiscover(planet, mineral, at)) return false;
        history.add(new Event(FOUND, planet, key(mineral), at, null, null));
        return true;
    }

    private boolean canDiscover(String planet, String mineral, long at) {
        return !GoldenRealm.isReconstructed(mineral) && exploredBy(planet, at)
            && recorded(FOUND, planet, mineral) == null;
    }

    public boolean study(String planet, String mineral, long at) {
        if (charging || !canStudy(planet, mineral, at)) return false;
        history.add(new Event(STUDIED, planet, key(mineral), at, null, null));
        return true;
    }

    private boolean canStudy(String planet, String mineral, long at) {
        return researchedBy(planet, at) && occurred(recorded(FOUND, planet, mineral), at) && !studied(planet, mineral);
    }

    boolean studiedBy(String planet, String mineral, long at) {
        return occurred(recorded(STUDIED, planet, mineral), at);
    }

    public boolean studied(String planet, String mineral) {
        return studiedBy(planet, mineral, Long.MAX_VALUE);
    }

    /** Call only after a real, credited job. A copied plate or a host belonging to another team grants nothing. */
    public boolean worked(MachineRegistry registry, UUID plate, UUID host, String location, Work work, long at) {
        if (!atHome(location, at) || work == null || !registry.bound(plate, team, host, location)) return false;
        MachineRegistry.Plate machine = registry.plate(plate);
        if (machine.units() == 0 || at < machine.firstSeen) return false;
        for (Event event : history) {
            if (plate.equals(event.plate) && event.sequence >= machine.lastSequence()) return false;
        }
        int before = history.size();
        if (PRIVATE_HOME.equals(home.id) && !home.subject.equals(home.evidence)
            && machine.locations()
                .contains(home.evidence)) {
            machineFirst(NEW_SKY, machine, host, at);
        }
        if (work == Work.ELEVATOR_COMPONENT) machineFirst(ELEVATOR_PART, machine, host, at);
        if (researchedBy(MOON, at) && (work == Work.IMPORTED_SAMPLE || work == Work.IMPORTED_SAMPLE_AFTER_VISIT)) {
            if (!credited(CROSSING, plate) && !credited(RETURN, plate)) {
                machineFirst(work == Work.IMPORTED_SAMPLE ? CROSSING : RETURN, machine, host, at);
            }
            if (first(MOONLIGHT, MOON) == null) {
                history.add(new Event(MOONLIGHT, MOON, home.subject, at, plate, host, machine.lastSequence()));
            }
        }
        return history.size() != before;
    }

    private boolean credited(String id, UUID plate) {
        for (Event event : history) {
            if (event.id.equals(id) && plate.equals(event.plate)) return true;
        }
        return false;
    }

    private void machineFirst(String id, MachineRegistry.Plate machine, UUID host, long at) {
        if (!credited(id, machine.id)) {
            history.add(new Event(id, home.subject, machine.name, at, machine.id, host, machine.lastSequence()));
        }
    }

    /** Only machines already credited with component work at first launch receive this memory. */
    public boolean elevator(long at) {
        String launch = "biotech:first_elevator";
        if (home == null || at < home.at || first(launch, MOON) != null) return false;
        history.add(new Event(launch, MOON, home.subject, at, null, null));
        for (Event event : history()) {
            if (ELEVATOR_PART.equals(event.id) && event.at <= at) {
                history.add(
                    new Event(CONNECTED, home.subject, event.evidence, at, event.plate, event.host, event.sequence));
            }
        }
        return true;
    }

    void localPod(String output, UUID order, long at) {
        if (first(LOCAL_POD, MOON) == null) {
            history.add(new Event(LOCAL_POD, MOON, output + "/" + order, at, null, null));
        }
    }

    boolean covered(String planet, UUID externalOrder, long at) {
        for (Event event : history) {
            if (STAY_HOME.equals(event.id)) return false;
        }
        history.add(new Event(STAY_HOME, planet, externalOrder.toString(), at, null, null));
        return true;
    }

    /** A delivered pod alone is insufficient. Report verified processing of that local pod into a usable product. */
    public boolean processedPod(String product, long at) {
        Event pod = first(LOCAL_POD, MOON);
        if (pod == null || at < pod.at || first(LOCAL_PRODUCT, MOON) != null) return false;
        history.add(new Event(LOCAL_PRODUCT, MOON, key(product), at, null, null));
        return true;
    }
}
