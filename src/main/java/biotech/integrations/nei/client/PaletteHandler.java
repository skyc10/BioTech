package biotech.integrations.nei.client;

import java.awt.Point;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.inventory.Container;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import biotech.content.plan.MaterialPalette;
import biotech.content.plan.ProjectCatalog;
import biotech.content.plan.ProjectCatalog.Part;
import biotech.content.plan.ProjectCatalog.Style;
import biotech.platform.gtnh.Works;
import codechicken.nei.PositionedStack;
import codechicken.nei.recipe.GuiCraftingRecipe;
import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.recipe.IUsageHandler;
import codechicken.nei.recipe.TemplateRecipeHandler;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Usage-only comparison. Keep every swatch in an auxiliary slot, including the selected material. */
@SideOnly(Side.CLIENT)
public final class PaletteHandler extends TemplateRecipeHandler {

    static final String ID = "biotech.palette";
    static final int HEIGHT = 166;
    private final ProjectCatalog catalog;
    private final Map<Item, Map<Integer, Part>> banks;

    PaletteHandler(ProjectCatalog catalog) {
        this(catalog, new IdentityHashMap<>());
        for (String bank : catalog.banks()) {
            Map<Integer, Part> variants = catalog.variants(bank);
            Part first = variants.values()
                .iterator()
                .next();
            if (first.style == Style.CONSOLE) continue;
            ItemStack sample = Works.stack(first.id);
            if (sample != null && sample.getItem() != null) banks.put(sample.getItem(), variants);
        }
    }

    private PaletteHandler(ProjectCatalog catalog, Map<Item, Map<Integer, Part>> banks) {
        this.catalog = catalog;
        this.banks = banks;
    }

    private Part find(Item item, int meta) {
        Map<Integer, Part> variants = banks.get(item);
        return variants == null ? null : variants.get(meta);
    }

    boolean contains(ItemStack input) {
        return input != null && find(input.getItem(), input.getItemDamage()) != null;
    }

    ItemStack target(Block block, int meta) {
        if (!(block instanceof Works)) return null;
        Part part = find(Item.getItemFromBlock(block), meta);
        return part == null ? null : Works.stack(part.id);
    }

    static String label(String key) {
        return StatCollector.translateToLocal("biotech.palette." + key);
    }

    @Override
    public PaletteHandler newInstance() {
        return new PaletteHandler(catalog, banks);
    }

    @Override
    public String getRecipeName() {
        return label("name");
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
        return HEIGHT;
    }

    @Override
    public void loadUsageRecipes(String id, Object... query) {
        if ("item".equals(id) && query.length > 0 && query[0] instanceof ItemStack)
            loadUsageRecipes((ItemStack) query[0]);
    }

    @Override
    public void loadUsageRecipes(ItemStack input) {
        if (input == null) return;
        Part part = find(input.getItem(), input.getItemDamage());
        if (part != null) arecipes.add(new View(MaterialPalette.lookup(catalog, part.id)));
    }

    @Override
    public IUsageHandler getUsageAndCatalystHandler(String id, Object... query) {
        return getUsageHandler(id, query);
    }

    private View view(int recipe) {
        return (View) arecipes.get(recipe);
    }

    @Override
    public List<String> getSearchText(int recipe) {
        View view = view(recipe);
        List<String> lines = new ArrayList<>();
        lines.add(label("family"));
        lines.add(label("variants"));
        lines.add(label(view.page.focus.bank));
        for (PositionedStack sample : view.samples) lines.add(sample.item.getDisplayName());
        return lines;
    }

    @Override
    public void drawBackground(int recipe) {
        PalettePanel.background(view(recipe));
    }

    @Override
    public void drawForeground(int recipe) {
        PalettePanel.foreground(view(recipe));
    }

    @Override
    public boolean mouseClicked(GuiRecipe<?> gui, int button, int recipe) {
        if (button != 0) return false;
        Point mouse = gui.getRecipeMousePosition(recipe);
        View card = view(recipe);
        for (PositionedStack slot : card.samples) {
            if (mouse.x >= slot.relx && mouse.x < slot.relx + 16 && mouse.y >= slot.rely && mouse.y < slot.rely + 16)
                return GuiCraftingRecipe.openRecipeGui("item", slot.item.copy());
        }
        return false;
    }

    final class View extends CachedRecipe {

        final MaterialPalette page;
        final List<PositionedStack> samples = new ArrayList<>();

        View(MaterialPalette page) {
            this.page = page;
            samples.add(new PositionedStack(Works.stack(page.focus.id), 5, 5, false));
            addRow(page.family, PalettePanel.FAMILY);
            addRow(page.variants, PalettePanel.VARIANTS);
        }

        private void addRow(List<Part> group, int top) {
            for (int i = 0; i < group.size(); i++) {
                ItemStack sample = Works.stack(group.get(i).id);
                samples.add(new PositionedStack(sample, 9 + i % 7 * 22, top + i / 7 * 20, false));
            }
        }

        @Override
        public PositionedStack getResult() {
            return null;
        }

        @Override
        public List<PositionedStack> getAuxiliaries() {
            return samples;
        }
    }
}
