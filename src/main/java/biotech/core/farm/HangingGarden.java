package biotech.core.farm;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** A logical growing layer has one climate. Scheduling uses stable layer keys, independent of physical placement. */
public final class HangingGarden {

    public static final int VERSION = 1;
    private final Map<String, Layer> layers = new LinkedHashMap<>();

    public static final class Layer {

        public final String id, environment;
        public final long slots;

        public Layer(String id, String environment, long slots) {
            if (slots < 1) throw new IllegalArgumentException("Empty layer");
            this.id = Crop.key(id);
            this.environment = Crop.key(environment);
            this.slots = slots;
        }
    }

    public boolean add(Layer layer, Set<String> unlocked) {
        return unlocked.contains(layer.environment) && layers.putIfAbsent(layer.id, layer) == null;
    }

    public Layer layer(String id) {
        return layers.get(id);
    }

    public Collection<Layer> layers() {
        return Collections.unmodifiableList(new ArrayList<>(layers.values()));
    }

    /** Keep old layers in the save. Eden rechecks the climate unlock before every new order. */
    public static HangingGarden restore(int version, Collection<Layer> records) {
        if (version != VERSION || records == null) throw new IllegalArgumentException("Unknown garden format");
        HangingGarden garden = new HangingGarden();
        for (Layer layer : records) {
            if (layer == null || garden.layers.put(layer.id, layer) != null) {
                throw new IllegalArgumentException("Invalid or duplicate layer");
            }
        }
        return garden;
    }
}
