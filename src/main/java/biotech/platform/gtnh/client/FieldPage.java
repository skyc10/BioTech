package biotech.platform.gtnh.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import biotech.integrations.cropsnh.FieldSpecimen;
import biotech.platform.gtnh.farm.FieldNotes;
import biotech.platform.gtnh.farm.WildPlant;
import biotech.platform.gtnh.farm.WildPlants;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Navigation never sends a request or writes progress. Reopen at the atlas for a fresh team snapshot. */
@SideOnly(Side.CLIENT)
public final class FieldPage extends GuiScreen {

    private static final int PAPER = 0xff16292d, INK = 0xe1f6eb, MUTED = 0xabcbc5, GOLD = 0xffd48c, MINT = 0x94f3c1;
    private static final int COMMON = FieldNotes.WILD + 1, ROUTE = COMMON + 1;
    private final int focus;
    private final int[] notes;
    private final String stats;
    private final boolean sticks = Loader.isModLoaded("cropsnh");
    private int page, x, y;

    private FieldPage(int focus, int[] notes, int gr, int ga, int re) {
        this.focus = focus;
        this.notes = notes;
        page = Math.min(focus + 1, COMMON);
        stats = gr == 0 ? "" : "GR " + gr + "   GA " + ga + "   RE " + re;
    }

    public static void show(int focus, int[] notes, int gr, int ga, int re) {
        Minecraft client = Minecraft.getMinecraft();
        client.func_152344_a(() -> {
            if (client.thePlayer != null && client.currentScreen == null)
                client.displayGuiScreen(new FieldPage(focus, notes, gr, ga, re));
        });
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    @Override
    public void initGui() {
        x = width / 2 - 150;
        y = height / 2 - 111;
    }

    private void turn(int n) {
        page = (page + n + ROUTE + 1) % (ROUTE + 1);
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == Keyboard.KEY_RIGHT) turn(1);
        else if (key == Keyboard.KEY_LEFT) turn(-1);
        else if (key == Keyboard.KEY_BACK || key == Keyboard.KEY_HOME) page = 0;
        else super.keyTyped(c, key);
    }

    private int hit(int mx, int my) {
        int u = mx - x, v = my - y;
        if (u < 9 || u >= 291) return -1;
        if (v >= 196 && v < 216) return u < 55 ? 0 : u >= 245 ? 2 : 1;
        if (page == 0 && v >= 34 && v < 184 && (v - 34) % 25 < 23) return 3 + (v - 34) / 25;
        return -1;
    }

    @Override
    protected void mouseClicked(int mx, int my, int button) {
        if (button == 1) {
            page = 0;
            return;
        }
        if (button != 0) return;
        int target = hit(mx, my);
        if (target == 0) turn(-1);
        if (target == 1) page = 0;
        if (target == 2) turn(1);
        if (target >= 3) page = target - 2;
    }

    private static String tr(String key) {
        return I18n.format("biotech.plant." + key);
    }

    private void line(String s, int u, int v, int color) {
        fontRendererObj.drawString(s, x + u, y + v, color);
    }

    private void body(String s, int v, int color) {
        wrap(fontRendererObj, s, x + 14, y + v, 272, 2, color);
    }

