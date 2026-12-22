package biotech.integrations.nei.client;

import static biotech.integrations.nei.client.RouteHandler.WIDTH;
import static biotech.integrations.nei.client.RouteHandler.label;
import static biotech.integrations.nei.client.RoutePanel.rect;
import static biotech.integrations.nei.client.RoutePanel.text;

import java.awt.Point;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import org.apache.logging.log4j.LogManager;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import biotech.content.gtnh.guide.GuideBook.Page;
import biotech.content.gtnh.guide.GuideBook.Place;
import biotech.presentation.AssemblyCamera;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** State belongs to one open NEI recipe. A layer always uses the same absolute origin as the floor plan. */
@SideOnly(Side.CLIENT)
final class AssemblyPanel {

    static final int HEIGHT = 190;
    private static final int CX = WIDTH / 2, CY = 76;
    private static final int INK = 0xff173335, PAPER = 0xffeff5ef, MINT = 0xff96ebcf, GOLD = 0xffffdb82;
    private final Page page;
    private final int[] levels;
    private final AssemblyRenderer renderer = new AssemblyRenderer();
    private final AssemblyParts parts = new AssemblyParts();
    private final List<Place> visible = new ArrayList<>();
    private final List<ItemStack> pieces = new ArrayList<>();
    private int[][] centers;
    private AssemblyCamera camera;
    private int layer;
    private double yaw, pitch;
    private Point drag;
    private boolean unavailable, listing;

    AssemblyPanel(Page page) {
        this.page = page;
        levels = page.model.stream()
            .mapToInt(p -> p.up)
            .distinct()
            .sorted()
            .toArray();
        reset();
    }

    private void reset() {
        yaw = -32;
        pitch = 31;
        drag = null;
        switchLayer(0);
    }

    private void switchLayer(int value) {
        drag = null;
        layer = Math.floorMod(value, levels.length + 1);
        visible.clear();
        pieces.clear();
        for (Place place : page.model) {
            if (layer != 0 && place.up != levels[layer - 1]) continue;
            visible.add(place);
            pieces.add(place.stack());
        }
        centers = new int[visible.size()][];
        for (int i = 0; i < visible.size(); i++) {
            Place p = visible.get(i);
            centers[i] = new int[] { p.east, p.up, p.south };
        }
        parts.prepare(pieces);
        focus();
    }

    private void focus() {
        camera = new AssemblyCamera(centers, yaw, pitch, WIDTH - 20, 98);
        renderer.prepare(pieces, camera);
    }

    private boolean overModel(Point p) {
        return p != null && p.x >= 1 && p.x < WIDTH - 1 && p.y >= 22 && p.y < 130;
    }

    private boolean button(Point p, int left, int top, int width) {
        return p != null && p.y >= top && p.y < top + 15 && p.x >= left && p.x < left + width;
    }

    boolean click(Point p, int button) {
        if (button == 0 && button(p, 121, 160, 40) || button == 1 && overModel(p)) {
            reset();
            return true;
        }
        if (button != 0) return false;
        if (button(p, 121, 4, 40)) {
            drag = null;
            listing = !listing;
            return true;
        }
        if (levels.length > 1 && (button(p, 5, 160, 21) || button(p, 94, 160, 21))) {
            switchLayer(layer + (p.x < 26 ? -1 : 1));
            return true;
        }
        if (listing) return parts.click(p, button);
        if (overModel(p)) {
            drag = p;
            return true;
        }
        return false;
    }

    boolean scroll(Point p, int scroll) {
        if (levels.length <= 1 || scroll == 0 || !overModel(p)) return false;
        switchLayer(layer + Integer.signum(scroll));
        return true;
    }

    private int hit(Point p) {
        return !overModel(p) || unavailable || drag != null ? -1 : camera.pick(p.x - CX, p.y - CY);
    }

    ItemStack itemAt(Point p) {
        if (listing) return parts.itemAt(p);
        int i = hit(p);
        return i < 0 ? null
            : pieces.get(i)
                .copy();
    }

