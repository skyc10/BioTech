package biotech.core.campaign;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * An ordered account of verified work. Players joining an older world may prove later milestones first.
 * Recognition is independent of recipe access: a story event never supplies voltage, resources or research.
 */
public final class Progression {

    public static final int VERSION = 2;

    private final UUID team;
    private final Map<String, Proof> proofs = new LinkedHashMap<>();
    private final Map<UUID, Proof> receipts = new LinkedHashMap<>();

    public Progression(UUID team) {
        this.team = Objects.requireNonNull(team);
    }

    public UUID team() {
        return team;
    }

    /** Evidence is created by a server after delivery or an observed event, never by a view or preview. */
    public boolean record(UUID actorTeam, String milestone, UUID receipt, String source, long at) {
        if (!team.equals(actorTeam)) return false;
        Proof proof = new Proof(milestone, receipt, source, at);
        if (proofs.containsKey(milestone) || receipts.containsKey(receipt)) return false;
        put(proof);
        return true;
    }

    public Proof proof(String milestone) {
        return proofs.get(milestone);
    }

    public boolean has(String milestone) {
        return proofs.containsKey(milestone);
    }

    public List<Proof> history() {
        List<Proof> result = new ArrayList<>(proofs.values());
        result.sort((left, right) -> {
            int byTime = Long.compare(left.at, right.at);
            return byTime != 0 ? byTime : left.milestone.compareTo(right.milestone);
        });
        return Collections.unmodifiableList(result);
    }

    public boolean used(UUID receipt) {
        return receipts.containsKey(receipt);
    }

    /** Evidence from the later of two firsts remains spent even across a second merger or reload. */
    public List<Proof> superseded() {
        List<Proof> result = new ArrayList<>();
        for (Proof proof : receipts.values()) if (proofs.get(proof.milestone) != proof) result.add(proof);
        return Collections.unmodifiableList(result);
    }

    /** Keep unknown milestone IDs on upgrades. Only a defined route can give an ID meaning. */
    public static Progression restore(int version, UUID team, Iterable<Proof> history) {
        return restore(version, team, history, Collections.emptyList());
    }

    public static Progression restore(int version, UUID team, Iterable<Proof> history, Iterable<Proof> superseded) {
        if (version != 1 && version != VERSION)
            throw new IllegalArgumentException("Unknown progression version " + version);
        Progression restored = new Progression(team);
        for (Proof proof : history) {
            if (restored.has(proof.milestone) || restored.receipts.containsKey(proof.receipt))
                throw new IllegalArgumentException("Duplicate progression record");
            restored.put(proof);
        }
        for (Proof proof : superseded) {
            Proof first = restored.proof(proof.milestone);
            if (version == 1 || first == null
                || first.at > proof.at
                || restored.receipts.putIfAbsent(proof.receipt, proof) != null)
                throw new IllegalArgumentException("Invalid superseded evidence");
        }
        return restored;
    }

    /** Keep the earliest verified occurrence, with ties left to the surviving team. */
    public Progression inherit(Progression other) {
        if (other == null || other.team.equals(team)) throw new IllegalArgumentException("Invalid progression merger");
        Progression joined = restore(VERSION, team, history(), superseded());
        for (Proof proof : other.receipts.values()) {
            Proof existing = joined.receipts.putIfAbsent(proof.receipt, proof);
            if (existing != null
                && (!existing.milestone.equals(proof.milestone) || !existing.source.equals(proof.source)
                    || existing.at != proof.at))
                throw new IllegalArgumentException("Conflicting progression receipt");
            Proof first = joined.proof(proof.milestone);
            if (first == null || first.at > proof.at) joined.proofs.put(proof.milestone, proof);
        }
        return joined;
    }

    private void put(Proof proof) {
        proofs.put(proof.milestone, proof);
        receipts.put(proof.receipt, proof);
    }

    public static final class Proof {

        public final String milestone;
        public final UUID receipt;
        public final String source;
        public final long at;

        public Proof(String milestone, UUID receipt, String source, long at) {
            this.milestone = key(milestone);
            this.receipt = Objects.requireNonNull(receipt);
            this.source = key(source);
            if (at < 0) throw new IllegalArgumentException("Negative event time");
            this.at = at;
        }
    }

    public static String key(String value) {
        if (value == null || value.length() > 128 || !value.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
            throw new IllegalArgumentException("Invalid logical ID " + value);
        }
        return value;
    }
}
