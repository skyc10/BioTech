package biotech.content.plan.story;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Properties;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import biotech.content.plan.Era;
import biotech.content.plan.story.Operations.View;
import biotech.presentation.ArchivePage;

/** Public, read-only route through the fifteen team receipts. Does not have a story reader or a player log. */
public final class EvePath {

    public enum Project {
        NORMAL,
        UNCHECKED,
        SURVEYED,
        STUDIED,
        REBOOK,
        HARBOUR,
        UNAVAILABLE
    }

    /** A validated instantaneous view. Only the server knows which project is currently payable. */
    public static final class State {

        private final EnumSet<Era> earned;
        public final Project project;
        public final boolean away;

        public State(EnumSet<Era> earned, Project project, boolean away) {
            this.earned = earned.clone();
            this.project = project;
            this.away = away;
        }

        public static State unavailable() {
            return new State(EnumSet.noneOf(Era.class), Project.UNAVAILABLE, false);
        }

        public boolean has(Era tier) {
            return earned.contains(tier);
        }

        public Era target() {
            if (project == Project.UNAVAILABLE) return null;
            for (Era era : STAGES) {
                if (!earned.contains(era)) return era == Era.UXV && project == Project.REBOOK ? Era.UMV : era;
            }
            return null;
        }

        private String advice(Era tier) {
            if (tier == Era.UMV || tier == Era.UXV) {
                if (project == Project.HARBOUR) return "harbour";
                if (project == Project.REBOOK) return "rebook";
            }
            if (earned.contains(tier)) return "recorded";
            if (tier.ordinal() >= Era.UHV.ordinal() && away) return "away";
            if (tier == Era.UHV) {
                if (project == Project.UNCHECKED) return "unchecked";
                if (project == Project.SURVEYED) return "surveyed";
                if (project == Project.STUDIED) return "studied";
            }
            return tier == target() ? "now" : "preview";
        }
    }

    private static final Era[] STAGES = Era.values();
    private static final Era[][] GROUPS = { { Era.ULV, Era.LV, Era.MV }, { Era.HV, Era.EV }, { Era.IV, Era.LUV },
        { Era.ZPM, Era.UV }, { Era.UHV, Era.UEV }, { Era.UIV, Era.UMV, Era.UXV, Era.MAX } };

    private final Operations manual;
    private final Edition chinese = new Edition("zh_CN", 28);
    private final Edition english = new Edition("en_US", 42);

    public EvePath(Operations manual) throws IOException {
        this.manual = manual;
    }

    /** Read the bundled public strings once per server. Never consult a client locale or a resource pack. */
    private static final class Edition {

        private final Properties labels = new Properties();
        private final EnumMap<Era, String> tasks = new EnumMap<>(Era.class);
        private final String help, finished, fault;

        Edition(String language, int width) throws IOException {
            String path = "/assets/biotech/lang/" + language + ".lang";
            try (InputStream source = EvePath.class.getResourceAsStream(path)) {
                if (source == null) throw new IOException("Missing public EVE guide");
                labels.load(new InputStreamReader(source, StandardCharsets.UTF_8));
            }
            for (Era era : STAGES) tasks.put(era, rows(era.key.substring(era.key.indexOf(':') + 1), 6, width));
            help = rows("help", 7, width);
            finished = rows("finish", 6, width);
            fault = rows("fault", 3, width);
            for (String key : new String[] { "now", "preview", "recorded", "unchecked", "surveyed", "studied", "away",
                "rebook", "harbour", "legend", "route", "team", "details", "parts", "back", "previous", "next", "map",
                "suggest", "continue", "help", "done", "pending", "complete", "fault", "check", "diagram" })
                check(key, width);
            for (int i = 1; i <= GROUPS.length; i++) check("group." + i, 12);
            labels.keySet()
                .removeIf(
                    key -> !key.toString()
                        .startsWith("biotech.path."));
        }

        private String get(String key) {
            return labels.getProperty("biotech.path." + key);
        }

        private String check(String key, int width) throws IOException {
            String text = get(key);
            if (text == null || text.trim()
                .isEmpty()
                || text.codePointCount(0, text.length()) > width
                || text.indexOf('\u00a7') >= 0
                || text.chars()
                    .anyMatch(Character::isISOControl))
                throw new IOException("Invalid EVE guide line " + key);
            return text;
        }

        private String rows(String name, int count, int width) throws IOException {
            String[] lines = new String[count];
            for (int i = 0; i < count; i++) lines[i] = check(name + "." + (i + 1), width);
            return String.join("\n", lines);
        }

