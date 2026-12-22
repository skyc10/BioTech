package biotech.core.farm;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Permanent team discoveries. Only confirmed server deliveries and debits are evidence, never previews. */
public final class SeedAtlas {

    public static final int VERSION = 1;
    public final UUID team;
    private final Map<String, Entry> entries = new LinkedHashMap<>();
    private final Set<String> seeds = new HashSet<>();
    private final Map<UUID, Receipt> evidence = new LinkedHashMap<>();
    private boolean trialUsed;

    /** Immutable save record. The original mapping stays intact even if a future pack stops recognizing it. */
    public static final class Entry {

        public final Crop crop;
        public final UUID firstHarvest, origin;
        public final long delivered, compressed;

        public Entry(Crop crop, UUID firstHarvest, long delivered, UUID origin, long compressed) {
            if (crop == null || delivered < 0
                || compressed < 0
                || (firstHarvest == null) != (delivered == 0)
                || (origin == null) != (compressed == 0)
                || (origin != null && (firstHarvest == null || origin.equals(firstHarvest)))) {
                throw new IllegalArgumentException("Invalid atlas evidence");
            }
            this.crop = crop;
            this.firstHarvest = firstHarvest;
            this.delivered = delivered;
            this.origin = origin;
            this.compressed = compressed;
        }
    }

    /** A retired receipt must remain distinguishable from the same ID reused for a different debit or harvest. */
    public static final class Receipt {

        public final String species;
        public final long delivered, compressed;

        public Receipt(String species, long delivered, long compressed) {
            if (delivered < 0 || compressed < 0 || (delivered == 0) == (compressed == 0)) {
                throw new IllegalArgumentException("Expected exactly one positive harvest or origin quantity");
            }
            this.species = Crop.key(species);
            this.delivered = delivered;
            this.compressed = compressed;
        }

        private boolean matches(Receipt other) {
            return species.equals(other.species) && delivered == other.delivered && compressed == other.compressed;
        }
    }

    public SeedAtlas(UUID team) {
        if (team == null) throw new IllegalArgumentException("Missing atlas team");
        this.team = team;
    }

    /** First registration grants permanent research eligibility, without consuming the sample. */
    public boolean register(Crop crop, String observedSeed, long count) {
        if (crop == null || !crop.seed.equals(observedSeed) || count < 1) return false;
        return add(new Entry(crop, null, 0, null, 0));
    }

    /** A seed key identifies an exact variant, including the crop card when two species use the same physical item. */
    private boolean add(Entry entry) {
        if (entries.containsKey(entry.crop.species) || !seeds.add(entry.crop.seed)) return false;
        entries.put(entry.crop.species, entry);
        return true;
    }

    public boolean registered(Crop crop) {
        return entry(crop) != null;
    }

    private Entry entry(Crop crop) {
        Entry entry = crop == null ? null : entries.get(crop.species);
        return entry != null && entry.crop.equals(crop) ? entry : null;
    }

    public boolean harvest(Crop crop, UUID owner, UUID batch, String product, long delivered) {
        Entry entry = entry(crop);
        if (entry == null || entry.firstHarvest != null
            || !team.equals(owner)
            || !crop.produce.equals(product)
            || delivered <= 0
            || batch == null
            || evidence.containsKey(batch)) {
            return false;
        }
        evidence.put(batch, new Receipt(crop.species, delivered, 0));
        entries.put(crop.species, new Entry(crop, batch, delivered, null, 0));
        return true;
    }

    public boolean harvested(Crop crop) {
        Entry entry = entry(crop);
        return entry != null && entry.firstHarvest != null;
    }

    /** A single team trial. No EP or permanent talent is awarded here. */
    public boolean useTrial(Crop crop) {
        if (trialUsed || !harvested(crop)) return false;
        trialUsed = true;
        return true;
    }

    public boolean trialUsed() {
        return trialUsed;
    }

    public boolean hasOrigin(Crop crop) {
        Entry entry = entry(crop);
        return entry != null && entry.origin != null;
    }

    boolean recordOrigin(Crop crop, UUID owner, UUID batch, long compressed) {
        Entry entry = entry(crop);
        if (entry == null || entry.firstHarvest == null
            || entry.origin != null
            || !team.equals(owner)
            || compressed <= 0
            || batch == null
            || evidence.containsKey(batch)) {
            return false;
        }
        evidence.put(batch, new Receipt(crop.species, 0, compressed));
        entries.put(crop.species, new Entry(crop, entry.firstHarvest, entry.delivered, batch, compressed));
        return true;
    }

