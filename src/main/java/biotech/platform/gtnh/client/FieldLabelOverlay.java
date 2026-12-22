package biotech.platform.gtnh.client;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiNewChat;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.entity.player.EntityPlayer.EnumChatVisibility;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.StatCollector;
import net.minecraftforge.client.event.RenderGameOverlayEvent;

import org.lwjgl.opengl.GL11;

import biotech.content.plan.ProjectCatalog;
import biotech.platform.gtnh.MakeIndex;
import biotech.presentation.FieldLabel;
import biotech.presentation.FieldLabel.Layout;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Opt-in reference beside the crosshair. Uses the existing client hit, without a second ray trace or a packet. */
@SideOnly(Side.CLIENT)
public final class FieldLabelOverlay {

    private final MakeIndex recipes;
    private final ProjectCatalog catalog;

    // Keep only the last variant and its layout. Neither a world nor a player belongs in the cache.
    private Block last;
    private FontRenderer font;
    private int variant, width, height, chat, lineHeight;
    private boolean unicode;
    private String language;
    private long translations;
    private Layout card;

    public FieldLabelOverlay(MakeIndex recipes, ProjectCatalog catalog) {
        this.recipes = recipes;
        this.catalog = catalog;
    }

    @SubscribeEvent
    public void show(RenderGameOverlayEvent.Post event) {
        if (event.type != RenderGameOverlayEvent.ElementType.ALL) return;
        Minecraft mc = Minecraft.getMinecraft();
        GameSettings options = mc.gameSettings;
        if (mc.theWorld == null || mc.thePlayer == null
            || mc.renderViewEntity != mc.thePlayer
            || mc.currentScreen != null
            || !mc.inGameHasFocus
            || options.hideGUI
            || options.showDebugInfo
            || options.keyBindPlayerList.getIsKeyPressed()
            || !options.keyBindSneak.getIsKeyPressed()
            || !mc.thePlayer.isSneaking()
            || !mc.thePlayer.isEntityAlive()) return;
        ItemStack book = mc.thePlayer.getHeldItem();
        if (book == null || book.getItem() != Items.book
            || book.getItemDamage() != 0
            || book.hasTagCompound()
            || book.stackSize < 1
            || book.stackSize > book.getMaxStackSize()) return;
        MovingObjectPosition hit = mc.objectMouseOver;
        if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) return;
        int x = hit.blockX, y = hit.blockY, z = hit.blockZ;
        if (!mc.theWorld.blockExists(x, y, z)) return;
        Block block = mc.theWorld.getBlock(x, y, z);
        if (block == null) return;
        int meta = mc.theWorld.getBlockMetadata(x, y, z);
        int w = event.resolution.getScaledWidth(), h = event.resolution.getScaledHeight();
        int reserved = options.chatVisibility == EnumChatVisibility.HIDDEN ? 0
            : (int) Math.ceil(GuiNewChat.func_146243_b(options.chatHeightUnfocused) * options.chatScale);
        long stamp = StatCollector.getLastTranslationUpdateTimeInMilliseconds();
        if (last != block || variant != meta
            || width != w
            || height != h
            || chat != reserved
            || font != mc.fontRenderer
            || lineHeight != font.FONT_HEIGHT
            || unicode != font.getUnicodeFlag()
            || translations != stamp
            || !options.language.equals(language)) {
            last = block;
            variant = meta;
            width = w;
            height = h;
            chat = reserved;
            font = mc.fontRenderer;
            lineHeight = font.FONT_HEIGHT;
            unicode = font.getUnicodeFlag();
            translations = stamp;
            language = options.language;
            FieldLabel label = FieldLabelText.read(block, meta, catalog, recipes);
            card = label == null ? null : label.fit(w, h, reserved, lineHeight, font::getStringWidth);
        }
        if (card != null) draw(font, card);
    }

    private static void draw(FontRenderer font, Layout label) {
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_TEXTURE_BIT);
        try {
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glColor4f(1, 1, 1, 1);
            int left = label.left, top = label.top, right = left + label.width, bottom = top + label.height;
            Gui.drawRect(left, top, right, bottom, 0xe50d1e22);
            Gui.drawRect(left, top, right, top + label.pitch + 5, 0xf51b4543);
            Gui.drawRect(left, top, left + 2, bottom, 0xff70dcae);
            int x = left + 7, y = top + 4;
            font.drawString(label.title, x, y, 0xfff0fff6);
            if (!label.badge.isEmpty()) {
                int bx = right - 7 - font.getStringWidth(label.badge);
                Gui.drawRect(bx - 3, y - 2, right - 4, y + label.pitch - 1, 0xffabebd0);
                font.drawString(label.badge, bx, y, 0xff143531);
            }
            y += label.pitch + 3;
            if (!label.path.isEmpty()) {
                font.drawString(label.path, x, y, 0xff8adcd1);
                y += label.pitch;
            }
            for (String line : label.lines) {
                font.drawString(line, x, y, 0xffe6efec);
                y += label.pitch;
            }
            if (!label.recipe.isEmpty()) font.drawString(label.recipe, x, y, 0xffffdc8b);
        } finally {
            GL11.glPopAttrib();
        }
    }
}
