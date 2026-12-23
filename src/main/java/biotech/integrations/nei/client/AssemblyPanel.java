package biotech.integrations.nei.client;

import static biotech.integrations.nei.client.RouteHandler.WIDTH;
import static biotech.integrations.nei.client.RouteHandler.label;
import static biotech.integrations.nei.client.RoutePanel.rect;
import static biotech.integrations.nei.client.RoutePanel.text;

import java.awt.Point;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import org.apache.logging.log4j.LogManager;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import biotech.content.gtnh.bill.BillStructures;
import biotech.content.gtnh.guide.GuideBook.Page;
import biotech.content.gtnh.guide.GuideBook.Place;
import biotech.content.plan.AssemblyFaces;
import biotech.content.plan.AssemblyPlan;
import biotech.content.plan.AssemblyPlan.Cell;
import biotech.content.plan.LayoutView.Face;
import biotech.content.plan.StructureKit;
import biotech.content.plan.StructureKit.Piece;
import biotech.core.structure.FlytrapShape;
import biotech.core.structure.FlytrapShape.Facing;
import biotech.core.structure.LotusShape;
import biotech.platform.gtnh.Works;
import biotech.presentation.AssemblyCamera;
import biotech.presentation.AssemblyCamera.Zoom;
import codechicken.nei.recipe.GuiCraftingRecipe;
import codechicken.nei.recipe.GuiRecipe;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** State belongs to one open NEI recipe. A layer always uses the same absolute origin as the floor plan. */
@SideOnly(Side.CLIENT)
final class AssemblyPanel {

    static final int HEIGHT = 190;
    static final int MODEL_WIDTH = WIDTH - 2, MODEL_HEIGHT = 108;
    private static final int CX = WIDTH / 2, CY = 76;
    private static final int INK = 0xff173335, PAPER = 0xffeff5ef, MINT = 0xff96ebcf, GOLD = 0xffffdb82;
    private final Page page;
    private final String layoutDevice;
    private final boolean recipes;
    private final ItemStack component;
    private final List<Integer> matches = new ArrayList<>();
    private final int[] levels;
    private final AssemblyRenderer renderer = new AssemblyRenderer();
    private final AssemblyParts parts = new AssemblyParts();
    private final List<Place> visible = new ArrayList<>();
    private final List<ItemStack> pieces = new ArrayList<>();
    private final Map<Place, Face> fronts = new IdentityHashMap<>();
    private Place mixer;
    private int[][] centers;
    private AssemblyCamera camera;
    private int layer;
    private double yaw, pitch;
    private Point drag;
    private boolean unavailable, listing;

    AssemblyPanel(Page page, ItemStack component) {
        this.component = component;
        this.page = page;
        levels = page.model.stream()
            .mapToInt(p -> p.up)
            .distinct()
            .sorted()
            .toArray();
        ItemStack station = page.station();
        recipes = NEIBioTechConfig.hasProcesses(station);
        PathDevices directory = NEIBioTechConfig.devices();
        String key = directory == null ? null : directory.key(station);
        boolean hasLayout = false;
        for (StructureKit kit : StructureKit.values()) {
            ItemStack device = Works.device(kit.device);
            if (device != null && station.isItemEqual(device)) {
                indexFronts(AssemblyPlan.of(kit, Facing.SOUTH));
                if (kit.device.equals(key)) hasLayout = true;
            }
        }
        if (lotus()) {
            for (Place place : page.model) {
                if (place.up != 0 || place.south != 0) continue;
                for (LotusShape port : LotusShape.values()) {
                    if (port.dx == place.east && port.front != LotusShape.Front.ANY)
                        fronts.put(place, Face.valueOf(port.front.name()));
                }
            }
        }
        layoutDevice = hasLayout ? key : null;
        reset();
    }

