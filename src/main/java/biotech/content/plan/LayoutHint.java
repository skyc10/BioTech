package biotech.content.plan;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.ToIntFunction;

import biotech.content.plan.LayoutView.Face;
import biotech.content.plan.LayoutView.Mark;
import biotech.content.plan.LayoutView.State;
import biotech.content.plan.StructureKit.Piece;

/** One local placement card. The caller supplies translations and font metrics in scaled screen units. */
public final class LayoutHint {

    public enum Ink {
        PAPER,
        MATCH,
        MISSING,
        WRONG,
        UNKNOWN,
        REFERENCE,
        FACE
    }

    public static final class Span {

        public final int x, y;
        public final String text;
        public final Ink ink;

        private Span(int x, int y, Label label) {
            this.x = x;
            this.y = y;
            this.text = label.text;
            this.ink = label.ink;
        }
    }

    private static final String PREFIX = "biotech.layout.hud.";
    private static final int PAD = 7, GAP = 6;
    public final int left, top, width, height, pitch;
    public final List<Span> spans;

    private LayoutHint(int left, int top, int width, int height, int pitch, List<Label[]> rows) {
        this.left = left;
        this.top = top;
        this.width = width;
        this.height = height;
        this.pitch = pitch;
        List<Span> text = new ArrayList<>();
        int y = top + 5;
        for (Label[] row : rows) {
            int room = width - 2 * PAD;
            for (Label label : row) room -= label.width;
            int x = left + PAD;
            for (int i = 0; i < row.length; ++i) {
                int gap = room * i / Math.max(1, row.length - 1);
                text.add(new Span(x + gap, y, row[i]));
                x += row[i].width;
            }
            y += pitch;
        }
        spans = Collections.unmodifiableList(text);
    }

    private static final class Label {

        final String text;
        final Ink ink;
        final int width;

        Label(String text, Ink ink, ToIntFunction<String> measure) {
            this.text = text;
            this.ink = ink;
            this.width = measure.applyAsInt(text);
        }
    }

    /** Prefer a side panel. On narrow screens use four complete lines between the upper HUD and the crosshair. */
    public static LayoutHint fit(LayoutView view, boolean fits, int width, int height, int chatWidth, int chatHeight,
        int fontHeight, Function<String, String> translate, ToIntFunction<String> measure) {
        if (view == null || width < 256 || height < 180 || fontHeight < 1 || fontHeight > 32) return null;
        int pitch = fontHeight + 2;
        int bottom = height - Math.max(70, 38 + Math.min(height, Math.max(0, chatHeight)));
        int sideWidth = Math.min(256, width / 2 - 28);
        Content content = new Content(view, fits, translate, measure);
        if (sideWidth >= 200) {
            List<Label[]> rows = content.rows(false);
            int sideHeight = 8 + rows.size() * pitch;
            if (readable(rows, sideWidth)) {
                if (bottom >= 60 + sideHeight) return new LayoutHint(
                    8,
                    Math.min(height / 3, bottom - sideHeight),
                    sideWidth,
                    sideHeight,
                    pitch,
                    rows);
                int right = width - 8 - sideWidth;
                if (right >= chatWidth + 8 && height - 70 >= 80 + sideHeight)
                    return new LayoutHint(right, height - 70 - sideHeight, sideWidth, sideHeight, pitch, rows);
            }
        }
        int strip = Math.min(328, width - 16), size = 8 + 4 * pitch;
        int top = Math.min(bottom, height / 2 - 14) - size;
        List<Label[]> rows = content.rows(true);
        if (top < 52 || !readable(rows, strip)) return null;
        return new LayoutHint((width - strip) / 2, top, strip, size, pitch, rows);
    }

    /** Never cut an item tier, relative offset, count, direction, warning or command in half. */
    private static boolean readable(List<Label[]> rows, int width) {
        for (Label[] row : rows) {
            int used = 2 * PAD + (row.length - 1) * GAP;
            for (Label label : row) used += label.width;
            if (used > width) return false;
        }
        return true;
    }

    private static String signed(int value) {
        return value > 0 ? "+" + value : Integer.toString(value);
    }

    private static final class Content {

