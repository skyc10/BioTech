package biotech.core.symbiosis;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Host tuning and material keys. The content pack decides the work curve and the cost of each breakthrough. */
public final class OrganRules {

    public enum Frame {

        LV("biotech:lv", 100),
        MV("biotech:mv", 150),
        HV("biotech:hv", 225),
        EV("biotech:ev", 338);

        public final String id;
        public final int base;

        Frame(String id, int base) {
            this.id = id;
            this.base = base;
        }

        static Frame find(String id) {
            for (Frame frame : values()) {
                if (frame.id.equals(id)) return frame;
            }
            return null;
        }
    }

    /** Entry cost is empty only for the first stage. Bonuses are added to the frame's base 100 percent. */
    public static final class Stage {

        public final String id;
        public final int maxBonusPercent;
        public final String material;
        public final int amount;

        public Stage(String id, int maxBonusPercent) {
            this(id, maxBonusPercent, null, 0);
        }

        public Stage(String id, int maxBonusPercent, String material, int amount) {
            if (blank(id) || maxBonusPercent < 1 || (material == null ? amount != 0 : blank(material) || amount < 1)) {
                throw new IllegalArgumentException("Invalid growth stage");
            }
            this.id = id;
            this.maxBonusPercent = maxBonusPercent;
            this.material = material;
            this.amount = amount;
        }
    }

    private static final int[] WEIGHTS = { 100, 60, 30, 10 };
    public static final int MAX_SLOTS = WEIGHTS.length;
    final long workPerPercent;
    final Map<String, Long> achievements;
    final List<Stage> stages;

    public OrganRules(long workPerPercent, Map<String, Long> achievements, Stage... stages) {
        if (workPerPercent < 1 || achievements == null || stages == null || stages.length == 0) {
            throw new IllegalArgumentException("Incomplete growth rules");
        }
        this.workPerPercent = workPerPercent;
        Map<String, Long> credits = new LinkedHashMap<>();
        achievements.forEach((key, work) -> {
            if (blank(key) || work == null || work < 1) throw new IllegalArgumentException("Invalid achievement");
            credits.put(key, work);
        });
        this.achievements = Collections.unmodifiableMap(credits);
        List<Stage> curve = new ArrayList<>();
        int previous = 0;
        for (Stage stage : stages) {
            if (stage == null || (stage.material == null) != curve.isEmpty()
                || stage.maxBonusPercent <= previous
                || stage.maxBonusPercent > Long.MAX_VALUE / workPerPercent
                || curve.stream()
                    .anyMatch(known -> known.id.equals(stage.id))) {
                throw new IllegalArgumentException("Expected unique increasing stages and paid upgrades");
            }
            curve.add(stage);
            previous = stage.maxBonusPercent;
        }
        this.stages = Collections.unmodifiableList(curve);
    }

    static int weight(int rank) {
        return WEIGHTS[rank];
    }

    Stage find(String id) {
        for (Stage stage : stages) {
            if (stage.id.equals(id)) return stage;
        }
        return null;
    }

    Stage next(Stage stage) {
        int position = stages.indexOf(stage);
        return position < 0 || position + 1 == stages.size() ? null : stages.get(position + 1);
    }

    static boolean blank(String text) {
        return text == null || text.trim()
            .isEmpty();
    }
}
