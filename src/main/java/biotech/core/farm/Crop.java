package biotech.core.farm;

import java.util.Objects;
import java.util.regex.Pattern;

/** Verified game-content keys. The adapter resolves full item variants before supplying these keys. */
public final class Crop {

    private static final Pattern KEY = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    public final String species;
    public final String seed;
    public final String produce;

    public Crop(String species, String seed, String produce) {
        this.species = key(species);
        this.seed = key(seed);
        this.produce = key(produce);
    }

    static String key(String value) {
        // The same namespaced identifiers appear in progression proofs and in portable snapshots.
        if (value == null || value.length() > 128
            || !KEY.matcher(value)
                .matches()) {
            throw new IllegalArgumentException("Expected a stable, namespaced content key");
        }
        return value;
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof Crop)) return false;
        Crop crop = (Crop) other;
        return species.equals(crop.species) && seed.equals(crop.seed) && produce.equals(crop.produce);
    }

    @Override
    public int hashCode() {
        return Objects.hash(species, seed, produce);
    }
}
