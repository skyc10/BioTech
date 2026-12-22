package biotech.presentation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * One player's currently authorized leaf of the archive. No invisible text, personal answers of other players
 * or subsequent pages travel with it. Blank navigation labels mean unavailable controls.
 */
public final class ArchivePage {

    public final String section, title, text, footer;
    public final List<String> options;
    public final String previous, index, next;
    public final boolean album;
    /** Zero is the general landscape. Positive IDs refer only to pre-made, client-local photographs. */
    public final int illustration;
    /** The EV equipment sheet includes a south-facing plan. Its seven text rows remain available as a fallback. */
    public final boolean diagram;

    public static final int PREVIOUS = 3, INDEX = 4, NEXT = 5;

    public ArchivePage(String section, String title, String text, String footer, boolean album, List<String> options,
        String previous, String index, String next) {
        this(section, title, text, footer, album, options, previous, index, next, 0);
    }

    public ArchivePage(String section, String title, String text, String footer, boolean album, List<String> options,
        String previous, String index, String next, int illustration) {
        this(section, title, text, footer, album, options, previous, index, next, illustration, false);
    }

    public ArchivePage(String section, String title, String text, String footer, boolean album, List<String> options,
        String previous, String index, String next, int illustration, boolean diagram) {
        if (illustration < 0 || illustration > 11 || (!album && illustration != 0))
            throw new IllegalArgumentException("Invalid photograph");
        if (diagram && album) throw new IllegalArgumentException("Album pages cannot contain an assembly plan");
        this.diagram = diagram;
        this.illustration = illustration;
        this.section = Objects.requireNonNull(section);
        this.title = Objects.requireNonNull(title);
        this.text = Objects.requireNonNull(text);
        this.footer = Objects.requireNonNull(footer);
        this.album = album;
        if (options.size() > 3) throw new IllegalArgumentException("Only three options fit on a page");
        this.options = Collections.unmodifiableList(new ArrayList<>(options));
        this.previous = Objects.requireNonNull(previous);
        this.index = Objects.requireNonNull(index);
        this.next = Objects.requireNonNull(next);
    }

    /** Payloads from a client select a visible button only. The server owns the cursor and all action mappings. */
    public String label(int button) {
        switch (button) {
            case PREVIOUS:
                return previous;
            case INDEX:
                return index;
            case NEXT:
                return next;
            default:
                return button >= 0 && button < options.size() ? options.get(button) : "";
        }
    }

    /** Created per server player and per open screen. Never share cursors, answers or revealed paragraphs. */
    public interface Session {

        boolean allowed();

        ArchivePage page();

        boolean press(int button);
    }
}
