package biotech.content.plan.story;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

import biotech.content.plan.Era;
import biotech.core.structure.FlytrapShape;
import biotech.presentation.ArchivePage;

/** Field instructions are public operational data. Reading a sheet never opens a story page or pays a receipt. */
public final class Operations {

    enum View {
        INSTRUCTIONS,
        SUPPLIES,
        ASSEMBLY
    }

    private static final Era[] STAGES = Era.values();
    private final Edition chinese, english;

    public Operations() throws IOException {
        chinese = new Edition("zh_CN", 28);
        english = new Edition("en_US", 42);
    }

    private static final class Edition {

        final EnumMap<Era, String[]> steps;
        final EnumMap<Era, String[]> supplies;

        Edition(String language, int columns) throws IOException {
            steps = load("operations." + language + ".tsv", columns);
            supplies = load("supplies." + language + ".tsv", columns);
            for (Era era : STAGES) {
                if (!steps.get(era)[1].equals(supplies.get(era)[1]))
                    throw new IOException("Mismatched equipment name: " + era.label);
            }
        }

        private static EnumMap<Era, String[]> load(String file, int columns) throws IOException {
            EnumMap<Era, String[]> sheets = new EnumMap<>(Era.class);
            InputStream input = Operations.class.getResourceAsStream("/biotech/plan/" + file);
            if (input == null) throw new IOException("Missing " + file);
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
                for (String line; (line = reader.readLine()) != null;) {
                    if (line.startsWith("#") || line.isEmpty()) continue;
                    String[] row = line.split("\t", -1);
                    if (row.length < 3 || row.length > 9) throw new IOException("Invalid operation length");
                    Era tier = null;
                    for (Era candidate : STAGES) if (candidate.goal.equals(row[0])) tier = candidate;
                    if (tier == null || sheets.put(tier, row) != null)
                        throw new IOException("Unrecognized or duplicate operation");
                    for (int i = 1; i < row.length; i++) {
                        String field = row[i];
                        if (field.trim()
                            .isEmpty() || field.codePointCount(0, field.length()) > (i == 1 ? 28 : columns)
                            || field.indexOf('\u00a7') >= 0
                            || field.chars()
                                .anyMatch(Character::isISOControl))
                            throw new IOException("Invalid operating note in " + file + ": " + tier.label);
                    }
                }
            }
            if (sheets.size() != STAGES.length) throw new IOException("Incomplete " + file);
            return sheets;
        }
    }

    static Era nextTask(Predicate<String> earned) {
        for (Era stage : STAGES) if (!earned.test(stage.goal)) return stage;
        return null;
    }

    /** A public manual has no access to a reading log, correspondence or a story catalogue. */
    public ArchivePage.Session open(BooleanSupplier allowed, Predicate<String> earned) {
        return openAt(allowed, earned, null, false);
    }

    public ArchivePage.Session openAt(BooleanSupplier allowed, Predicate<String> earned, Era start, boolean inEnglish) {
        return open(allowed, earned, null, start, inEnglish);
    }

    ArchivePage.Session open(BooleanSupplier allowed, Predicate<String> earned, Runnable cover) {
        return open(allowed, earned, cover, null, false);
    }

    private ArchivePage.Session open(BooleanSupplier allowed, Predicate<String> earned, Runnable cover, Era start,
        boolean inEnglish) {
        if (!allowed.getAsBoolean()) return null;
        return new ArchivePage.Session() {

            private Era tier = start == null ? current() : start;
            private View view = View.INSTRUCTIONS;
            private boolean en = inEnglish;

            private Era current() {
                Era pending = nextTask(earned);
                return pending == null ? Era.MAX : pending;
            }

            @Override
            public boolean allowed() {
                return allowed.getAsBoolean();
            }

            @Override
            public ArchivePage page() {
                if (!allowed()) return null;
                // A team may have earned later milestones out of order. Count only its actual receipts.
                Era pending = null;
                int complete = 0;
                boolean done = false;
                for (Era stage : STAGES) {
                    if (earned.test(stage.goal)) {
                        complete++;
                        if (stage == tier) done = true;
                    } else if (pending == null) pending = stage;
                }
                if (!allowed()) return null;
                String status = en ? (done ? "Done" : "Pending") + " / Team " : (done ? "本队已完成" : "本队尚未完成") + " · 进度 ";
                status += complete + "/" + STAGES.length;
                if (pending != null) status += (en ? " / Next " : " · 建议 ") + pending.label;
                String menu = cover == null ? (en ? "Current" : "当前进度") : (en ? "Cover" : "封面");
                return sheet(tier, view, en, menu, status);
            }

            @Override
            public boolean press(int button) {
                ArchivePage visible = page();
                if (visible == null || visible.label(button)
                    .isEmpty() || !allowed()) return false;
                switch (button) {
                    case 0:
                        view = view == View.ASSEMBLY ? View.INSTRUCTIONS : View.ASSEMBLY;
                        return true;
                    case 1:
                        view = view == View.SUPPLIES ? View.INSTRUCTIONS : View.SUPPLIES;
                        return true;
                    case 2:
                        en = !en;
                        return true;
                    case ArchivePage.INDEX:
                        if (cover != null) cover.run();
                        else tier = current();
                        break;
                    case ArchivePage.PREVIOUS:
                        tier = STAGES[tier.ordinal() - 1];
                        break;
                    case ArchivePage.NEXT:
                        tier = STAGES[tier.ordinal() + 1];
                        break;
                    default:
                        return false;
                }
                view = View.INSTRUCTIONS;
                return true;
            }
        };
    }

    ArchivePage sheet(Era tier, View view, boolean en, String menu, String status) {
        int pos = tier.ordinal(), total = STAGES.length;
        boolean diagram = view == View.ASSEMBLY;
        boolean supplies = view == View.SUPPLIES;
        Edition edition = en ? english : chinese;
        String[] sheet = (supplies ? edition.supplies : edition.steps).get(tier);
        String body = diagram ? shape(en)
            : String.join(
                "\n",
                Arrays.asList(sheet)
                    .subList(2, sheet.length));
        String title = diagram ? (en ? "South face, north at top" : "南向装配 · 上北下南") : sheet[1];
        String section = en ? (supplies ? "Supplies" : "Field guide") : (supplies ? "备料清单" : "设备手册");
        String back = en ? "Operating steps" : "返回操作说明";
        String plan = tier != Era.EV ? "" : diagram ? back : (en ? "Five-layer plan" : "查看五层装配图");
        String parts = supplies ? back : (en ? "Supplies and recipes" : "备料与查方");
        return new ArchivePage(
            section + " · " + tier.label + "　" + (pos + 1) + " / " + total,
            title,
            body,
            status,
            false,
            Arrays.asList(plan, parts, en ? "中文" : "English"),
            pos == 0 ? "" : (en ? "Previous" : "上一级"),
            menu,
            pos + 1 == total ? "" : (en ? "Next" : "下一级"),
            0,
            diagram);
    }

    /** Keep text-only previews useful. The diagram renderer aligns columns and labels separately. */
    private static String shape(boolean en) {
        StringBuilder text = new StringBuilder(en ? "Base\tMiddle x3\tCrown\t. air" : "底座\t中间三层\t花冠\t点为空气");
        String[] ports = en ? new String[] { "I salt", "L leaves", "O output", "E energy", "M upkeep" }
            : new String[] { "I 原料", "L 供叶", "O 输出", "E 能源", "M 维护" };
        for (int z = 0; z < 5; z++) {
            text.append('\n');
            for (int y : new int[] { 0, 1, 4 }) {
                String row = FlytrapShape.row(y, z);
                for (int i = 0; i < row.length(); i++) text.append((char) (row.charAt(i) + 0xfee0));
                if (y != 4) text.append("　　　");
            }
            text.append('\t')
                .append(ports[z]);
        }
        return text.append(en ? "\nF frame  G glass  S stem  K controller" : "\nF 框架　G 玻璃　S 花茎　K 主控")
            .toString();
    }
}