    /** One station can have several diagrams. Bind only exact parts at the same relative position. */
    private void indexFronts(AssemblyPlan plan) {
        for (Cell cell : plan.cells) {
            if (cell.piece == null) continue;
            Face face = AssemblyFaces.front(plan, cell);
            if (face == Face.ANY) continue;
            for (Place place : page.model) {
                if (place.east != cell.x || place.up != cell.y || place.south != cell.z) continue;
                ItemStack sample;
                try {
                    sample = BillStructures.sample(plan.kit, cell.piece);
                } catch (RuntimeException | LinkageError unavailableSample) {
                    // A missing bill example must not disable browsing the diagram.
                    break;
                }
                if (sample != null && sample.isItemEqual(place.stack())) {
                    fronts.put(place, face);
                    if (cell.piece == Piece.MIXER) mixer = place;
                }
                break;
            }
        }
    }

    private boolean lotus() {
        return "works.lotus".equals(page.id);
    }

    private String position(Place place) {
        String offset = "X " + signed(place.east) + "   Y " + signed(place.up) + "   Z " + signed(place.south);
        if (lotus()) {
            if (place.up == 0 && place.south == 0
                && place.east >= LotusShape.FURNACE.dx
                && place.east <= LotusShape.COLD_BUS.dx)
                offset = StatCollector.translateToLocal("biotech.card.lotus.line") + "  " + offset;
            else if (place.up <= -2 || (place.up == -1 && place.east == 0 && place.south == 0))
                offset = StatCollector.translateToLocal("biotech.card.lotus.seat") + "  " + offset;
        }
        if ("sift.ports".equals(page.id)) {
            for (FlytrapShape.Cell cell : FlytrapShape.cells(Facing.SOUTH)) {
                if (cell.dx == place.east && cell.dy == place.up && cell.dz == place.south) {
                    offset = cell.role.symbol + " · "
                        + StatCollector.translateToLocal("biotech.ui.role." + cell.role.symbol)
                        + "   "
                        + offset;
                    break;
                }
            }
        }
        Face face = fronts.get(place);
        if (face == null) return offset;
        String key = face == Face.UP || face == Face.DOWN ? "biotech.layout.hud." : "biotech.ui.facing.";
        String front = StatCollector.translateToLocal(
            key + face.name()
                .toLowerCase(Locale.ROOT));
        if (place == mixer) front = StatCollector.translateToLocalFormatted("biotech.layout.hud.mixer", front);
        return offset + "   ·   " + front;
    }

    private void reset() {
        yaw = -32;
        pitch = 31;
        switchLayer(0, Zoom.FIT);
    }

    private void switchLayer(int value, Zoom zoom) {
        drag = null;
        layer = Math.floorMod(value, levels.length + 1);
        visible.clear();
        pieces.clear();
        matches.clear();
        for (Place place : page.model) {
            if (layer != 0 && place.up != levels[layer - 1]) continue;
            visible.add(place);
            ItemStack piece = place.stack();
            if (component != null && component.isItemEqual(piece)) matches.add(pieces.size());
            pieces.add(piece);
        }
        centers = new int[visible.size()][];
        for (int i = 0; i < visible.size(); i++) {
            Place p = visible.get(i);
            centers[i] = new int[] { p.east, p.up, p.south };
        }
        parts.prepare(pieces);
        focus(zoom);
    }

    private void focus(Zoom zoom) {
        camera = new AssemblyCamera(centers, yaw, pitch, MODEL_WIDTH - 18, MODEL_HEIGHT - 10, zoom);
        renderer.prepare(pieces, camera);
    }

    private boolean overModel(Point p) {
        return p != null && p.x >= CX - MODEL_WIDTH / 2
            && p.x < CX + MODEL_WIDTH / 2
            && p.y >= CY - MODEL_HEIGHT / 2
            && p.y < CY + MODEL_HEIGHT / 2;
    }

    private boolean button(Point p, int left, int top, int width) {
        return p != null && p.y >= top && p.y < top + 15 && p.x >= left && p.x < left + width;
    }

