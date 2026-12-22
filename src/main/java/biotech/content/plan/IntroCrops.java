package biotech.content.plan;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import biotech.core.farm.Crop;

/** Logical specimen pairs. Only the optional integration is allowed to recognize physical samples. */
public final class IntroCrops {

    private static final Map<String, Crop> CROPS;

    static {
        Map<String, Crop> entries = new LinkedHashMap<>();
        for (String key : new String[] { "wheat", "carrot", "potato", "platina" }) {
            Crop crop = new Crop("biotech:" + key, "biotech:seed/" + key, "biotech:harvest/" + key);
            entries.put(crop.species, crop);
        }
        CROPS = Collections.unmodifiableMap(entries);
    }

    private IntroCrops() {}

    public static Crop byId(String key) {
        return CROPS.get(key);
    }
}
