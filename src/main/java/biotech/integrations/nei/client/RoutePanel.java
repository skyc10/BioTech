package biotech.integrations.nei.client;

import static biotech.integrations.nei.client.RouteHandler.HEIGHT;
import static biotech.integrations.nei.client.RouteHandler.WIDTH;
import static biotech.integrations.nei.client.RouteHandler.label;

import java.awt.Point;
import java.util.List;
import java.util.Locale;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.util.StatCollector;

import org.lwjgl.opengl.GL11;

import biotech.content.gtnh.guide.GuideBook.Kind;
import biotech.content.gtnh.guide.GuideBook.Text;
import biotech.integrations.nei.client.RouteHandler.Card;
import codechicken.nei.PositionedStack;
import codechicken.nei.recipe.GuiRecipe;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Fixed 166-wide NEI canvas. Slots, hover and navigation remain native to NEI. */
@SideOnly(Side.CLIENT)
final class RoutePanel {

    private static final int PAPER = 0xffeef3ed, INK = 0xff193535, MUTED = 0xff405d5a;
    private static final int BORDER = 0xff314c50, FONT = 0xfff7faf4;

    private RoutePanel() {}

    private static int accent(Kind kind) {
        switch (kind) {
            case TRANSFER:
                return 0xfff6cd79;
            case OPERATION:
                return 0xffa4dcfa;
            default:
                return 0xff97e8b3;
        }
    }