        final Label title, mode, layer, matched, missing, wrong, unknown, target, offset, face, note, off, sample;

        Content(LayoutView v, boolean fits, Function<String, String> tr, ToIntFunction<String> measure) {
            Function<String, String> word = key -> tr.apply(PREFIX + key);
            StructureKit kit = v.plan.kit;
            title = new Label(tr.apply("biotech.quote.set." + kit.id), Ink.PAPER, measure);
            String scope = v.missingOnly ? word.apply("filtered") : word.apply("layout");
            if (kit == StructureKit.T02) scope += " " + tr.apply("biotech.ui.facing." + lower(v.plan.front));
            if (kit == StructureKit.BAMBOO && v.withExtras) scope += " " + word.apply("extras");
            mode = new Label(scope, Ink.REFERENCE, measure);
            layer = new Label(
                v.layer == null ? word.apply("all") : format(word.apply("layer"), signed(v.layer)),
                Ink.FACE,
                measure);
            matched = new Label(format(word.apply("matched"), v.matched, v.total), Ink.MATCH, measure);
            missing = new Label(format(word.apply("missing"), v.missing), Ink.MISSING, measure);
            wrong = new Label(format(word.apply("wrong"), v.wrong), Ink.WRONG, measure);
            unknown = new Label(format(word.apply("unknown"), v.unknown), Ink.UNKNOWN, measure);
            note = new Label(word.apply(fits ? "check" : "risk"), fits ? Ink.REFERENCE : Ink.WRONG, measure);
            off = new Label(word.apply("off"), Ink.PAPER, measure);

            Mark m = v.focus;
            if (m == null || !m.attention() || m.cell.piece == null && !m.cell.air) {
                target = new Label(word.apply(v.unknown > 0 ? "unseen" : "no_focus"), Ink.UNKNOWN, measure);
                offset = face = sample = null;
                return;
            }
            Piece piece = m.cell.piece;
            sample = new Label(word.apply(m.cell.air ? "clearance" : "sample"), Ink.PAPER, measure);
            String name = m.cell.air ? word.apply("space")
                : piece == Piece.CONTROLLER ? tr.apply("tile.biotech.platinum_flytrap.name")
                    : tr.apply("biotech.bill.set.part." + lower(piece));
            if (kit == StructureKit.T02 && piece == Piece.INPUT)
                name = format(word.apply("LEAF".equals(m.cell.role) ? "leaves" : "salt"), name);
            target = new Label(name, m.state == State.MISSING ? Ink.MISSING : Ink.WRONG, measure);
            offset = new Label(
                format(word.apply("relative"), signed(m.cell.x), signed(m.cell.y), signed(m.cell.z)),
                Ink.PAPER,
                measure);
            String direction = m.face == Face.UP || m.face == Face.DOWN ? word.apply(lower(m.face))
                : m.face == Face.ANY ? "" : tr.apply("biotech.ui.facing." + lower(m.face));
            if (kit == StructureKit.RETURN_GALLERY && piece == Piece.MIXER && !direction.isEmpty())
                direction = format(word.apply("mixer"), direction);
            face = direction.isEmpty() ? null : new Label(direction, Ink.FACE, measure);
        }

        private List<Label[]> rows(boolean compact) {
            List<Label[]> rows = new ArrayList<>();
            if (compact) {
                rows.add(new Label[] { title, mode, layer });
                rows.add(new Label[] { matched, missing, wrong, unknown });
            } else {
                rows.add(new Label[] { title, layer });
                rows.add(new Label[] { matched, mode });
                rows.add(new Label[] { missing, wrong, unknown });
            }
            if (offset == null) rows.add(new Label[] { target });
            else if (compact) {
                rows.add(face == null ? new Label[] { target, offset } : new Label[] { target, offset, face });
            } else {
                rows.add(new Label[] { sample, target });
                rows.add(face == null ? new Label[] { offset } : new Label[] { offset, face });
            }
            rows.add(new Label[] { note, off });
            return rows;
        }

        private static String lower(Enum<?> value) {
            return value.name()
                .toLowerCase(Locale.ROOT);
        }

        private static String format(String pattern, Object... args) {
            return String.format(Locale.ROOT, pattern, args);
        }
    }
}
