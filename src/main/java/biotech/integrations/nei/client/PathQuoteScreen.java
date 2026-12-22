package biotech.integrations.nei.client;

import static biotech.integrations.nei.client.RoutePanel.rect;
import static biotech.integrations.nei.client.RoutePanel.text;

import java.awt.Point;
import java.awt.Rectangle;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityClientPlayerMP;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.player.EntityPlayer.EnumChatVisibility;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.ContainerPlayer;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.util.StatCollector;

import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import biotech.integrations.nei.client.PathQuote.Action;
import biotech.integrations.nei.client.PathQuote.Kind;
import biotech.platform.gtnh.client.layout.LayoutSession;
import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.util.EmptyContainer;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** An explicit client-side choice, independent of the recipe browser's scroll position or container type. */
@SideOnly(Side.CLIENT)
final class PathQuoteScreen extends GuiScreen {

    private static final int INK = 0xff193535, MUTED = 0xff36585a, FRAME = 0xff314c50, PAPER = 0xffeef3ed;
    private static final int DIRECT = 0xff98e8c0, PLAN = 0xffacd9f0, GOLD = 0xffffdc8b;
    private static final int EXTRA = 0xfff2d5a5, DISABLED = 0xffc7cfca;

    private final GuiRecipe<?> previous;
    private final EntityClientPlayerMP owner;
    private final WorldClient origin;
    private final GuiScreen first;
    private final Container inventory, recipe;
    private final PathQuote quote;
    private final String title;
    private boolean sent;

    private PathQuoteScreen(GuiRecipe<?> previous, Minecraft client, PathQuote quote, String title) {
        this.previous = previous;
        this.owner = client.thePlayer;
        this.origin = client.theWorld;
        this.first = previous.getFirstScreenGeneral();
        this.inventory = owner.inventoryContainer;
        this.recipe = previous.inventorySlots;
        this.quote = quote;
        this.title = title;
    }

    static String label(String key) {
        return StatCollector.translateToLocal("biotech.quote." + key);
    }

