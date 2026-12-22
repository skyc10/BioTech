package biotech.content.plan.story;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import biotech.content.plan.Era;
import biotech.core.campaign.Progression;
import biotech.core.story.ReadingLog;

/** Server catalogue. No article, echo or letter is part of the production jar or a language file. */
public final class ShiftBook {

    static final String FRESH = "biotech:fresh_sifter";
    static final String POST = "biotech:eve/thursday";
    static final String LENS = "biotech:eve/request";
    static final String STARS = "biotech:eve/fixed";

    static final class Choice {

        final String id, label, immediate, echo;

        Choice(String[] row) {
            id = Progression.key(row[1]);
            label = row[2];
            immediate = row[3];
            echo = row[4];
        }
    }

    static final class Page {

        final String id, kind, after, section, title, goal, cue;
        private static final List<String> PHOTOS = Arrays.asList(
            "biotech:eve/scraps",
            "biotech:eve/request",
            "biotech:eve/exposure",
            "biotech:eve/fixed",
            "biotech:eve/missing",
            "biotech:eve/refusal",
            "biotech:eve/contact",
            "biotech:eve/exhibit",
            "biotech:eve/empty",
            "biotech:eve/leisure",
            POST);
        final List<String> paragraphs = new ArrayList<>();

        int illustration() {
            return album() ? PHOTOS.indexOf(id) + 1 : 0;
        }

        final List<Choice> choices = new ArrayList<>();

        Page(String[] row) {
            id = Progression.key(row[1]);
            kind = row[2];
            after = Progression.key(row[3]);
            section = row[4];
            title = row[5];
            goal = row[6];
            cue = row[7];
        }

        boolean album() {
            return "album".equals(kind);
        }

        Choice chosen(ReadingLog log) {
            for (Choice choice : choices) if (choice.id.equals(log.answer(id))) return choice;
            return null;
        }
    }

    final Map<String, Page> pages = new LinkedHashMap<>();
    final Map<String, String> fallback = new HashMap<>();
    final List<String> letter = new ArrayList<>(), sent = new ArrayList<>();

    String reveal;

    final Operations instructions;

    private ShiftBook() throws IOException {
        instructions = new Operations();
    }

    /** A tier lookup bypasses the journal entirely, even when the manuscript is present. */
    public Operations manual() {
        return instructions;
    }

    public static ShiftBook load(Reader input) throws IOException {
        ShiftBook book = new ShiftBook();
        BufferedReader reader = new BufferedReader(input);
        String header = reader.readLine();
        if (header == null || !header.matches("biotech-book-v1\\t[a-f0-9]{64}"))
            throw new IOException("Unknown book format");
        Page page = null;
        int line = 1;
        String raw;
        while ((raw = reader.readLine()) != null) {
            line++;
            String[] row = raw.split("\t", -1);
            if (line > 1024 || raw.length() > 4096
                || raw.indexOf('\u00a7') >= 0
                || raw.chars()
                    .anyMatch(c -> c != '\t' && Character.isISOControl(c)))
                throw invalid(line);
            for (String token : row) if (token.trim()
                .isEmpty()) throw invalid(line);
            switch (row[0]) {
                case "page":
                    if (row.length != 8) throw invalid(line);
                    page = new Page(row);
                    if (book.pages.put(page.id, page) != null) throw invalid(line);
                    break;
                case "p":
                    if (page == null || row.length != 2) throw invalid(line);
                    page.paragraphs.add(row[1]);
                    break;
                case "choice":
                    if (page == null || row.length != 5 || !row[1].startsWith(ReadingLog.answerPrefix(page.id)))
                        throw invalid(line);
                    for (Choice previous : page.choices) if (previous.id.equals(row[1])) throw invalid(line);
                    page.choices.add(new Choice(row));
                    break;
                case "fallback":
                    if (row.length != 3 || book.fallback.put(row[1], row[2]) != null) throw invalid(line);
                    page = null;
                    break;
                case "reveal":
                    if (row.length != 2 || book.reveal != null || row[1].length() > 40) throw invalid(line);
                    book.reveal = row[1];
                    page = null;
                    break;
                case "letter":
                case "sent":
                    if (row.length != 2) throw invalid(line);
                    ("letter".equals(row[0]) ? book.letter : book.sent).add(row[1]);
                    page = null;
                    break;
                default:
                    throw invalid(line);
            }
        }
        book.validate();
        return book;
    }

    private static IOException invalid(int line) {
        // Never echo private text or branch data to a log.
        return new IOException("Invalid story record at line " + line);
    }

    private void validate() throws IOException {
        if (pages.size() != 33 || letter.size() != 3
            || reveal == null
            || letter.stream()
                .anyMatch(value -> value.codePointCount(0, value.length()) > 100)
            || sent.isEmpty()
            || !pages.containsKey(FRESH)
            || !pages.containsKey(POST)
            || !pages.containsKey(LENS)
            || !pages.containsKey(STARS)
            || !fallback.keySet()
                .containsAll(Arrays.asList("lens", "stars", "machine", "home", "newMachine")))
            throw new IOException("Incomplete manuscript");
        int albums = 0, asides = 0;
        for (Era era : Era.values()) {
            Page page = pages.get(era.goal);
            if (page == null || !"event".equals(page.kind) || !era.goal.equals(page.after))
                throw new IOException("Missing milestone");
            if (era.aside() != null) {
                Page aside = pages.get(era.aside());
                if (aside == null || !"aside".equals(aside.kind) || !era.goal.equals(aside.after))
                    throw new IOException("Invalid optional record");
            }
        }
        for (Page page : pages.values()) {
            boolean choices = page.id.equals(Era.EV.goal) || page.id.equals(Era.UHV.goal)
                || LENS.equals(page.id)
                || STARS.equals(page.id);
            Page parent = pages.get(page.after);
            if (page.paragraphs.isEmpty() || page.choices.size() != (choices ? 3 : 0)
                || parent == null
                || (POST.equals(page.id) ? !"biotech:eve/leisure".equals(page.after) : !"event".equals(parent.kind)))
                throw new IOException("Invalid reading dependency");
            if (page.album()) {
                if (page.illustration() == 0) throw new IOException("Unmapped photograph");
                albums++;
            } else if ("aside".equals(page.kind)) asides++;
        }
        if (albums != 11 || asides != 6
            || !"variant".equals(pages.get(FRESH).kind)
            || !pages.get(FRESH).after.equals(Era.EV.goal)) throw new IOException("Invalid story index");
    }

    public String cue(Era step, boolean veteran) {
        return pages.get(step == Era.EV && !veteran ? FRESH : step.goal).cue;
    }

    public String goal(Era step) {
        return pages.get(step.goal).goal;
    }
}
