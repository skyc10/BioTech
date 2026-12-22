package biotech.integrations.nei.client;

import static biotech.integrations.nei.client.PaletteHandler.HEIGHT;
import static biotech.integrations.nei.client.PaletteHandler.label;
import static biotech.integrations.nei.client.RouteHandler.WIDTH;
import static biotech.integrations.nei.client.RoutePanel.rect;
import static biotech.integrations.nei.client.RoutePanel.text;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;

import org.lwjgl.opengl.GL11;

import biotech.integrations.nei.client.PaletteHandler.View;
import codechicken.nei.PositionedStack;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Two swatch trays share the same selection. NEI draws all block models and owns the slot tooltips. */
@SideOnly(Side.CLIENT)
final class PalettePanel {

    static final int FAMILY = 42, VARIANTS = 98;
    private static final int INK = 0xff193535, FRAME = 0xff314c50, PAPER = 0xffeef3ed, GOLD = 0xffffdc8b;
    private static final int MINT = 0xff98e8c0, SKY = 0xffacd9f0;

    private PalettePanel() {}

    static void background(View card) {
        RoutePanel.begin();
        try {
            rect(0, 0, WIDTH, HEIGHT, FRAME);
            rect(1, 1, WIDTH - 2, 24, INK);
            tray(FAMILY, MINT, PAPER);
            tray(VARIANTS, SKY, 0xffe6eff1);
            rect(1, 137, WIDTH - 2, HEIGHT - 138, INK);
            PositionedStack focus = card.samples.get(0);
            for (PositionedStack slot : card.samples) {
                boolean selected = slot.item.isItemEqual(focus.item);
                int x = slot.relx, y = slot.rely;
                rect(x - 1, y - 1, 18, 18, selected ? 0xff995414 : 0xff718986);
                rect(x, y, 16, 16, selected ? GOLD : 0xffccdcd9);
                if (selected) rect(x - 3, y + 3, 2, 10, GOLD);
            }
        } finally {
            GL11.glPopAttrib();
        }
    }

    private static void tray(int top, int accent, int paper) {
        rect(1, top - 16, WIDTH - 2, 55, paper);
        rect(1, top - 16, WIDTH - 2, 13, accent);
        rect(WIDTH - 25, top - 16, 24, 13, FRAME);
    }

    static void foreground(View card) {
        RoutePanel.begin();
        try {
            FontRenderer font = Minecraft.getMinecraft().fontRenderer;
            text(font, card.samples.get(0).item.getDisplayName(), 26, 4, 135, PAPER, false);
            text(font, label("preview"), 26, 15, 135, GOLD, false);
            caption(font, FAMILY, "family", card.page.family.size());
            caption(font, VARIANTS, "variants", card.page.variants.size());
            if (card.page.variants.size() == 1) text(font, label("unique"), 32, VARIANTS + 4, 126, INK, false);
            text(font, label(card.page.focus.bank), 5, 142, WIDTH - 10, MINT, true);
            text(font, label("limit"), 5, 154, WIDTH - 10, PAPER, true);
        } finally {
            GL11.glPopAttrib();
        }
    }

    private static void caption(FontRenderer font, int top, String key, int count) {
        text(font, label(key), 8, top - 13, WIDTH - 38, INK, false);
        text(font, Integer.toString(count), WIDTH - 24, top - 13, 22, PAPER, true);
    }
}