    boolean click(Point p, int button) {
        if (button == 0 && button(p, 121, 160, 40) && recipes && !listing)
            return MachineRecipeHandler.open(page.station());
        if (button == 0 && button(p, 121, 160, 40) || button == 1 && overModel(p)) {
            reset();
            return true;
        }
        if (button != 0) return false;
        if (layoutDevice != null && button(p, 86, 4, 33)) {
            GuiScreen gui = Minecraft.getMinecraft().currentScreen;
            PathDevices directory = NEIBioTechConfig.devices();
            if (gui instanceof GuiRecipe && directory != null && directory.copy(layoutDevice) != null)
                PathQuoteScreen.open((GuiRecipe<?>) gui, layoutDevice, directory);
            return true;
        }
        if (button(p, 121, 4, 40)) {
            drag = null;
            listing = !listing;
            return true;
        }
        if (levels.length > 1 && (button(p, 5, 160, 21) || button(p, 94, 160, 21))) {
            switchLayer(layer + (p.x < 26 ? -1 : 1), camera.zoom);
            return true;
        }
        if (listing) {
            ItemStack item = parts.itemAt(p);
            if (item != null) return GuiCraftingRecipe.openRecipeGui("item", item);
            return parts.click(p, button);
        }
        if (overModel(p)) {
            drag = p;
            return true;
        }
        return false;
    }

    boolean scroll(Point p, int scroll) {
        if (scroll == 0 || !overModel(p)) return false;
        if (listing || GuiScreen.isShiftKeyDown()) {
            if (levels.length <= 1) return false;
            switchLayer(layer + Integer.signum(scroll), camera.zoom);
        } else {
            if (unavailable) return false;
            Zoom next = camera.zoom.scroll(scroll, p.x - CX, p.y - CY);
            if (next != camera.zoom) focus(next);
        }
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
            focus(camera.zoom);
        }
    }

    static void background() {
        RoutePanel.begin();
        try {
            rect(0, 0, WIDTH, HEIGHT, INK);
            rect(1, 1, WIDTH - 2, 20, 0xff26484b);
            rect(2, 1, 20, 20, 0xff547675);
            rect(1, 22, MODEL_WIDTH, MODEL_HEIGHT, 0xff16292f);
            for (int x = 3; x < WIDTH - 1; x += 10) rect(x, 22, 1, MODEL_HEIGHT, 0xff20363a);
            for (int y = 26; y < 130; y += 10) rect(1, y, MODEL_WIDTH, 1, 0xff20363a);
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
                renderer.draw(centers, camera, CX, CY, yaw, pitch, hit, matches);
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
            text(
                font,
                StatCollector.translateToLocal(page.titleKey()),
                25,
                7,
                layoutDevice == null ? 94 : 59,
                PAPER,
                false);
            if (layoutDevice != null) control(font, mouse, 86, 4, 33, PathQuoteScreen.label("layout"));
            control(font, mouse, 121, 4, 40, listing ? "3D" : label("supplies"));
            if (!listing && unavailable) text(font, label("drawError"), 4, CY - 4, 158, GOLD, true);
            if (!listing && hit < 0 && component != null) {
                text(
                    font,
                    page.station()
                        .getDisplayName(),
                    5,
                    134,
                    156,
                    INK,
                    true);
                text(font, component.getDisplayName() + " × " + matches.size(), 5, 146, 156, INK, true);
            } else if (!listing && hit < 0) {
                text(
                    font,
                    lotus() ? StatCollector.translateToLocal("biotech.card.lotus.flow") : label("position"),
                    5,
                    134,
                    156,
                    INK,
                    true);
                text(
                    font,
                    lotus() ? StatCollector.translateToLocal("biotech.card.lotus.base") : label("inspect"),
                    5,
                    146,
                    156,
                    INK,
                    true);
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
                text(font, position(p), 5, 146, 156, INK, true);
            }
            boolean layered = levels.length > 1;
            if (layered) {
                control(font, mouse, 5, 160, 21, "<");
                control(font, mouse, 94, 160, 21, ">");
            }
            String level = layer == 0 ? label("all") : "Y " + signed(levels[layer - 1]);
            text(font, level + "  " + visible.size() + "/" + page.model.size(), 27, 163, 66, INK, true);
            boolean link = recipes && !listing;
            control(font, mouse, 121, 160, 40, label(link ? "machine" : "reset"));
            String hint = listing ? (layered ? "countLayer" : "countAll") : (layered ? "layers" : "rotate");
            String scale = listing || camera.zoom == Zoom.FIT ? "" : Math.round(camera.zoom.factor * 100) + "%  ";
            String help = link && button(mouse, 121, 160, 40) ? label("openMachine") : scale + label(hint);
            text(font, help, 4, 178, 158, INK, true);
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
