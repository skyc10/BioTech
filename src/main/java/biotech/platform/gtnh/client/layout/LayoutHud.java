package biotech.platform.gtnh.client.layout;

import java.lang.ref.WeakReference;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiNewChat;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.entity.player.EntityPlayer.EnumChatVisibility;
import net.minecraft.util.StatCollector;

import org.lwjgl.opengl.GL11;

import biotech.content.plan.LayoutHint;
import biotech.content.plan.LayoutHint.Ink;
import biotech.content.plan.LayoutHint.Span;
import biotech.content.plan.LayoutView;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Draw one local placement reference. The overlay owner handles visibility and supplies an immutable observation. */
@SideOnly(Side.CLIENT)
public final class LayoutHud {

    // One measurement only. Closing the guide can release its cells without another call to draw.
    private static WeakReference<LayoutView> last = new WeakReference<>(null);
    private static LayoutHint card;
    private static FontRenderer font;
    private static String language;
    private static long translations;
    private static int w, h, chatWidth, chatHeight, fontHeight;
    private static boolean unicode, safe;

    private LayoutHud() {}

    public static void draw(LayoutView view, int width, int height, boolean fits) {
        Minecraft client = Minecraft.getMinecraft();
        if (view == null || client == null || client.fontRenderer == null || client.gameSettings == null) return;
        FontRenderer current = client.fontRenderer;
        GameSettings options = client.gameSettings;
        boolean hidden = options.chatVisibility == EnumChatVisibility.HIDDEN;
        // The chat transform scales its height, but wraps against width / scale before drawing.
        int cw = hidden ? 0 : GuiNewChat.func_146233_a(options.chatWidth) + 6;
        int ch = hidden ? 0
            : (int) Math.ceil(GuiNewChat.func_146243_b(options.chatHeightUnfocused) * options.chatScale);
        long stamp = StatCollector.getLastTranslationUpdateTimeInMilliseconds();
        if (last.get() != view || safe != fits
            || w != width
            || h != height
            || chatWidth != cw
            || chatHeight != ch
            || font != current
            || fontHeight != current.FONT_HEIGHT
            || unicode != current.getUnicodeFlag()
            || stamp != translations
            || !options.language.equals(language)) {
            card = LayoutHint.fit(
                view,
                fits,
                width,
                height,
                cw,
                ch,
                current.FONT_HEIGHT,
                StatCollector::translateToLocal,
                current::getStringWidth);
            last = new WeakReference<>(view);
            safe = fits;
            w = width;
            h = height;
            chatWidth = cw;
            chatHeight = ch;
            font = current;
            language = options.language;
            fontHeight = current.FONT_HEIGHT;
            unicode = current.getUnicodeFlag();
            translations = stamp;
        }
        if (card == null) return;
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_TEXTURE_BIT);
        try {
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glColor4f(1, 1, 1, 1);
            int x = card.left, y = card.top, right = x + card.width, bottom = y + card.height;
            int edge = y + card.pitch + 4;
            Gui.drawRect(x, y, right, bottom, 0xEE0B1C21);
            Gui.drawRect(x, y, right, edge, 0xF41A3940);
            Gui.drawRect(x, y, x + 2, bottom, color(fits ? Ink.REFERENCE : Ink.WRONG));
            Gui.drawRect(x + 2, edge, right, edge + 1, 0xFF3B5157);
            if (view.total > 0 && view.matched > 0) {
                int filled = (int) ((card.width - 2L) * Math.min(view.matched, view.total) / view.total);
                Gui.drawRect(x + 2, edge, x + 2 + filled, edge + 1, color(Ink.MATCH));
            }
            for (Span span : card.spans) font.drawString(span.text, span.x, span.y, color(span.ink));
        } finally {
            GL11.glPopAttrib();
        }
    }

    /** The world overlay uses the same hues. Text also names every reported count. */
    private static int color(Ink ink) {
        switch (ink) {
            case MATCH:
                return 0xFF72DDA5;
            case MISSING:
                return 0xFFFFD064;
            case WRONG:
                return 0xFFFF6666;
            case UNKNOWN:
                return 0xFF99ABB7;
            case REFERENCE:
                return 0xFFBDA6FF;
            case FACE:
                return 0xFF56E5FF;
            default:
                return 0xFFF7FFF8;
        }
    }
}
