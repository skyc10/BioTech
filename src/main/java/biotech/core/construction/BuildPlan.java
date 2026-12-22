package biotech.core.construction;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * An accepted, ordered drawing at a particular address. Each pack depends on the preceding pack.
 * Existing cells are identified once at confirmation, never inferred from what is present on reload.
 */
public final class BuildPlan {

    private static final Pattern ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    public static final class Step {

        public final int x, y, z, pack;
        public final String material;

        public Step(int x, int y, int z, int pack, String material) {
            if (pack < 1 || material == null
                || material.length() > 128
                || !ID.matcher(material)
                    .matches())
                throw new IllegalArgumentException("Invalid cell");
            this.x = x;
            this.y = y;
            this.z = z;
            this.pack = pack;
            this.material = material;
        }

        public String address() {
            return x + "," + y + "," + z;
        }
    }

    public final UUID job, team, principal, store, network;
    public final int dimension, x, y, z, version, packs;
    public final long reused, stepEU, limitEU;
    public final String drawing, facing, digest;
    public final List<Step> steps;
    public final Map<String, Long> floors;
    public final boolean automatic;

    /** This first executor keeps its entire small, single-site claim in one mask. */
    public BuildPlan(UUID job, UUID team, UUID principal, UUID store, UUID network, int dimension, int x, int y, int z,
        String drawing, int version, String facing, List<Step> steps, long reused, long stepEU, long limitEU,
        Map<String, Long> floors, boolean automatic, String profile) {
        this.job = Objects.requireNonNull(job);
        this.team = Objects.requireNonNull(team);
        this.principal = Objects.requireNonNull(principal);
        this.store = Objects.requireNonNull(store);
        this.network = Objects.requireNonNull(network);
        this.dimension = dimension;
        this.x = x;
        this.y = y;
        this.z = z;
        this.steps = Collections.unmodifiableList(new ArrayList<>(steps));
        if (version != SiteBudget.VERSION || steps.isEmpty()
            || steps.size() > 63
            || (reused >>> steps.size()) != 0
            || stepEU <= 0
            || stepEU > limitEU
            || stepEU > Long.MAX_VALUE / steps.size()
            || !ID.matcher(drawing)
                .matches()
            || !facing.matches("[a-z_]+")
            || profile == null
            || profile.contains("|")) throw new IllegalArgumentException("Invalid drawing");
        this.version = version;
        this.drawing = drawing;
        this.facing = facing;
        this.reused = reused;
        this.stepEU = stepEU;
        this.limitEU = limitEU;
        this.automatic = automatic;
        this.floors = Collections.unmodifiableMap(new LinkedHashMap<>(floors));
        SiteBudget.Stock.total(store, Collections.emptyMap(), this.floors, Collections.emptyMap());
        StringBuilder text = new StringBuilder().append(job)
            .append('|')
            .append(team)
            .append('|')
            .append(principal)
            .append('|')
            .append(store)
            .append('|')
            .append(network)
            .append('|')
            .append(dimension)
            .append('|')
            .append(x)
            .append(',')
            .append(y)
            .append(',')
            .append(z)
            .append('|')
            .append(drawing)
            .append('|')
            .append(version)
            .append('|')
            .append(facing)
            .append('|')
            .append(reused)
            .append('|')
            .append(stepEU)
            .append('|')
            .append(limitEU)
            .append('|')
            .append(automatic)
            .append('|')
            .append(profile);
        this.floors.keySet()
            .stream()
            .sorted()
            .forEach(
                k -> text.append('|')
                    .append(k)
                    .append('=')
                    .append(floors.get(k)));
        Set<String> occupied = new HashSet<>();
        int previous = 0;
        for (Step step : this.steps) {
            if (step.pack < previous || step.pack > previous + 1 || !occupied.add(step.address())) {
                throw new IllegalArgumentException("Duplicate site or missing dependency");
            }
            previous = step.pack;
            text.append('|')
                .append(step.pack)
                .append('@')
                .append(step.address())
                .append('=')
                .append(step.material);
        }
        packs = previous;
        digest = fingerprint(text.toString());
    }

    public static String fingerprint(String text) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                .digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) {
                hex.append(Character.forDigit((b & 255) >>> 4, 16))
                    .append(Character.forDigit(b & 15, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException missing) {
            throw new IllegalStateException(missing);
        }
    }

    public boolean existing(int index) {
        if (index < 0 || index >= steps.size()) throw new IndexOutOfBoundsException();
        return (reused & (1L << index)) != 0;
    }

    public int additions() {
        return steps.size() - Long.bitCount(reused);
    }

    public Map<String, Long> remaining(int from, boolean onePack) {
        if (from < 0 || from > steps.size()) throw new IllegalArgumentException("Invalid cursor");
        Map<String, Long> quantities = new LinkedHashMap<>();
        for (int i = from; i < steps.size(); ++i) {
            Step step = steps.get(i);
            if (onePack && step.pack != steps.get(from).pack) break;
            if (!existing(i)) quantities.merge(step.material, 1L, Long::sum);
        }
        return Collections.unmodifiableMap(quantities);
    }
}
