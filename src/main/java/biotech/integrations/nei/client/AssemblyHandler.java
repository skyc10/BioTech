package biotech.integrations.nei.client;

import java.awt.Point;
import java.util.Collections;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import biotech.content.gtnh.guide.GuideBook;
import biotech.content.gtnh.guide.GuideBook.Page;
import biotech.platform.gtnh.Works;
import codechicken.nei.PositionedStack;
import codechicken.nei.recipe.GuiCraftingRecipe;
import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.recipe.GuiUsageRecipe;
import codechicken.nei.recipe.IUsageHandler;
import codechicken.nei.recipe.TemplateRecipeHandler;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Assembly illustrations are usage references. They are never crafting outputs or transfer targets. */
@SideOnly(Side.CLIENT)
public final class AssemblyHandler extends TemplateRecipeHandler {

    static final String ID = "biotech.assembly";
    private final GuideBook index;

    AssemblyHandler(GuideBook index) {
        this.index = index;
    }

    @Override
    public AssemblyHandler newInstance() {
        return new AssemblyHandler(index);
    }

    @Override
    public String getRecipeName() {
        return RouteHandler.label("assembly");
    }

    @Override
    public String getOverlayIdentifier() {
        return ID;
    }

    @Override
    public boolean hasOverlay(GuiContainer gui, Container container, int recipe) {
        return false;
    }

    @Override
    public String getGuiTexture() {
        return "minecraft:textures/gui/container/crafting_table.png";
    }

    @Override
    public int getRecipeWidth(int recipe) {
        return RouteHandler.WIDTH;
    }

    @Override
    public int getRecipeHeight(int recipe) {
        return AssemblyPanel.HEIGHT;
    }

    @Override
    public void loadCraftingRecipes(String id, Object... query) {
        // Only our explicit 3D button (or NEI's catalogue) can open a diagram by ID.
        if (!ID.equals(id) && !"all".equals(id)) return;
        for (Page page : index.all()) {
            if (!page.model.isEmpty() && (query.length == 0 || page.id.equals(query[0]))) arecipes.add(new View(page));
        }
    }

    @Override
    public void loadUsageRecipes(String id, Object... query) {
        if (!"item".equals(id) || query.length == 0 || !(query[0] instanceof ItemStack)) return;
        ItemStack station = Works.device((ItemStack) query[0]);
        if (!index.hasStation(station)) return;
        for (Page page : index.usages(station)) {
            if (!page.model.isEmpty()) arecipes.add(new View(page));
        }
    }

    @Override
    public IUsageHandler getUsageAndCatalystHandler(String id, Object... items) {
        return getUsageHandler(id, items);
    }

    private View view(int recipe) {
        return (View) arecipes.get(recipe);
    }

    @Override
    public List<String> getSearchText(int recipe) {
        return Collections.singletonList(StatCollector.translateToLocal(view(recipe).page.titleKey()));
    }

    @Override
    public void drawBackground(int recipe) {
        AssemblyPanel.background();
    }

    @Override
    public void drawForeground(int recipe) {
        Minecraft mc = Minecraft.getMinecraft();
        Point mouse = null;
        if (mc.currentScreen instanceof GuiRecipe) {
            GuiRecipe<?> gui = (GuiRecipe<?>) mc.currentScreen;
            if (gui.getHandler() == this) mouse = gui.getRecipeMousePosition(recipe);
        }
        view(recipe).panel()
            .draw(mouse);
    }

    @Override
    public boolean mouseClicked(GuiRecipe<?> gui, int button, int recipe) {
        return view(recipe).panel()
            .click(gui.getRecipeMousePosition(recipe), button);
    }

    @Override
    public boolean mouseScrolled(GuiRecipe<?> gui, int scroll, int recipe) {
        return view(recipe).panel()
            .scroll(gui.getRecipeMousePosition(recipe), scroll);
    }

    boolean openHovered(GuiRecipe<?> gui, int recipe, boolean source) {
        ItemStack hovered = view(recipe).panel()
            .itemAt(gui.getRecipeMousePosition(recipe));
        if (hovered == null) return false;
        if (source) return GuiCraftingRecipe.openRecipeGui("item", hovered);
        if (!GuiUsageRecipe.openRecipeGui("item", hovered)) return false;
        // NEI carries the previous handler across queries. A station also has an assembly tab, so U would
        // appear to reopen the same diagram. Clear only that inherited selection and respect the user's order.
        if (Minecraft.getMinecraft().currentScreen instanceof GuiUsageRecipe) {
            GuiUsageRecipe usages = (GuiUsageRecipe) Minecraft.getMinecraft().currentScreen;
            if (usages != gui && usages.getHandler() instanceof AssemblyHandler) usages.openTargetRecipe(null);
        }
        return true;
    }

    private final class View extends CachedRecipe {

        private final Page page;
        private final List<PositionedStack> station;
        private AssemblyPanel panel;

        View(Page page) {
            this.page = page;
            station = Collections.singletonList(new PositionedStack(page.station(), 4, 3, false));
        }

        /** NEI creates recipe views on worker threads. Keep renderer construction and input on the GUI thread. */
        AssemblyPanel panel() {
            if (panel == null) panel = new AssemblyPanel(page);
            return panel;
        }

        @Override
        public PositionedStack getResult() {
            return null;
        }

        @Override
        public List<PositionedStack> getAuxiliaries() {
            return station;
        }
    }
}
