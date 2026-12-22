package biotech.integrations.nei.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiContainer;

import codechicken.nei.KeyManager;
import codechicken.nei.guihook.IContainerInputHandler;
import codechicken.nei.recipe.GuiRecipe;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * NEI 2.8.178 dispatches recipe hotkeys through GuiContainerManager. Its template's keyTyped method
 * is not called for a projected block or the text next to a route icon. Leave ordinary slots, search, clicks and all
 * other windows to NEI.
 */
@SideOnly(Side.CLIENT)
final class AssemblyKeys implements IContainerInputHandler {

    @Override
    public boolean onHotkeyPressed(GuiContainer window) {
        if (!(window instanceof GuiRecipe) || Minecraft.getMinecraft().currentScreen != window) return false;
        GuiRecipe<?> gui = (GuiRecipe<?>) window;
        if (!(gui.getHandler() instanceof AssemblyHandler) && !(gui.getHandler() instanceof PathHandler)) return false;
        boolean source = KeyManager.isKeyDown("recipe.recipe");
        if (!source && !KeyManager.isKeyDown("recipe.usage")) return false;
        for (int recipe : gui.getRecipeIndices()) {
            if (gui.getHandler() instanceof PathHandler) {
                if (((PathHandler) gui.getHandler()).openHovered(gui, recipe, source)) return true;
            } else if (((AssemblyHandler) gui.getHandler()).openHovered(gui, recipe, source)) return true;
        }
        return false;
    }

    @Override
    public boolean keyTyped(GuiContainer gui, char keyChar, int keyID) {
        return false;
    }

    @Override
    public boolean lastKeyTyped(GuiContainer gui, char keyChar, int keyID) {
        return false;
    }

    @Override
    public void onKeyTyped(GuiContainer gui, char keyChar, int keyID) {}

    @Override
    public boolean mouseClicked(GuiContainer gui, int x, int y, int button) {
        return false;
    }

    @Override
    public void onMouseClicked(GuiContainer gui, int x, int y, int button) {}

    @Override
    public void onMouseUp(GuiContainer gui, int x, int y, int button) {}

    @Override
    public boolean mouseScrolled(GuiContainer gui, int x, int y, int scroll) {
        return false;
    }

    @Override
    public void onMouseScrolled(GuiContainer gui, int x, int y, int scroll) {}

    @Override
    public void onMouseDragged(GuiContainer gui, int x, int y, int button, long duration) {}
}
