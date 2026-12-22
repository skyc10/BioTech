package biotech.core.batch;

/** A device expresses at most one main talent per batch. */
public enum Talent {

    NONE("biotech:none"),
    GROWTH("biotech:growth"),
    EFFICIENCY("biotech:efficiency");

    public final String id;

    Talent(String id) {
        this.id = id;
    }

    /** Resolve for execution only. The save codec must keep the original ID, including unknown IDs. */
    public static Talent fromId(String id) {
        for (Talent talent : values()) {
            if (talent.id.equals(id)) {
                return talent;
            }
        }
        return NONE;
    }
}