        private String map(State status) {
            StringBuilder rows = new StringBuilder(get("legend"));
            int i = 0;
            for (Era[] group : GROUPS) {
                rows.append('\n')
                    .append(get("group." + (++i)));
                for (Era stage : group) {
                    rows.append(" ");
                    if (status.earned.contains(stage)) rows.append('[')
                        .append(stage.label)
                        .append(']');
                    else rows.append(stage.label);
                }
            }
            return rows.toString();
        }
    }

    public ArchivePage.Session open(BooleanSupplier allowed, Supplier<State> status, boolean english) {
        return allowed.getAsBoolean() ? new Cursor(allowed, status, english) : null;
    }

    private enum Tab {
        TASK,
        MAP,
        HELP,
        MANUAL
    }

    private final class Cursor implements ArchivePage.Session {

        private final BooleanSupplier access;
        private final Supplier<State> status;
        private boolean en;
        private Tab tab = Tab.TASK;
        private View view = View.INSTRUCTIONS;
        // Null follows new team receipts. A deliberate page selection stays put until the player resumes.
        private Era focus;

        Cursor(BooleanSupplier access, Supplier<State> status, boolean en) {
            this.access = access;
            this.status = status;
            this.en = en;
        }

        @Override
        public boolean allowed() {
            return access.getAsBoolean();
        }

        private Era tier(State state) {
            if (focus != null) return focus;
            Era next = state.target();
            return next == null ? Era.MAX : next;
        }

        @Override
        public ArchivePage page() {
            if (!allowed()) return null;
            State state = status.get();
            return allowed() ? render(state) : null;
        }

        private ArchivePage render(State state) {
            Edition text = en ? english : chinese;
            String language = en ? "中文" : "English";
            if (state.project == Project.UNAVAILABLE) return new ArchivePage(
                "EVE",
                text.get("fault"),
                text.fault,
                text.get("check"),
                false,
                Arrays.asList("", "", language),
                "",
                "",
                "");
            Era stage = tier(state), next = state.target();
            String count = text.get("team") + " " + state.earned.size() + "/" + STAGES.length;
            String suggestion = next == null ? text.get("continue") : text.get("suggest") + " " + next.label;
            String footer = count + " · " + (next == null ? text.get("complete") : suggestion);
            if (tab == Tab.MAP || tab == Tab.HELP) {
                boolean map = tab == Tab.MAP;
                return new ArchivePage(
                    "EVE · " + text.get("route"),
                    text.get(map ? "map" : "help"),
                    map ? text.map(state) : text.help,
                    footer,
                    false,
                    Arrays.asList(suggestion, text.get(map ? "help" : "map"), language),
                    "",
                    text.get("back"),
                    "");
            }
            String mark = text.get(state.earned.contains(stage) ? "done" : "pending");
            ArchivePage sheet = manual.sheet(stage, view, en, text.get("back"), mark + " · " + footer);
            if (tab == Tab.MANUAL) return sheet;
            boolean finished = stage == Era.MAX && state.earned.contains(stage);
            String lines = text.get(state.advice(stage)) + "\n" + (finished ? text.finished : text.tasks.get(stage));
            return new ArchivePage(
                "EVE · " + stage.label + " · " + mark,
                sheet.title,
                lines,
                footer,
                false,
                Arrays.asList(text.get(stage == Era.EV ? "diagram" : "details"), text.get("parts"), language),
                stage == Era.ULV ? "" : text.get("previous"),
                text.get("map"),
                stage == Era.MAX ? "" : text.get("next"));
        }

        @Override
        public boolean press(int button) {
            if (!allowed()) return false;
            State state = status.get();
            if (!allowed() || render(state).label(button)
                .isEmpty()) return false;
            if (button == 2) {
                en = !en;
                return true;
            }
            if (tab == Tab.MAP || tab == Tab.HELP) {
                if (button == 0) focus = null;
                if (button == 1) tab = tab == Tab.MAP ? Tab.HELP : Tab.MAP;
                else tab = Tab.TASK;
                return true;
            }
            Era current = tier(state);
            if (button == ArchivePage.INDEX) {
                tab = tab == Tab.TASK ? Tab.MAP : Tab.TASK;
                view = View.INSTRUCTIONS;
            } else if (button == ArchivePage.NEXT || button == ArchivePage.PREVIOUS) {
                focus = STAGES[current.ordinal() + (button == ArchivePage.NEXT ? 1 : -1)];
                view = View.INSTRUCTIONS;
            } else {
                focus = current;
                View requested = button == 1 ? View.SUPPLIES : tab == Tab.TASK ? View.INSTRUCTIONS : View.ASSEMBLY;
                view = tab == Tab.MANUAL && view == requested ? View.INSTRUCTIONS : requested;
                tab = Tab.MANUAL;
            }
            return true;
        }
    }
}
