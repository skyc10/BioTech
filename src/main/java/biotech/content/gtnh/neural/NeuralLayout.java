package biotech.content.gtnh.neural;

/** Vertical order from the shared input bus upwards. Heights are relative to the sorter layer. */
public enum NeuralLayout {

    SYNAPSE("synapse", 0, 14),
    CAD("neuro_cad", 1, 15),
    HIVE("mechanical_hive", 2, 14),
    EYE("all_seeing_eye", 3, 15);

    public static final int NORTH = -1, SOUTH = 1, VALVE_X = -1, LOWER = -1;
    public static final String VALVE = "season_valve";
    public final String name;
    public final int height, selector;

    NeuralLayout(String name, int height, int selector) {
        this.name = name;
        this.height = height;
        this.selector = selector;
    }

    public static NeuralLayout find(String name) {
        for (NeuralLayout station : values()) if (station.name.equals(name)) return station;
        return null;
    }
}
