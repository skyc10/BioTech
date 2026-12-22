package biotech.platform.gtnh.ui;

import java.util.Collections;
import java.util.function.Supplier;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.DynamicDrawable;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.ScrollingTextWidget;

import biotech.presentation.ArchivePage;

/** Fixed 304 by 228 canvas. Each of seven rows fits 28 full-width or 42 typical Latin glyphs. */
final class ArchivePaper {

    static final int WIDTH = 304;
    static final int HEIGHT = 228;
    static final int ROWS = 7;

    private static final ArchivePage EMPTY = new ArchivePage(
        "",
        "",
        "",
        "",
        false,
        Collections.emptyList(),
        "",
        "",
        "");
    private static final int INK = 0xFF302C26;
    private static final int COPPER = 0xFF844125;
    private static final int TEAL = 0xFF205451;
    private static final int CREAM = 0xFFFFF8E9;

    private static final class Assembly {

        static final IDrawable GRID = ArchiveArt.assembly();
    }

    private final PanelSyncManager sync;
    private final IDrawable book = ArchiveArt.landscape(false);
    private final IDrawable album = ArchiveArt.landscape(true);
    private ArchiveChannel.Frame frame;
    private ArchivePage page = EMPTY;
    private IDrawable scenery;
    private String[] rows = new String[0];
    private String[] headings = new String[0];
    private final String[] ports = new String[5];

    ArchivePaper(PanelSyncManager sync) {
        this.sync = sync;
    }

    void display(ArchiveChannel.Frame value) {
        frame = value;
        page = value == null ? EMPTY : value.page;
        // Clear an old picture immediately, even before MUI updates visibility on the next tick.
        scenery = null;
        if (sync.isClient() && frame != null && !visible(0) && !visible(1) && !visible(2)) {
            scenery = page.album ? ArchiveArt.photograph(page.illustration, album) : book;
        }
        rows = PanelText.rows(page.text, ROWS);
        headings = page.diagram ? rows[0].split("\t") : new String[0];
        for (int i = 0; i < ports.length; i++) {
            String row = page.diagram && rows.length > i + 1 ? rows[i + 1] : "";
            int split = row.indexOf('\t');
            ports[i] = split < 0 ? "" : row.substring(split + 1);
        }
    }

    private IDrawable variant(IDrawable book, IDrawable photo) {
        return new DynamicDrawable(() -> page.album ? photo : book);
    }

    ModularPanel build() {
        ModularPanel panel = ModularPanel.defaultPanel(ArchivePanel.NAME, WIDTH, HEIGHT)
            .background(
                variant(ArchiveArt.cover(false), ArchiveArt.cover(true)),
                new DynamicDrawable(() -> page.diagram ? Assembly.GRID : null))
            .disableHoverBackground()
            .child(line(34, 8, 209, 11, () -> page.section).color(() -> page.album ? TEAL : COPPER))
            .child(line(24, 21, 220, 15, () -> page.title).scale(1.15F))
            .child(
                ButtonWidget.panelCloseButton()
                    .size(14));
        for (int i = 0; i < ROWS; i++) {
            int row = i;
            panel.child(line(25, 45 + row * 12, 264, 11, () -> body(row)));
        }
        // A variable-width font cannot align the three layers or port legend by counting spaces.
        for (int i = 0; i < 4; i++) {
            int column = i;
            panel.child(
                line(i == 3 ? 231 : 25 + i * 72, 45, 54, 11, () -> column < headings.length ? headings[column] : "")
                    .textAlign(Alignment.Center)
                    .setEnabledIf(widget -> page.diagram));
        }
        for (int i = 0; i < ports.length; i++) {
            int row = i;
            panel.child(line(231, 57 + row * 12, 58, 11, () -> ports[row]).setEnabledIf(widget -> page.diagram));
        }
        panel.child(
            line(25, 131, 264, 11, () -> page.footer).color(() -> page.album ? TEAL : COPPER)
                .textAlign(Alignment.CenterRight));
        // A quiet landscape uses only the area left blank on leaves with no answers.
        panel.child(
            new DynamicDrawable(() -> scenery).asWidget()
                .pos(24, 146)
                .size(266, 46)
                .disabled()
                .setEnabledIf(widget -> scenery != null));
        for (int i = 0; i < 3; i++) {
            panel.child(control(i, 24, 146 + i * 16, 266, 14));
            panel.child(control(ArchivePage.PREVIOUS + i, 24 + i * 90, 199, 86, 18));
        }
        return panel;
    }

    private String body(int row) {
        if (row >= rows.length || (page.diagram && row < ROWS - 1)) return "";
        return rows[row];
    }

    private static ScrollingTextWidget line(int x, int y, int width, int height, Supplier<String> label) {
        // Keep each row independent. Wide resource-pack glyphs can scroll on hover instead of wrapping into a
        // neighbour.
        return new ScrollingTextWidget(IKey.dynamic(() -> PanelText.line(label.get()))).pos(x, y)
            .size(width, height)
            .shadow(false)
            .color(INK);
    }

    private boolean visible(int button) {
        return frame != null && ArchiveChannel.visible(page.label(button));
    }

    private ButtonWidget<?> control(int button, int x, int y, int width, int height) {
        boolean nav = button >= ArchivePage.PREVIOUS;
        IDrawable background = nav ? variant(fill(0xFF73412D), fill(0xFF215351))
            : variant(fill(0xFFF3DEB8), fill(0xFFD5E4D7));
        IDrawable hover = nav ? variant(fill(0xFF9B512D), fill(0xFF236F67))
            : variant(fill(0xFFFFE9B7), fill(0xFFC1E6D0));
        IDrawable edge = variant(fill(0xFFB4834F).hollow(), fill(0xFF719180).hollow());
        int inset = nav ? 4 : 10;
        return new ButtonWidget<>().pos(x, y)
            .size(width, height)
            .background(background, edge)
            .hoverBackground(hover, variant(fill(COPPER).hollow(), fill(TEAL).hollow()))
            .child(
                line(inset, 0, width - inset * 2, height, () -> page.label(button))
                    .textAlign(nav ? Alignment.Center : Alignment.CenterLeft)
                    .color(nav ? CREAM : INK))
            .disabled()
            .setEnabledIf(widget -> visible(button))
            .onMousePressed(mouse -> {
                if (mouse != 0 || !sync.isClient() || !visible(button)) return false;
                ArchiveChannel.Frame current = frame;
                sync.callSyncedAction(ArchivePanel.ACTION, packet -> current.writeAction(packet, button));
                return true;
            });
    }

    private static Rectangle fill(int color) {
        return new Rectangle().color(color);
    }
}
