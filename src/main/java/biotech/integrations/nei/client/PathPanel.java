package biotech.integrations.nei.client;

import static biotech.integrations.nei.client.PathHandler.label;
import static biotech.integrations.nei.client.RouteHandler.WIDTH;
import static biotech.integrations.nei.client.RoutePanel.rect;
import static biotech.integrations.nei.client.RoutePanel.text;

import java.awt.Point;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;

import org.lwjgl.opengl.GL11;

import biotech.content.plan.WorkshopPaths;
import biotech.content.plan.WorkshopPaths.Path;
import biotech.integrations.nei.client.PathHandler.View;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** The index and the device rows share the same search handler and use NEI's local recipe coordinates. */
@SideOnly(Side.CLIENT)
final class PathPanel {

    private static final int INK = 0xff193535, MUTED = 0xff36585a, FRAME = 0xff314c50, PAPER = 0xffeef3ed;
    private static final int MAIN = 0xff98e8c0, OTHER = 0xffacd9f0, GOLD = 0xffffdc8b;
    private static final int HEADER = 22, PITCH = 24, FOOTER = 18, HALF = WIDTH / 2;
    static final int HEIGHT = HEADER + 6 * PITCH + FOOTER;
    private static final int CATALOGUE_STEP = 10;

    private PathPanel() {}

    static int top(int row) {
        return HEADER + PITCH * row;
    }

    static int height(Path path) {
        return path == null ? HEIGHT : top(path.devices.size()) + FOOTER;
    }

    private static boolean inside(Point mouse, int x, int y, int width, int height) {
        return mouse != null && mouse.x >= x && mouse.y >= y && mouse.x < x + width && mouse.y < y + height;
    }

    static Path entry(Point mouse) {
        int index = entryIndex(mouse, WorkshopPaths.ALL.size());
        return index < 0 ? null : WorkshopPaths.ALL.get(index);
    }

    static int entryIndex(Point mouse, int count) {
        if (!inside(mouse, 1, HEADER, WIDTH - 2, HEIGHT - HEADER - FOOTER) || mouse.x == HALF) return -1;
        int n = (mouse.y - HEADER) / CATALOGUE_STEP * 2 + mouse.x / HALF;
        return n < count ? n : -1;
    }

    static boolean index(Point mouse) {
        return inside(mouse, 128, 4, 34, 14);
    }

    static String device(Path path, Point mouse) {
        if (path == null || !inside(mouse, 1, HEADER, WIDTH - 2, PITCH * path.devices.size())) return null;
        return path.devices.get((mouse.y - HEADER) / PITCH);
    }

    static boolean make(Point mouse) {
        return mouse != null && mouse.x >= 142;
    }

    static boolean quote(Path path, Point mouse) {
        return device(path, mouse) != null && mouse.x >= 108
            && mouse.x < 140
            && (mouse.y - HEADER) % PITCH >= 12
            && (mouse.y - HEADER) % PITCH < 23;
    }

    static int turn(Path path, Point mouse) {
        int y = height(path) - 16;
        if (inside(mouse, 4, y, 16, 13)) return -1;
        return inside(mouse, WIDTH - 20, y, 16, 13) ? 1 : 0;
    }

    static void background(View card) {
        RoutePanel.begin();
        try {
            int height = height(card.path);
            rect(0, 0, WIDTH, height, FRAME);
            rect(1, 1, WIDTH - 2, 20, INK);
            rect(1, HEADER, WIDTH - 2, height - HEADER - 1, PAPER);
            rect(1, height - FOOTER, WIDTH - 2, FOOTER - 1, 0xffd0e2dc);
            if (card.path == null) return;
            for (int i = 0; i < card.path.devices.size(); i++) {
                int y = top(i);
                rect(1, y, WIDTH - 2, PITCH, i == card.focus ? 0xfffaebbc : (i % 2 == 0 ? PAPER : 0xffdce9e4));
                rect(1, y, 2, PITCH, i == card.focus ? 0xffda9336 : 0xff64908a);
                rect(5, y + 3, 18, 18, FRAME);
                rect(6, y + 4, 16, 16, 0xffcadad4);
            }
        } finally {
            GL11.glPopAttrib();
        }
    }

