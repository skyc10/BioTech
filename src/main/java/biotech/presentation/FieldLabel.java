package biotech.presentation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.ToIntFunction;

/** Localized public reference text. The caller supplies its font metrics in scaled screen units. */
public final class FieldLabel {

    private final String name, badge, route, detail, summary, recipe, compact;

    public FieldLabel(String name, String badge, String route, String detail, String summary, String recipe,
        String compact) {
        this.name = name;
        this.badge = badge;
        this.route = route;
        this.detail = detail;
        this.summary = summary;
        this.recipe = recipe;
        this.compact = compact;
    }

    /** Keep the top strip, chat, hotbar and a corridor around the crosshair clear. Hide if nothing useful fits. */
    public Layout fit(int width, int height, int chatHeight, int fontHeight, ToIntFunction<String> measure) {
        if (width < 256 || height < 160 || fontHeight < 1 || fontHeight > 32 || name.isEmpty()) return null;
        int pitch = fontHeight + 2;
        int bottom = height - Math.max(70, 38 + Math.min(height, Math.max(0, chatHeight)));
        int rows = Math.min(5, (bottom - 60 - 8) / pitch);
        if (rows < 2) return null;
        int limit = Math.min(208, width / 2 - 28) - 14;
        int badgeWidth = measure.applyAsInt(badge);
        boolean showBadge = !badge.isEmpty() && badgeWidth <= limit / 3;
        int extra = showBadge ? badgeWidth + 12 : 0;
        String title = clip(name, limit - extra, measure);
        if (title.isEmpty()) return null;
        // A truncated circuit or quantity could send the player to the wrong recipe.
        String make = fits(recipe, limit, measure) ? recipe : fits(compact, limit, measure) ? compact : "";
        int available = rows - 1 - (make.isEmpty() ? 0 : 1);
        List<String> lines = wrap(detail, available, limit, measure);
        if (lines == null) lines = wrap(summary, available, limit, measure);
        if (lines == null) lines = Collections.emptyList();
        String path = lines.size() < available && fits(route, limit, measure) ? route : "";
        if (make.isEmpty() && path.isEmpty() && lines.isEmpty()) return null;

        int used = 1 + lines.size() + (path.isEmpty() ? 0 : 1) + (make.isEmpty() ? 0 : 1);
        int heightUsed = 8 + used * pitch;
        int top = Math.max(60, Math.min(height / 3, bottom - heightUsed));
        int span = Math.max(measure.applyAsInt(title) + extra, measure.applyAsInt(path));
        span = Math.max(span, measure.applyAsInt(make));
        for (String line : lines) span = Math.max(span, measure.applyAsInt(line));
        return new Layout(top, span + 14, heightUsed, pitch, title, showBadge ? badge : "", path, lines, make);
    }

    private static boolean fits(String text, int limit, ToIntFunction<String> measure) {
        return !text.isEmpty() && measure.applyAsInt(text) <= limit;
    }

    /** An interaction hint either fits in full or yields to the shorter atlas step. */
    private static List<String> wrap(String text, int rows, int limit, ToIntFunction<String> measure) {
        if (rows < 1 || text.isEmpty()) return null;
        if (fits(text, limit, measure)) return Collections.singletonList(text);
        if (rows < 2) return null;
        int end = prefix(text, limit, measure);
        if (end == 0) return null;
        int space = text.lastIndexOf(' ', end);
        if (space > end / 2 && fits(
            text.substring(space)
                .trim(),
            limit,
            measure)) end = space;
        String tail = text.substring(end)
            .trim();
        if (!fits(tail, limit, measure)) return null;
        List<String> lines = new ArrayList<>(2);
        lines.add(
            text.substring(0, end)
                .trim());
        lines.add(tail);
        return Collections.unmodifiableList(lines);
    }

    private static String clip(String text, int limit, ToIntFunction<String> measure) {
        if (fits(text, limit, measure)) return text;
        int end = prefix(text, limit - measure.applyAsInt("…"), measure);
        return end == 0 ? ""
            : text.substring(0, end)
                .trim() + "…";
    }

    private static int prefix(String text, int limit, ToIntFunction<String> measure) {
        int end = 0;
        while (end < text.length()) {
            int next = text.offsetByCodePoints(end, 1);
            if (measure.applyAsInt(text.substring(0, next)) > limit) break;
            end = next;
        }
        return end;
    }

    public static final class Layout {

        public final int left = 8, top, width, height, pitch;
        public final String title, badge, path, recipe;
        public final List<String> lines;

        private Layout(int top, int width, int height, int pitch, String title, String badge, String path,
            List<String> lines, String recipe) {
            this.top = top;
            this.width = width;
            this.height = height;
            this.pitch = pitch;
            this.title = title;
            this.badge = badge;
            this.path = path;
            this.lines = lines;
            this.recipe = recipe;
        }
    }
}
