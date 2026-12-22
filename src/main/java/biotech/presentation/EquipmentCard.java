package biotech.presentation;

/** Which information fits on the current hover card. The game adapter supplies localized values and colors. */
public enum EquipmentCard {

    SUMMARY,
    ASSEMBLY,
    SETUP,
    OPERATION;

    public static EquipmentCard select(boolean shift, boolean alt, boolean hasKit) {
        if (shift) return hasKit ? ASSEMBLY : SETUP;
        return alt ? OPERATION : SUMMARY;
    }

    public static String keys(boolean hasKit) {
        return hasKit ? "biotech.card.keys.structure" : "biotech.card.keys.setup";
    }

    public boolean showManufacture(boolean advanced) {
        return this == SETUP || advanced && this != OPERATION;
    }
}