    static void begin() {
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_COLOR_BUFFER_BIT);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glColor4f(1, 1, 1, 1);
    }

    static void background(Card card) {
        begin();
        try {
            int color = accent(card.page.kind);
            rect(0, 0, WIDTH, card.height(), BORDER);
            rect(1, 1, WIDTH - 2, 20, INK);
            rect(2, 1, 20, 20, 0xff52706d);
            rect(134, 4, 28, 14, color);
            rect(1, 22, WIDTH - 2, 56 + card.padding, 0xffd7e3de);
            rect(1, 79 + card.padding, WIDTH - 2, HEIGHT - 80, PAPER);
            rect(1, 79 + card.padding, 2, HEIGHT - 80, color);
            if (card.footerRows > 0) {
                rect(1, HEIGHT, WIDTH - 2, card.summaryTop() - HEIGHT - 1, 0xffdae7df);
            }
            if (!card.page.layout.isEmpty()) {
                int left = 83 - card.gridWidth * 9;
                int top = 50 + card.padding / 2 - card.gridRows * 9;
                for (int i = 0; i < card.gridRows; i++) {
                    for (int j = 0; j < card.gridWidth; j++) {
                        rect(left + j * 18, top + i * 18, 17, 17, 0xffc7d7d2);
                    }
                }
                int mid = 50 + card.padding / 2;
                rect(19, mid - 12, 2, 14, INK);
                for (int i = 0; i < 5; i++) rect(19 - i, mid - 14 + i, 2 + i * 2, 1, INK);
            }
            wells(card.inputs, 0);
            wells(card.results, 0);
            wells(card.references, 1);
            if (!card.page.layout.isEmpty()) {
                // Outline the block the player looked up. Empty cells remain visible and measurable.
                int x = card.focusX - 9, y = card.focusY - 9;
                rect(x, y, 18, 1, INK);
                rect(x, y + 17, 18, 1, INK);
                rect(x, y, 1, 18, INK);
                rect(x + 17, y, 1, 18, INK);
            }
            if (card.paired) {
                int center = card.rolled ? 50 : 56;
                for (int dy = -4; dy <= 4; dy++) rect(89 - Math.abs(dy), center + dy, 2, 1, INK);
                if (card.page.kind == Kind.TRANSFER) {
                    for (int x = 74; x < 88; x += 5) rect(x, center, 3, 1, INK);
                } else rect(74, center, 16, 1, INK);
            }
        } finally {
            GL11.glPopAttrib();
        }
    }

    private static void wells(List<PositionedStack> slots, int start) {
        for (int i = start; i < slots.size(); i++) {
            PositionedStack slot = slots.get(i);
            rect(slot.relx - 1, slot.rely - 1, 18, 18, 0xff78918e);
            rect(slot.relx, slot.rely, 17, 17, 0xfffafdf8);
            rect(slot.relx, slot.rely, 16, 16, 0xffb8ccc5);
        }
    }

    static void rect(int left, int top, int width, int height, int color) {
        Gui.drawRect(left, top, left + width, top + height, color);
    }

    static void foreground(Card card, int recipe) {
        begin();
        try {
            FontRenderer font = Minecraft.getMinecraft().fontRenderer;
            Gui screen = Minecraft.getMinecraft().currentScreen;
            Point mouse = screen instanceof GuiRecipe ? ((GuiRecipe<?>) screen).getRecipeMousePosition(recipe) : null;
            text(font, StatCollector.translateToLocal(card.page.titleKey()), 25, 7, 75, FONT, false);
            rect(103, 4, 28, 14, RouteHandler.onPath(mouse) ? 0xffffdb82 : 0xff9aefd4);
            text(font, PathHandler.label("map"), 104, 7, 26, INK, true);
            if (card.machineButton) rect(134, 4, 28, 14, card.onMachine(mouse) ? 0xffffdb82 : 0xff9aefd4);
            String badge = card.machineButton ? "machine"
                : card.page.kind.name()
                    .toLowerCase(Locale.ROOT);
            text(font, label(badge), 135, 7, 26, INK, true);
            if (!card.page.layout.isEmpty()) {
                int mid = 50 + card.padding / 2;
                text(font, label("north"), 4, mid + 6, 32, INK, true);
                text(font, label("level"), 130, mid - 12, 32, MUTED, true);
                boolean hot = card.onButton(mouse);
                rect(131, mid, 30, 15, BORDER);
                rect(132, mid + 1, 28, 12, hot ? 0xffffdb82 : 0xff9aefd4);
                text(font, "3D", 132, mid + 3, 28, INK, true);
            } else if (!card.paired && card.inputs.isEmpty() && card.results.isEmpty()) {
                boolean links = card.references.size() > 1;
                text(font, label(links ? "stationary" : "preview"), 6, links ? 26 : 39, 154, MUTED, true);
                text(font, label(links ? "trace" : "station"), 5, links ? 65 + card.padding : 54, 156, INK, true);
            } else if (card.paired && !card.rolled) {
                boolean move = card.page.kind == Kind.TRANSFER;
                text(font, label(move ? "from" : "inputs"), 5, 26, 66, MUTED, true);
                text(font, label(move ? "to" : "outputs"), 95, 26, 66, MUTED, true);
            } else if (!card.paired) {
                text(font, label(card.inputs.isEmpty() ? "outputs" : "check"), 5, 26, 156, MUTED, true);
            }
            if (card.footerRows > 0) {
                text(font, label("links"), 4, HEIGHT - 1 + card.footerRows * 9, 33, MUTED, true);
            }
            if (card.chances.length > 2) {
                text(font, label("cycle.slots"), 6, 56, 66, INK, true);
            } else {
                for (int i = 0; i < card.chances.length; i++) {
                    text(font, card.chances[i], 6, 51 + i * 11, 66, INK, true);
                }
            }
            int y = 83 + card.padding + (4 - card.page.lines.size()) * 5;
            for (Text line : card.page.lines) {
                text(font, RouteHandler.translate(line), 7, y, 154, INK, false);
                y += 11;
            }
            if (card.page.cost != null) {
                int top = card.summaryTop();
                rect(1, top, WIDTH - 2, Card.SUMMARY_HEIGHT - 1, INK);
                text(font, card.summary(), 5, top + 3, 156, card.onSummary(mouse) ? 0xffffdb82 : FONT, true);
            }
        } finally {
            GL11.glPopAttrib();
        }
    }

    static void text(FontRenderer font, String line, int x, int y, int width, int color, boolean center) {
        int measured = font.getStringWidth(line);
        float scale = measured > width ? (float) width / measured : 1F;
        GL11.glPushMatrix();
        try {
            int dx = center ? Math.round((width - measured * scale) / 2F) : 0;
            GL11.glTranslatef(x + dx, y + Math.round((1F - scale) * 4F), 0);
            GL11.glScalef(scale, scale, 1F);
            font.drawString(line, 0, 0, color);
        } finally {
            GL11.glPopMatrix();
        }
    }
}