    /** Fit the localized copy without truncating light limits, ingredient counts or instructions. */
    public static void wrap(FontRenderer font, String s, int x, int y, int width, int lines, int color) {
        int flow = width;
        while (flow < width * 2 && font.splitStringWidth(s, flow) > font.FONT_HEIGHT * lines) flow += 8;
        float scale = (float) width / flow;
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(x, y, 0);
            GL11.glScalef(scale, scale, 1);
            font.drawSplitString(s, 0, 0, flow, color);
        } finally {
            GL11.glPopMatrix();
        }
    }

    private void flag(int bits, int flag, String key, int u, int v) {
        boolean on = (bits & flag) != 0;
        drawRect(x + u, y + v + 1, x + u + 6, y + v + 7, on ? 0xff80e7ac : 0xff48605f);
        line(tr(key), u + 10, v, on ? MINT : MUTED);
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        drawDefaultBackground();
        int hover = hit(mx, my);
        drawRect(x - 1, y - 1, x + 301, y + 223, 0xff85bba7);
        drawRect(x, y, x + 300, y + 222, PAPER);
        drawRect(x, y, x + 300, y + 28, 0xff234447);
        if (page == 0) overview(hover);
        else if (page == COMMON) common();
        else if (page == ROUTE) route();
        else plant(
            WildPlants.all()
                .get(page - 1));
        for (int i = 0; i < 3; i++) {
            int left = i == 0 ? 9 : i == 1 ? 56 : 245, right = i == 0 ? 55 : i == 1 ? 244 : 291;
            drawRect(x + left, y + 196, x + right, y + 216, i == hover ? 0xff407263 : 0xff254348);
            String label = i == 0 ? "<"
                : i == 2 ? ">" : tr("home") + "    " + (page + 1) + " / " + (ROUTE + 1) + "    Esc";
            line(label, (left + right - fontRendererObj.getStringWidth(label)) / 2, 202, INK);
        }
        if (page >= 1 && page <= FieldNotes.WILD && my >= y + 6 && my < y + 22) {
            WildPlant p = WildPlants.all()
                .get(page - 1);
            if (mx >= x + 251 && mx < x + 267) renderToolTip(new ItemStack(p.seed), mx, my);
            if (mx >= x + 274 && mx < x + 290) renderToolTip(new ItemStack(p.product), mx, my);
        }
    }

    private void overview(int hover) {
        line(tr("guide"), 12, 10, INK);
        line(tr("team"), 200, 10, MINT);
        for (int i = 0; i < ROUTE; i++) {
            int top = 34 + i * 25;
            drawRect(x + 9, y + top, x + 291, y + top + 23, hover == 3 + i ? 0xff38665b : 0xff223e42);
            if (i < FieldNotes.WILD) {
                WildPlant p = WildPlants.all()
                    .get(i);
                sprite(p, 4, x + 13, y + top + 1, 21);
                line(I18n.format("tile.biotech." + p.slug + ".name"), 41, top + 8, INK);
                line(tr(notes[i] == 0 ? "unknown" : "recorded"), 184, top + 8, notes[i] == 0 ? MUTED : MINT);
            } else line(tr(i == FieldNotes.WILD ? "common" : "route"), 18, top + 8, GOLD);
            line(">", 277, top + 8, MUTED);
        }
        wrap(fontRendererObj, tr("refresh"), x + 13, y + 185, 274, 1, MUTED);
    }

    public static void sprite(WildPlant p, int stage, int x, int y, int size) {
        Minecraft.getMinecraft()
            .getTextureManager()
            .bindTexture(new ResourceLocation("biotech", "textures/blocks/crops/" + p.slug + "/" + stage + ".png"));
        GL11.glColor4f(1, 1, 1, 1);
        func_146110_a(x, y, 0, 0, size, size, size, size);
    }

    private void plant(WildPlant p) {
        int bits = notes[page - 1];
        String root = p.slug + ".";
        line(I18n.format("tile.biotech." + p.slug + ".name"), 13, 10, INK);
        if (focus == page - 1) line(stats, 129, 10, GOLD);
        RenderHelper.enableGUIStandardItemLighting();
        itemRender
            .renderItemAndEffectIntoGUI(fontRendererObj, mc.getTextureManager(), new ItemStack(p.seed), x + 251, y + 6);
        itemRender.renderItemAndEffectIntoGUI(
            fontRendererObj,
            mc.getTextureManager(),
            new ItemStack(p.product),
            x + 274,
            y + 6);
        RenderHelper.disableStandardItemLighting();
        flag(bits, FieldNotes.SEEN, "seen", 14, 35);
        flag(bits, FieldNotes.SAMPLE, "sample", 108, 35);
        flag(bits, FieldNotes.PICKED, "harvest", 202, 35);
        flag(bits, FieldNotes.RACK, "rack", 14, 49);
        flag(bits, FieldNotes.CARD, "card", 108, 49);
        flag(bits, FieldNotes.CYCLE, "cycle", 202, 49);
        for (int i = 0; i < 4; i++) sprite(p, i + 1, x + 12 + 32 * i, y + 62, 30);
        wrap(fontRendererObj, tr(root + "find"), x + 149, y + 68, 139, 2, GOLD);
        body(tr(root + "grow"), 95, INK);
        body(tr(sticks ? root + "farm" : "absent"), 118, MUTED);
        body(tr(root + "use"), 141, INK);
        drawRect(x + 9, y + 163, x + 291, y + 192, 0xff2e4944);
        String action = bits == 0 ? "start"
            : (bits & FieldNotes.PICKED) == 0 ? "cut"
                : !sticks ? "keep"
                    : (bits & FieldNotes.RACK) == 0 ? "try" : (bits & FieldNotes.CYCLE) == 0 ? "watch" : "make";
        body(tr(action), 169, GOLD);
    }

    private void common() {
        line(tr("common"), 13, 10, INK);
        if (focus >= FieldNotes.WILD) line(stats, 178, 10, GOLD);
        FieldSpecimen[] rows = FieldSpecimen.values();
        for (int i = 0; i < rows.length; i++) {
            int top = 33 + 22 * i, j = i + FieldNotes.WILD;
            drawRect(x + 9, y + top, x + 291, y + top + 21, focus == j ? 0xff44634a : 0xff223e42);
            wrap(fontRendererObj, tr("ref." + rows[i].key), x + 14, y + top + 6, 163, 1, focus == j ? GOLD : INK);
            flag(notes[j], FieldNotes.SAMPLE, "sample", 183, top + 6);
            flag(notes[j], FieldNotes.CARD, "card", 236, top + 6);
        }
        body(tr(sticks ? "refs" : "absent"), 170, MUTED);
    }

    private void route() {
        line(tr("route"), 13, 10, INK);
        for (int i = 0; i < 4; i++) {
            int top = 33 + i * 40;
            drawRect(x + 9, y + top, x + 291, y + top + 38, 0xff223e42);
            line(tr("step" + i), 14, top + 4, GOLD);
            body(tr(!sticks && (i == 1 || i == 3) ? "solo" + i : "tip" + i), top + 16, INK);
        }
    }
}
