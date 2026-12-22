package biotech.core.industry.corridor;

import static biotech.core.industry.corridor.BatchPath.logicalId;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Configuration only. No raw device, ownership, authorization or inventory data is retained. */
public final class MachineBlueprint {

    public static final int VERSION = 1;
    public final String deviceType;
    public final Map<String, String> settings;

    /** Only explicit fields are exported. Logical values must refer to catalog entries known to the adapter. */
    public MachineBlueprint(String deviceType, Map<String, String> source) {
        this.deviceType = logicalId(deviceType);
        Map<String, String> copy = new LinkedHashMap<>();
        source.forEach((key, value) -> {
            switch (key) {
                case "mode":
                case "circuit":
                case "filter":
                case "direction":
                    copy.put(key, logicalId(value));
                    break;
                case "use_leaves":
                case "spare_tail":
                case "locked":
                case "protected":
                    if (!"true".equals(value) && !"false".equals(value)) {
                        throw new IllegalArgumentException("Invalid flag " + key);
                    }
                    copy.put(key, value);
                    break;
                case "floor":
                    long floor = Long.parseLong(value);
                    if (floor < 0) throw new IllegalArgumentException("Negative reserve");
                    copy.put(key, Long.toString(floor));
                    break;
                default:
                    break;
            }
        });
        settings = Collections.unmodifiableMap(copy);
    }

    /** Reject unknown saved fields so the adapter can retain the original record without applying part of it. */
    public static MachineBlueprint restore(int version, String type, Map<String, String> stored) {
        if (version != VERSION) throw new IllegalArgumentException("Unknown blueprint version");
        MachineBlueprint result = new MachineBlueprint(type, stored);
        if (!result.settings.equals(stored)) throw new IllegalArgumentException("Unknown or invalid setting");
        return result;
    }

    public static final class Change {

        public final String before;
        public final String after;

        private Change(String before, String after) {
            this.before = before;
            this.after = after;
        }
    }

    /** Compare against a recent, authorized observation. The adapter rechecks permissions before applying the delta. */
    public Map<String, Change> changes(MachineBlueprint current, boolean authorized) {
        if (!authorized) throw new SecurityException("No device configuration access");
        if (!deviceType.equals(current.deviceType)) throw new IllegalArgumentException("Different device type");
        Map<String, Change> delta = new LinkedHashMap<>();
        settings.forEach((key, value) -> {
            String previous = current.settings.get(key);
            if (previous == null) throw new IllegalArgumentException("Unsupported setting " + key);
            if (!previous.equals(value)) delta.put(key, new Change(previous, value));
        });
        return Collections.unmodifiableMap(delta);
    }
}
