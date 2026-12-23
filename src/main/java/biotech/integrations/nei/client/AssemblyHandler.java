package biotech.integrations.nei.client;

import java.awt.Point;
import java.util.Collections;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.inventory.Container;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import biotech.content.gtnh.guide.GuideBook;
import biotech.content.gtnh.guide.GuideBook.Page;
import biotech.platform.gtnh.BioTech;
import biotech.platform.gtnh.Works;
import codechicken.nei.PositionedStack;
import codechicken.nei.recipe.GuiCraftingRecipe;
import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.recipe.GuiRecipeTab;
import codechicken.nei.recipe.GuiUsageRecipe;
import codechicken.nei.recipe.HandlerInfo;
import codechicken.nei.recipe.IUsageHandler;
import codechicken.nei.recipe.Recipe.RecipeId;
import codechicken.nei.recipe.TemplateRecipeHandler;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Assembly illustrations are usage references. They are never crafting outputs or transfer targets. */
@SideOnly(Side.CLIENT)
public final class AssemblyHandler extends TemplateRecipeHandler {

    static final String ID = "biotech.assembly";
    static final String RELATED = "biotech.assembly.related";
    private final GuideBook index;
    private boolean relatedOnly;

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
        return relatedOnly ? RELATED : ID;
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
            if (!page.model.isEmpty() && (query.length == 0 || page.id.equals(query[0])))
                arecipes.add(new View(page, false, null));
        }
    }

    @Override
    public void loadUsageRecipes(String id, Object... query) {
        if (!"item".equals(id) || query.length == 0 || !(query[0] instanceof ItemStack)) return;
        loadUsageRecipes((ItemStack) query[0]);
    }

    @Override
    public void loadUsageRecipes(ItemStack input) {
        ItemStack sample = Works.device(input);
        // Components such as GT hatches have no local diagram. Keep their associated blueprints separate
        // from the normal operation order, and do not infer placement from ingredients or related links.
        boolean local = false;
        for (Page page : index.assemblies(sample)) {
            boolean sameStation = sample.isItemEqual(page.station());
            local |= sameStation;
            arecipes.add(new View(page, sameStation, sameStation ? null : sample));
        }
        relatedOnly = !local && !arecipes.isEmpty() && !promotePart(sample);
    }

    /** Prioritise our building parts, never foreign usages or a device's own instructions. */
    private boolean promotePart(ItemStack sample) {
        String name = Item.itemRegistry.getNameForObject(sample.getItem());
        return name != null && name.startsWith(BioTech.ID + ":") && !index.hasStation(sample);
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
        UsageTarget target = usageTarget(recipe, hovered);
        // A local U query already contains its operations. Switching tabs avoids stacking identical diagrams.
        if (target == UsageTarget.LOCAL_STATION && gui instanceof GuiUsageRecipe) {
            RecipeId steps = operations(((GuiUsageRecipe) gui).getCurrentRecipeHandlers());
            if (steps != null) gui.openTargetRecipe(steps);
            return true;
        }
        if (!GuiUsageRecipe.openRecipeGui("item", hovered)) return false;
        // Explicit 3D links and neighbouring diagrams require a fresh station query. For other parts, clear
        // the inherited assembly tab and honour the user's normal usage order.
        if (Minecraft.getMinecraft().currentScreen instanceof GuiUsageRecipe) {
            GuiUsageRecipe usages = (GuiUsageRecipe) Minecraft.getMinecraft().currentScreen;
            if (usages == gui) return true;
            RecipeId steps = target == UsageTarget.PART ? null : operations(usages.getCurrentRecipeHandlers());
            if (steps != null || usages.getHandler() instanceof AssemblyHandler) usages.openTargetRecipe(steps);
        }
        return true;
    }

    enum UsageTarget {
        PART,
        STATION,
        LOCAL_STATION
    }

    UsageTarget usageTarget(int recipe, ItemStack hovered) {
        View view = view(recipe);
        if (!hovered.isItemEqual(view.page.station())) return UsageTarget.PART;
        return view.localQuery ? UsageTarget.LOCAL_STATION : UsageTarget.STATION;
    }

    /** Target the registered tab without pinning a specific recipe or bypassing NEI's handler filter. */
    static RecipeId operations(List<IUsageHandler> handlers) {
        for (IUsageHandler handler : handlers) {
            if (!(handler instanceof RouteHandler) || !RouteHandler.STATION.equals(handler.getOverlayIdentifier()))
                continue;
            HandlerInfo info = GuiRecipeTab.getHandlerInfo(handler.getHandlerId(), handler.getOverlayIdentifier());
            if (info != null) return RecipeId.of(null, info.getHandlerName(), Collections.emptyList());
        }
        return null;
    }

    private final class View extends CachedRecipe {

        private final Page page;
        private final boolean localQuery;
        private final ItemStack component;
        private final List<PositionedStack> station;
        private AssemblyPanel panel;

        View(Page page, boolean localQuery, ItemStack component) {
            this.component = ItemStack.copyItemStack(component);
            this.page = page;
            this.localQuery = localQuery;
            station = Collections.singletonList(new PositionedStack(page.station(), 4, 3, false));
        }

        /** NEI creates recipe views on worker threads. Keep renderer construction and input on the GUI thread. */
        AssemblyPanel panel() {
            if (panel == null) panel = new AssemblyPanel(page, component);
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
