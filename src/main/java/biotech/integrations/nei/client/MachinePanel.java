package biotech.integrations.nei.client;

import static biotech.integrations.nei.client.RouteHandler.WIDTH;
import static biotech.integrations.nei.client.RouteHandler.label;
import static biotech.integrations.nei.client.RoutePanel.rect;
import static biotech.integrations.nei.client.RoutePanel.text;

import java.awt.Point;
import java.util.List;
import java.util.Locale;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.util.StatCollector;

import org.lwjgl.opengl.GL11;

import biotech.content.gtnh.guide.GuideBook.Text;
import biotech.integrations.nei.client.RouteHandler.Card;
import biotech.presentation.ProcessCost;
import codechicken.nei.PositionedStack;
import codechicken.nei.recipe.GuiRecipe;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.enums.GTValues;
import gregtech.api.util.GTUtility;
import gregtech.common.items.ItemFluidDisplay;

/** A display-only machine recipe. Keep the original NEI stack objects, chances, search and hover providers. */
@SideOnly(Side.CLIENT)
final class MachinePanel {

    private static final int INK = 0xff191919;
    private final Card card;
    private final int rows, tanks, tankY, columns;
    final int details, height;

    MachinePanel(Card card) {
        this.card = card;
        int left = fluids(card.inputs), right = fluids(card.results);
        int items = Math.max(card.inputs.size() - left, card.results.size() - right);
        columns = items > 4 || Math.max(left, right) > 2 ? 3 : 2;
        rows = Math.max(2, (items + columns - 1) / columns);
        tanks = Math.max(1, (Math.max(left, right) + columns - 1) / columns);
        tankY = 26 + rows * 18;
        place(card.inputs, columnX(0));
        place(card.results, columnX(1));
        int start = card.page.circuit() == null ? 1 : 2;
        int linksY = tankY + tanks * 18 + 5;
        for (int i = start; i < card.references.size(); i++) {
            card.references.get(i).rely = linksY + 1 + (i - start) / 6 * 18;
        }
        details = linksY + card.footerRows * 18 + 3;
        height = details + 14 + (card.page.cost == null ? card.page.lines.size() : 3) * 10 + (card.rolled ? 10 : 0);
    }

    private int columnX(int side) {
        return 38 + side * 90 - columns * 9;
    }

    private static boolean fluid(PositionedStack s) {
        return s.item.getItem() instanceof ItemFluidDisplay;
    }

    private static int fluids(List<PositionedStack> slots) {
        int count = 0;
        for (PositionedStack slot : slots) if (fluid(slot)) count++;
        return count;
    }

    private void place(List<PositionedStack> slots, int x) {
        int liquid = 0, solid = 0;
        for (PositionedStack slot : slots) {
            boolean tank = fluid(slot);
            int i = tank ? liquid++ : solid++;
            slot.relx = x + 1 + i % columns * 18;
            slot.rely = (tank ? tankY : 22) + 1 + i / columns * 18;
        }
    }

    private static void well(int x, int y, int fill) {
        rect(x, y, 18, 18, 0xff555555);
        rect(x + 1, y + 1, 17, 17, 0xffffffff);
        rect(x + 1, y + 1, 16, 16, fill);
    }

    void background() {
        RoutePanel.begin();
        try {
            rect(0, 0, WIDTH, height - 1, 0xffc6c6c6);
            rect(0, 0, WIDTH, 1, 0xffeeeeee);
            rect(0, details - 4, WIDTH, 1, 0xff929292);
            rect(0, details - 3, WIDTH, 1, 0xffeeeeee);
            for (int side = 0; side < 2; side++) {
                int x = columnX(side);
                for (int i = 0; i < rows * columns; i++) well(x + i % columns * 18, 22 + i / columns * 18, 0xff898989);
                for (int i = 0; i < tanks * columns; i++)
                    well(x + i % columns * 18, tankY + i / columns * 18, 0xff393939);
            }
            for (PositionedStack ref : card.references) well(ref.relx - 1, ref.rely - 1, 0xff999999);
            for (int i = 0; i < 2; i++) {
                int y = 52 - i;
                int color = i == 0 ? 0xff666666 : 0xffffffff;
                rect(71, y - 2, 15, 5, color);
                for (int h = -6; h <= 6; h++) rect(86, y + h, 8 - Math.abs(h), 1, color);
            }
        } finally {
            GL11.glPopAttrib();
        }
    }

    private static String field(String key, Object... args) {
        return StatCollector.translateToLocalFormatted("biotech.machine." + key, args);
    }

    private static String number(long value) {
        return String.format(Locale.ROOT, "%,d", value);
    }

    void foreground(int recipe) {
        RoutePanel.begin();
        try {
            Minecraft mc = Minecraft.getMinecraft();
            FontRenderer font = mc.fontRenderer;
            Point mouse = mc.currentScreen instanceof GuiRecipe
                ? ((GuiRecipe<?>) mc.currentScreen).getRecipeMousePosition(recipe)
                : null;
            text(font, StatCollector.translateToLocal(card.page.titleKey()), 24, 7, 77, INK, false);
            rect(103, 4, 28, 14, RouteHandler.onPath(mouse) ? 0xffffe8a0 : 0xffe6e6e6);
            text(font, PathHandler.label("map"), 104, 7, 26, INK, true);
            text(font, label("machine"), 134, 7, 28, INK, true);
            if (card.footerRows > 0) text(font, label("links"), 4, tankY + tanks * 18 + 9, 33, INK, true);
            int y = details;
            ProcessCost cost = card.page.cost;
            if (cost != null) {
                int tier = GTUtility.getTier(cost.power);
                String voltage = cost.basis != ProcessCost.Basis.SIFTER && tier >= 0
                    && tier < GTValues.VN.length
                    && tier < GTValues.TIER_COLORS.length
                        ? " (" + GTValues.TIER_COLORS[tier] + GTValues.VN[tier] + "§r)"
                        : "";
                text(font, field("total", number(cost.energy)), 5, y, 156, INK, false);
                text(font, field("usage", number(cost.power)) + voltage, 5, y + 10, 156, INK, false);
                text(font, field("time", cost.seconds), 5, y + 20, 156, INK, false);
                y += 30;
            } else {
                for (Text line : card.page.lines) {
                    text(font, RouteHandler.translate(line), 5, y, 156, INK, false);
                    y += 10;
                }
            }
            if (card.rolled) {
                text(
                    font,
                    card.chances.length > 2 ? label("cycle.slots") : String.join("  ", card.chances),
                    5,
                    y,
                    156,
                    INK,
                    false);
                y += 10;
            }
            String basis = cost == null ? "action"
                : cost.basis.name()
                    .toLowerCase(Locale.ROOT);
            text(
                font,
                cost != null && cost.basis == ProcessCost.Basis.SIFTER ? field(basis, cost.units) : field(basis),
                5,
                y,
                156,
                card.onSummary(mouse) ? 0xff005568 : 0xff414141,
                false);
        } finally {
            GL11.glPopAttrib();
        }
    }
}
