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
        return hasKit ? "biotech.hover18.structure" : "biotech.hover18.setup";
    }

    public boolean showManufacture(boolean advanced) {
        return this == SETUP || advanced && this == ASSEMBLY;
    }

    /** Leave the cursor gap and border on the side where the item tooltip can fit. Units are GUI pixels. */
    public static int textWidth(int screenWidth, int mouseX) {
        int x = Math.max(0, Math.min(screenWidth, mouseX));
        int available = Math.max(x - 20, screenWidth - x - 18);
        return Math.max(32, Math.min(248, available));
    }
}
