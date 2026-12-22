package biotech.platform.gtnh.ui;

/** The GTNH font draws U+3000 as a box. Substitute two spaces only when laying out the synchronized text. */
final class PanelText {

    private PanelText() {}

    static String line(String label) {
        if (label == null) return "";
        String text = breaks(label);
        if (text.indexOf('\n') >= 0) text = text.replace("\n", "  ");
        return text.indexOf('\u3000') < 0 ? text : text.replace("\u3000", "  ");
    }

    static String[] rows(String text, int limit) {
        // Keep intentional blank lines and diagram tabs. Overflow scrolls in the last row.
        String[] rows = breaks(text).split("\n", limit);
        for (int i = 0; i < rows.length; i++) rows[i] = line(rows[i]);
        return rows;
    }

    private static String breaks(String text) {
        return text.indexOf('\r') < 0 ? text
            : text.replace("\r\n", "\n")
                .replace('\r', '\n');
    }
}
