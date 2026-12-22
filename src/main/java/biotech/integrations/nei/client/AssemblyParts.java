package biotech.integrations.nei.client;

import static biotech.integrations.nei.client.RouteHandler.label;
import static biotech.integrations.nei.client.RoutePanel.rect;
import static biotech.integrations.nei.client.RoutePanel.text;

import java.awt.Point;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import org.lwjgl.opengl.GL11;

import codechicken.nei.guihook.GuiContainerManager;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Bill of materials for one diagram or layer, in first appearance order. Each position contributes one block. */
@SideOnly(Side.CLIENT)
final class AssemblyParts {

    private static final int COLUMNS = 4, PAGE_SIZE = COLUMNS * 4;
    private static final int LEFT = 4, TOP = 41, STEP_X = 40, STEP_Y = 21;
    private static final int PREVIOUS = 4, NEXT = 142;
    private static final int INK = 0xff173335, MINT = 0xff96ebcf, GOLD = 0xffffdb82;
    private final List<Part> parts = new ArrayList<>();
    private int page, total;

    private static final class Part {

        final ItemStack icon;
        int count = 1;

        Part(ItemStack stack) {
            icon = stack.copy();
            icon.stackSize = 1;
        }
    }

    void prepare(List<ItemStack> visible) {
        parts.clear();
        page = 0;
        total = visible.size();
        cells: for (ItemStack stack : visible) {
            for (Part part : parts) {
                if (part.icon.isItemEqual(stack) && ItemStack.areItemStackTagsEqual(part.icon, stack)) {
                    part.count++;
                    continue cells;
                }
            }
            parts.add(new Part(stack));
        }
    }

    private Part hovered(Point mouse) {
        if (mouse == null || mouse.x < LEFT || mouse.y < TOP) return null;
        int x = mouse.x - LEFT, y = mouse.y - TOP;
        if (x >= COLUMNS * STEP_X || y >= PAGE_SIZE / COLUMNS * STEP_Y
            || x % STEP_X >= STEP_X - 2
            || y % STEP_Y >= STEP_Y - 2) return null;
        int index = page * PAGE_SIZE + y / STEP_Y * COLUMNS + x / STEP_X;
        return index < parts.size() ? parts.get(index) : null;
    }

    ItemStack itemAt(Point mouse) {
        Part part = hovered(mouse);
        return part == null ? null : part.icon.copy();
    }

    private static boolean button(Point mouse, int left) {
        return mouse != null && mouse.x >= left && mouse.x < left + 20 && mouse.y >= 24 && mouse.y < 38;
    }

    boolean click(Point mouse, int button) {
        if (button != 0 || parts.size() <= PAGE_SIZE) return false;
        int change = button(mouse, PREVIOUS) ? -1 : button(mouse, NEXT) ? 1 : 0;
        if (change == 0) return false;
        page = Math.floorMod(page + change, pages());
        return true;
    }

    private int pages() {
        return (parts.size() + PAGE_SIZE - 1) / PAGE_SIZE;
    }

    private static void arrow(FontRenderer font, Point mouse, int left, String glyph) {
        rect(left, 24, 20, 14, button(mouse, left) ? GOLD : MINT);
        text(font, glyph, left, 27, 20, INK, true);
    }

    void draw(Point mouse) {
        FontRenderer font = Minecraft.getMinecraft().fontRenderer;
        Part hot = hovered(mouse);
        int start = page * PAGE_SIZE, length = Math.min(PAGE_SIZE, parts.size() - start);
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glPushMatrix();
        try {
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glColor4f(1, 1, 1, 1);
            String summary = StatCollector
                .translateToLocalFormatted("biotech.route.nei.parts.summary", parts.size(), total);
            if (pages() > 1) {
                arrow(font, mouse, PREVIOUS, "<");
                arrow(font, mouse, NEXT, ">");
                summary += "   " + (page + 1) + "/" + pages();
                text(font, summary, 25, 27, 116, MINT, true);
            } else text(font, summary, 5, 27, 156, MINT, true);
            for (int i = 0; i < length; i++) {
                Part part = parts.get(start + i);
                int x = LEFT + i % COLUMNS * STEP_X, y = TOP + i / COLUMNS * STEP_Y;
                rect(x, y, STEP_X - 2, STEP_Y - 2, hot == part ? GOLD : 0xff557378);
                rect(x + 1, y + 1, 17, 17, hot == part ? 0xfff9edc3 : 0xffc7d7d2);
                rect(x + 18, y + 1, 19, 17, 0xff243f44);
                text(font, Integer.toString(part.count), x + 19, y + 5, 17, hot == part ? GOLD : MINT, true);
            }
            String name = hot == null ? label("parts.example") : hot.icon.getDisplayName();
            String amount = hot == null ? "" : "×" + hot.count + "    ";
            text(font, name, 5, 134, 156, INK, true);
            text(font, amount + label("parts.keys"), 5, 146, 156, INK, true);

            RenderHelper.enableGUIStandardItemLighting();
            for (int i = 0; i < length; i++) {
                GL11.glColor4f(1, 1, 1, 1);
                GuiContainerManager.drawItem(
                    LEFT + i % COLUMNS * STEP_X + 1,
                    TOP + i / COLUMNS * STEP_Y + 1,
                    parts.get(start + i).icon);
            }
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }
}