    public List<Entry> entries() {
        return Collections.unmodifiableList(new ArrayList<>(entries.values()));
    }

    /** Receipts from duplicate discoveries still count as spent after a team merger. */
    public Map<UUID, Receipt> retiredEvidence() {
        Map<UUID, Receipt> retired = new LinkedHashMap<>(evidence);
        for (Entry entry : entries.values()) {
            retired.remove(entry.firstHarvest);
            retired.remove(entry.origin);
        }
        return Collections.unmodifiableMap(retired);
    }

    /**
     * Keep a single complete history per species. Prefer a paid origin, then an observed harvest, then the
     * surviving team's own record. No quantities are summed and neither source is changed on failure.
     */
    public SeedAtlas inherit(SeedAtlas consumed) {
        if (consumed == null || team.equals(consumed.team)) throw new IllegalArgumentException("Invalid atlas merger");
        Map<UUID, Receipt> all = new LinkedHashMap<>(evidence);
        consumed.evidence.forEach((id, receipt) -> {
            Receipt existing = all.putIfAbsent(id, receipt);
            if (existing != null && !existing.matches(receipt)) {
                throw new IllegalArgumentException("Conflicting atlas receipt");
            }
        });
        Map<String, Entry> selected = new LinkedHashMap<>(entries);
        for (Entry incoming : consumed.entries.values()) {
            Entry current = selected.get(incoming.crop.species);
            if (current != null && !current.crop.equals(incoming.crop)) {
                throw new IllegalArgumentException("Conflicting crop mapping: " + incoming.crop.species);
            }
            if (current == null || (current.origin == null && incoming.origin != null)
                || (current.firstHarvest == null && incoming.firstHarvest != null)) {
                selected.put(incoming.crop.species, incoming);
            }
        }
        Map<UUID, Receipt> retired = new LinkedHashMap<>(retiredEvidence());
        retired.putAll(consumed.retiredEvidence());
        for (Entry entry : selected.values()) {
            if (retired.containsKey(entry.firstHarvest) || retired.containsKey(entry.origin)) {
                throw new IllegalArgumentException("Cannot reactivate retired evidence");
            }
            all.remove(entry.firstHarvest);
            all.remove(entry.origin);
        }
        return restore(VERSION, team, selected.values(), trialUsed || consumed.trialUsed, all);
    }

    /** For snapshots without retired receipts. Merged snapshots must also restore retiredEvidence(). */
    public static SeedAtlas restore(int version, UUID team, Collection<Entry> records, boolean trialUsed) {
        return restore(version, team, records, trialUsed, Collections.emptyMap());
    }

    public static SeedAtlas restore(int version, UUID team, Collection<Entry> records, boolean trialUsed,
        Map<UUID, Receipt> retired) {
        if (version != VERSION || records == null || retired == null) {
            throw new IllegalArgumentException("Unknown atlas format");
        }
        SeedAtlas atlas = new SeedAtlas(team);
        for (Entry entry : records) {
            if (entry == null || !atlas.add(entry)) {
                throw new IllegalArgumentException("Duplicate or missing atlas species or seed");
            }
            if (entry.firstHarvest != null) {
                atlas.remember(entry.firstHarvest, new Receipt(entry.crop.species, entry.delivered, 0));
            }
            if (entry.origin != null) {
                atlas.remember(entry.origin, new Receipt(entry.crop.species, 0, entry.compressed));
            }
        }
        if (trialUsed && atlas.evidence.isEmpty()) throw new IllegalArgumentException("Trial without a harvest");
        retired.forEach((id, receipt) -> {
            Entry kept = receipt == null ? null : atlas.entries.get(receipt.species);
            if (kept == null || kept.firstHarvest == null || (receipt.compressed > 0 && kept.origin == null)) {
                throw new IllegalArgumentException("Retired evidence without a matching discovery");
            }
            atlas.remember(id, receipt);
        });
        atlas.trialUsed = trialUsed;
        return atlas;
    }

    private void remember(UUID id, Receipt receipt) {
        if (id == null || evidence.putIfAbsent(id, receipt) != null) {
            throw new IllegalArgumentException("Missing or repeated atlas receipt");
        }
    }
}
