package biotech.platform.gtnh.ui;

import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.DynamicDrawable;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widget.ParentWidget;

import biotech.presentation.construction.SitePreview;
import biotech.presentation.construction.SitePreview.Line;

/** Local-only pages. No handler, control packet or world/stock read can be initiated here. */
final class SiteReadouts {

    private static final String PREFIX = "biotech.site.ui.preview.";
    private static final int PAPER = 0xFFE6F4EA, MINT = 0xFF80E7C3, GOLD = 0xFFFFCF78;
    private static final IDrawable EMPTY = fill(0xFF10272B), OLD = fill(0xFF4A4430), TARGET = fill(0xFF244954),
        TERMINAL = fill(0xFF20634D);

    private final Supplier<SitePreview> snapshot;

    SiteReadouts(Supplier<SitePreview> snapshot) {
        this.snapshot = snapshot;
    }

    ParentWidget<?> now() {
        return rows(p -> p.now, 8);
    }

    ParentWidget<?> next() {
        return rows(p -> p.next, 8);
    }

    ParentWidget<?> keep() {
        ParentWidget<?> result = rows(p -> p.keep, 162);
        result.child(
            fill(0xFF0B1C21).asWidget()
                .pos(8, 0)
                .size(150, SitePanel.PAGE_HEIGHT));
        for (int z = -SitePreview.RADIUS; z <= SitePreview.RADIUS; ++z) {
            for (int x = -SitePreview.RADIUS; x <= SitePreview.RADIUS; ++x) {
                // Both possible machine footprints lie on an axis through T. Leave empty corners as plain paper.
                if (Math.abs(x) > 2 && Math.abs(z) > 2) continue;
                result.child(cell(x, z));
            }
        }
        result.child(
            SitePanel.line(10, 162, 146, () -> text(symbol(0, 0) == 'T' ? "map" : "no_map"), GOLD)
                .textAlign(Alignment.Center));
        return result;
    }

    private ParentWidget<?> rows(Function<SitePreview, List<Line>> select, int left) {
        ParentWidget<?> result = new ParentWidget<>().size(SitePanel.WIDTH, SitePanel.PAGE_HEIGHT);
        for (int i = 0; i < SitePreview.ROWS; ++i) {
            int row = i, y = 2 + i * 16;
            int width = 296 - left;
            int base = i == 0 ? 0xFF205048 : i % 2 == 0 ? 0xFF10272B : 0xFF0B1C21;
            int tint = i == 0 ? MINT : i == 4 || i == 8 ? GOLD : PAPER;
            result.child(
                fill(base).asWidget()
                    .pos(left, y)
                    .size(width, 16))
                .child(SitePanel.line(left + 4, y + 2, width - 8, () -> caption(select, row), tint));
        }
        return result;
    }

    private String caption(Function<SitePreview, List<Line>> select, int row) {
        SitePreview current = snapshot.get();
        if (current == null) return row == 0 ? text("waiting") : "";
        List<Line> lines = select.apply(current);
        if (row >= lines.size()) return "";
        Line line = lines.get(row);
        return StatCollector.translateToLocalFormatted(PREFIX + line.key, line.args.toArray());
    }

    private ParentWidget<?> cell(int east, int south) {
        return new ParentWidget<>().pos(8 + (east + SitePreview.RADIUS) * 10, 5 + (south + SitePreview.RADIUS) * 10)
            .size(10, 10)
            .background(new DynamicDrawable(() -> tint(symbol(east, south))))
            .hoverBackground(fill(0xFF356860), fill(GOLD).hollow())
            .overlay(
                IKey.dynamic(() -> String.valueOf(symbol(east, south)))
                    .color(PAPER)
                    .shadow(false))
            .addTooltipLine(IKey.dynamic(() -> {
                char part = symbol(east, south);
                return text(part == ' ' ? "unmarked" : part == '+' ? "parent_zone" : "role." + part);
            }))
            .tooltipAutoUpdate(true);
    }

    private char symbol(int east, int south) {
        SitePreview current = snapshot.get();
        return current == null ? ' ' : current.symbol(east, south);
    }

    private static IDrawable tint(char part) {
        switch (part) {
            case ' ':
                return EMPTY;
            case '+':
            case 'A':
                return OLD;
            case 'T':
            case 'B':
            case 'P':
                return TERMINAL;
            default:
                return TARGET;
        }
    }

    private static Rectangle fill(int color) {
        return new Rectangle().color(color);
    }

    private static String text(String key) {
        return StatCollector.translateToLocal(PREFIX + key);
    }
}