    static void foreground(View card, PathDevices devices, Point mouse) {
        RoutePanel.begin();
        try {
            FontRenderer font = Minecraft.getMinecraft().fontRenderer;
            if (card.path == null) catalogue(font, devices, mouse);
            else line(font, card, devices, mouse);
        } finally {
            GL11.glPopAttrib();
        }
    }

    private static void catalogue(FontRenderer font, PathDevices devices, Point mouse) {
        text(font, label("indexTitle"), 6, 7, 85, PAPER, false);
        text(font, label("primary"), 92, 7, 33, MAIN, true);
        text(font, label("option"), 126, 7, 34, OTHER, true);
        for (int i = 0; i < WorkshopPaths.ALL.size(); i++) {
            Path path = WorkshopPaths.ALL.get(i);
            boolean valid = devices.available(path);
            int x = 1 + (i % 2) * HALF, y = HEADER + CATALOGUE_STEP * (i / 2);
            int marker = path.main ? MAIN : OTHER;
            rect(
                x,
                y,
                HALF - 1,
                CATALOGUE_STEP,
                valid && entry(mouse) == path ? GOLD : ((i / 2) % 2 == 0 ? PAPER : 0xffdce9e4));
            rect(x + 1, y + 1, 15, CATALOGUE_STEP - 1, valid ? marker : 0xffadbcbc);
            text(font, Integer.toString(i + 1), x + 1, y + 1, 15, INK, true);
            text(font, label("line." + path.key), x + 18, y + 1, HALF - 21, valid ? INK : 0xff839995, false);
        }
        text(font, label("toc"), 4, HEIGHT - 13, WIDTH - 8, MUTED, true);
    }

    private static void line(FontRenderer font, View card, PathDevices devices, Point mouse) {
        Path path = card.path;
        int tint = path.main ? MAIN : OTHER;
        String badge = label(path.main ? "primary" : "option") + " " + (WorkshopPaths.ALL.indexOf(path) + 1);
        text(font, badge, 5, 7, 39, tint, true);
        text(font, label("line." + path.key), 47, 7, 78, PAPER, false);
        rect(128, 4, 34, 14, index(mouse) ? GOLD : MAIN);
        text(font, label("index"), 129, 7, 32, INK, true);
        String active = device(path, mouse);
        for (int i = 0; i < path.devices.size(); i++) {
            String id = path.devices.get(i);
            int y = top(i);
            boolean hot = id.equals(active);
            boolean quote = hot && quote(path, mouse);
            if (hot && !make(mouse) && !quote) rect(25, y + 1, 115, PITCH - 2, GOLD);
            String tier = devices.tier(id);
            text(
                font,
                card.getAuxiliaries()
                    .get(i).item.getDisplayName(),
                27,
                y + 3,
                tier.isEmpty() ? 111 : 86,
                INK,
                false);
            text(font, tier, 114, y + 3, 25, MUTED, true);
            text(font, label("step." + id), 27, y + 13, 79, MUTED, false);
            rect(108, y + 12, 32, 11, quote ? GOLD : INK);
            text(font, PathQuoteScreen.label("open"), 109, y + 14, 30, quote ? INK : PAPER, true);
            rect(142, y + 4, 20, 16, FRAME);
            rect(143, y + 5, 18, 14, hot && make(mouse) ? GOLD : tint);
            text(font, "R", 143, y + 8, 18, INK, true);
        }
        int y = height(path) - 16;
        int turn = turn(path, mouse);
        rect(4, y, 16, 13, turn < 0 ? GOLD : PAPER);
        rect(WIDTH - 20, y, 16, 13, turn > 0 ? GOLD : PAPER);
        text(font, "<", 4, y + 3, 16, INK, true);
        text(font, ">", WIDTH - 20, y + 3, 16, INK, true);
        text(font, label("legend"), 22, y + 3, WIDTH - 44, INK, true);
    }
}