    private void turn(Point mouse) {
        if (drag == null) return;
        if (mouse == null || !Mouse.isButtonDown(0)) {
            drag = null;
        } else if (!drag.equals(mouse)) {
            yaw = (yaw + mouse.x - drag.x) % 360;
            pitch = Math.max(-89, Math.min(89, pitch + mouse.y - drag.y));
            drag = mouse;
            focus();
        }
    }

    static void background() {
        RoutePanel.begin();
        try {
            rect(0, 0, WIDTH, HEIGHT, INK);
            rect(1, 1, WIDTH - 2, 20, 0xff26484b);
            rect(2, 1, 20, 20, 0xff547675);
            rect(1, 22, WIDTH - 2, 108, 0xff16292f);
            for (int x = 3; x < WIDTH - 1; x += 10) rect(x, 22, 1, 108, 0xff20363a);
            for (int y = 26; y < 130; y += 10) rect(1, y, WIDTH - 2, 1, 0xff20363a);
            rect(1, 131, WIDTH - 2, 26, PAPER);
            rect(1, 158, WIDTH - 2, HEIGHT - 159, 0xffd0e2dc);
        } finally {
            GL11.glPopAttrib();
        }
    }

    void draw(Point mouse) {
        if (!listing) turn(mouse);
        int hit = listing ? -1 : hit(mouse);
        if (listing) {
            parts.draw(mouse);
        } else if (!unavailable) {
            try {
                renderer.draw(centers, camera, CX, CY, yaw, pitch, hit);
            } catch (RuntimeException | LinkageError error) {
                unavailable = true;
                hit = -1;
                LogManager.getLogger("biotech")
                    .warn("Cannot render assembly " + page.id, error);
            }
        }
        RoutePanel.begin();
        try {
            FontRenderer font = Minecraft.getMinecraft().fontRenderer;
            text(font, StatCollector.translateToLocal(page.titleKey()), 25, 7, 94, PAPER, false);
            control(font, mouse, 121, 4, 40, listing ? "3D" : label("supplies"));
            if (!listing && unavailable) text(font, label("drawError"), 4, CY - 4, 158, GOLD, true);
            if (!listing && hit < 0) {
                text(font, label("position"), 5, 134, 156, INK, true);
                text(font, label("inspect"), 5, 146, 156, INK, true);
            } else if (hit >= 0) {
                Place p = visible.get(hit);
                text(
                    font,
                    pieces.get(hit)
                        .getDisplayName(),
                    5,
                    134,
                    156,
                    INK,
                    true);
                text(
                    font,
                    "X " + signed(p.east) + "   Y " + signed(p.up) + "   Z " + signed(p.south),
                    5,
                    146,
                    156,
                    INK,
                    true);
            }
            boolean layered = levels.length > 1;
            if (layered) {
                control(font, mouse, 5, 160, 21, "<");
                control(font, mouse, 94, 160, 21, ">");
            }
            String level = layer == 0 ? label("all") : "Y " + signed(levels[layer - 1]);
            text(font, level + "  " + visible.size() + "/" + page.model.size(), 27, 163, 66, INK, true);
            control(font, mouse, 121, 160, 40, label("reset"));
            String hint = listing ? (layered ? "countLayer" : "countAll") : (layered ? "layers" : "rotate");
            text(font, label(hint), 4, 178, 158, INK, true);
        } finally {
            GL11.glPopAttrib();
        }
    }

    private String signed(int value) {
        return value > 0 ? "+" + value : Integer.toString(value);
    }

    private void control(FontRenderer font, Point p, int x, int y, int w, String caption) {
        rect(x, y, w, 15, INK);
        rect(x + 1, y + 1, w - 2, 12, button(p, x, y, w) ? GOLD : MINT);
        text(font, caption, x + 1, y + 3, w - 2, INK, true);
    }
}
