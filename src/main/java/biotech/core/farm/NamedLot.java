package biotech.core.farm;

import java.util.UUID;

/** An immutable first grouping. It records an observation, never a seed balance or a production calibration. */
public final class NamedLot {

    public static final int VERSION = 1;
    public static final int MAX_NAME_LENGTH = 30;

    public final UUID author;
    public final String species, name;
    public final long count;
    public final boolean scanned;
    public final int gr, ga, re;

    public NamedLot(UUID author, String species, String name, long count, boolean scanned, int gr, int ga, int re) {
        if (author == null || !validName(name)
            || count < 2
            || (scanned ? gr < 1 || ga < 1 || re < 1 : gr != 0 || ga != 0 || re != 0)) {
            throw new IllegalArgumentException("Invalid named seed group");
        }
        this.author = author;
        this.species = Crop.key(species);
        this.name = name;
        this.count = count;
        this.scanned = scanned;
        this.gr = gr;
        this.ga = ga;
        this.re = re;
    }

    /** A team can keep the discovery without showing its private label to another player. */
    public String nameFor(UUID viewer) {
        return author.equals(viewer) ? name : null;
    }

    /** Keep the exact supplied name. Never trim, truncate or silently strip control characters. */
    public static boolean validName(String name) {
        if (name == null || name.isEmpty() || name.length() > MAX_NAME_LENGTH) return false;
        boolean visible = false;
        for (int i = 0; i < name.length();) {
            int cp = name.codePointAt(i);
            int next = i + Character.charCount(cp);
            int type = Character.getType(cp);
            if (cp == 0xA7 || Character.isISOControl(cp)
                || type == Character.FORMAT
                || type == Character.SURROGATE
                || type == Character.LINE_SEPARATOR
                || type == Character.PARAGRAPH_SEPARATOR) return false;
            if (Character.isSpaceChar(cp) || Character.isWhitespace(cp)) {
                if (i == 0 || next == name.length()) return false;
            } else if (type != Character.NON_SPACING_MARK && type != Character.ENCLOSING_MARK) {
                visible = true;
            }
            i = next;
        }
        return visible;
    }
}