    static void open(GuiRecipe<?> gui, String id, PathDevices devices) {
        Minecraft client = Minecraft.getMinecraft();
        PathQuote quote = PathQuote.forDevice(id);
        if (quote == null || client.currentScreen != gui
            || client.theWorld == null
            || client.thePlayer == null
            || client.thePlayer.isDead
            || client.thePlayer.inventory.getItemStack() != null) return;
        String title = devices.copy(quote.device)
            .getDisplayName();
        client.displayGuiScreen(new PathQuoteScreen(gui, client, quote, title));
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    private boolean connected() {
        return mc.thePlayer == owner && !owner.isDead
            && owner.sendQueue != null
            && mc.theWorld == origin
            && origin == owner.worldObj;
    }

    private boolean visible() {
        return mc.gameSettings.chatVisibility != EnumChatVisibility.HIDDEN && !mc.gameSettings.hideGUI;
    }

    private void back() {
        mc.displayGuiScreen(connected() ? previous : null);
    }

    /** A recipe page borrows a local EmptyContainer, even over a chest. Check its original GUI separately. */
    private boolean canLeave() {
        if (!connected() || owner.inventoryContainer != inventory
            || previous.inventorySlots != recipe
            || previous.getFirstScreenGeneral() != first
            || previous.getFirstScreen() != first) return false;
        return localContainers(first, owner.inventory, inventory, recipe, owner.openContainer);
    }

    static boolean localContainers(GuiScreen first, InventoryPlayer slots, Container inventory, Container recipe,
        Container active) {
        if (slots.getItemStack() != null) return false;
        if (first != null
            && (first.getClass() != GuiInventory.class || ((GuiInventory) first).inventorySlots != inventory))
            return false;
        if (!(inventory instanceof ContainerPlayer) || inventory.windowId != 0
            || recipe == null
            || recipe.getClass() != EmptyContainer.class
            || recipe.windowId != 0
            || active != inventory && active != recipe) return false;
        InventoryCrafting grid = ((ContainerPlayer) inventory).craftMatrix;
        if (grid == null) return false;
        for (int i = 0; i < grid.getSizeInventory(); ++i) if (grid.getStackInSlot(i) != null) return false;
        return true;
    }

    private void layout(Action action) {
        if (!canLeave()) return;
        mc.displayGuiScreen(null);
        // Forge may cancel or redirect the close. Never send CloseWindow, clear the cursor or replace a new GUI.
        if (mc.currentScreen != null || !connected() || owner.inventoryContainer != inventory) return;
        if (owner.openContainer == recipe && previous.inventorySlots == recipe && recipe.windowId == 0)
            owner.openContainer = inventory;
        if (owner.openContainer == inventory && canLeave()) LayoutSession.arm(action.kit);
    }

    @Override
    protected void keyTyped(char character, int code) {
        if (code == Keyboard.KEY_ESCAPE || code == mc.gameSettings.keyBindInventory.getKeyCode()) back();
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        if (button != 0 || mc.currentScreen != this) return;
        Point local = quote.new Frame(width, height).local(x, y);
        if (quote.back()
            .contains(local)) {
            back();
            return;
        }
        Action action = quote.at(local);
        if (action == null || sent || !connected() || !visible() || owner.inventory.getItemStack() != null) return;
        if (action.kind == Kind.LAYOUT) {
            layout(action);
            return;
        }
        // The command is already fixed by the local directory. Do not copy the translated label or hover text.
        sent = true;
        owner.sendChatMessage(action.command);
        mc.displayGuiScreen(new Readout());
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        PathQuote.Frame frame = quote.new Frame(width, height);
        Point mouse = frame.local(mouseX, mouseY);
        RoutePanel.begin();
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(frame.left, frame.top, 0);
            GL11.glScalef(frame.scale, frame.scale, 1F);
            int w = quote.width;
            rect(0, 0, w, quote.height, FRAME);
            rect(1, 1, w - 2, quote.height - 2, PAPER);
            rect(1, 1, w - 2, 24, INK);
            text(fontRendererObj, title, 7, 9, w - 68, PAPER, false);
            button(quote.back(), label("back"), mouse, PAPER);
            Action hover = quote.at(mouse);
            boolean safe = canLeave();
            for (Action option : quote.actions) {
                Rectangle box = option.bounds;
                if (option.kind == Kind.DIRECT) {
                    rect(2, box.y - 2, w - 4, 22, option.kit != null ? 0xffdce9e4 : 0xffe6f4eb);
                    String what = option.kit != null ? label("set." + option.id) : label("unit");
                    text(fontRendererObj, what, 7, box.y + 5, 101, INK, false);
                }
                boolean enabled = visible() && (option.kind != Kind.LAYOUT || safe);
                int color = option.kind == Kind.DIRECT ? DIRECT : option.kind == Kind.PLAN ? PLAN : EXTRA;
                button(box, label(option.kind.key), enabled ? mouse : null, enabled ? color : DISABLED);
            }
            int footer = quote.height - 34;
            rect(1, footer, w - 2, 33, 0xffd0e2dc);
            text(fontRendererObj, label(hint(hover, safe)), 5, footer + 5, w - 10, INK, true);
            String command = hover == null ? label("hover") : hover.preview();
            text(fontRendererObj, command, 5, footer + 18, w - 10, MUTED, true);
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

    private String hint(Action hover, boolean safe) {
        if (sent) return "sent";
        if (!visible()) return "hidden";
        if (hover == null) return "private";
        if (hover.kind == Kind.LAYOUT) return safe ? "aim" : "container";
        if (hover.kind == Kind.RUN) return "first";
        if (hover.kind == Kind.PLAN) return "expand";
        return hover.kit != null ? "place" : "make";
    }

    private void button(Rectangle box, String text, Point mouse, int color) {
        rect(box.x, box.y, box.width, box.height, FRAME);
        rect(box.x + 1, box.y + 1, box.width - 2, box.height - 2, mouse != null && box.contains(mouse) ? GOLD : color);
        text(fontRendererObj, text, box.x + 2, box.y + (box.height - 8) / 2, box.width - 4, INK, true);
    }

    /** Vanilla draws scrollable chat for GuiChat. Keep it read-only and preserve NEI's original return chain. */
    @SideOnly(Side.CLIENT)
    private final class Readout extends GuiChat {

        @Override
        public void drawScreen(int mouseX, int mouseY, float partialTicks) {
            rect(2, height - 19, width - 4, 17, INK);
            text(fontRendererObj, label("read"), 5, height - 14, width - 10, PAPER, true);
        }

        @Override
        protected void mouseClicked(int x, int y, int button) {
            if (button == 0 && y >= height - 19 && y < height - 2 && x >= 2 && x < width - 2) back();
        }

        @Override
        protected void keyTyped(char character, int code) {
            if (code == Keyboard.KEY_ESCAPE || code == Keyboard.KEY_RETURN
                || code == mc.gameSettings.keyBindInventory.getKeyCode()) back();
        }
    }
}
