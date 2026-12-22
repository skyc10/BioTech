package biotech.integrations.nei.client;

import java.awt.Point;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import biotech.content.plan.WorkshopPaths;
import biotech.content.plan.WorkshopPaths.Path;
import codechicken.nei.PositionedStack;
import codechicken.nei.recipe.GuiCraftingRecipe;
import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.recipe.GuiUsageRecipe;
import codechicken.nei.recipe.IUsageHandler;
import codechicken.nei.recipe.TemplateRecipeHandler;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Recommendations only. A path is neither a producing recipe nor an extra progression requirement. */
@SideOnly(Side.CLIENT)
public final class PathHandler extends TemplateRecipeHandler {

    static final String ID = "biotech.paths";
    private static final String INDEX = "index";
    private final PathDevices devices;
    private boolean direct;

    PathHandler(PathDevices devices) {
        this.devices = devices;
    }

    static String label(String key) {
        return StatCollector.translateToLocal("biotech.atlas." + key);
    }

    @Override
    public PathHandler newInstance() {
        return new PathHandler(devices);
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
        return PathPanel.height(view(recipe).path);
    }

    @Override
    public void loadCraftingRecipes(String id, Object... query) {
        if (!ID.equals(id) && !"all".equals(id)) return;
        direct = ID.equals(id) && query.length != 0;
        if (!direct || INDEX.equals(query[0])) arecipes.add(new View(null, null));
        for (Path path : WorkshopPaths.ALL) {
            if ((!direct || path.key.equals(query[0])) && devices.available(path))
                arecipes.add(new View(path, direct && query.length > 1 ? query[1] : null));
        }
    }

    @Override
    public void loadUsageRecipes(String id, Object... query) {
        if ("item".equals(id) && query.length > 0 && query[0] instanceof ItemStack)
            loadUsageRecipes((ItemStack) query[0]);
    }

    @Override
    public void loadUsageRecipes(ItemStack input) {
        String name = devices.key(input);
        if (name == null) return;
        for (Path path : WorkshopPaths.ALL) {
            if (path.devices.contains(name) && devices.available(path)) arecipes.add(new View(path, name));
        }
    }

    @Override
    public IUsageHandler getUsageAndCatalystHandler(String id, Object... query) {
        return getUsageHandler(id, query);
    }

    static boolean openRelated(ItemStack station) {
        PathDevices directory = NEIBioTechConfig.devices();
        if (directory == null) return false;
        String id = directory.key(station);
        if (id != null) {
            for (Path path : WorkshopPaths.ALL) {
                if (path.devices.contains(id) && directory.available(path))
                    return GuiCraftingRecipe.openRecipeGui(ID, path.key, id);
            }
        }
        return GuiCraftingRecipe.openRecipeGui(ID, INDEX);
    }

    /** Paging within a path browser must not grow an unbounded chain of NEI screens. */
    private boolean go(GuiRecipe<?> gui, String key) {
        if (!GuiCraftingRecipe.openRecipeGui(ID, key)) return false;
        GuiScreen opened = Minecraft.getMinecraft().currentScreen;
        if (direct && opened instanceof GuiCraftingRecipe && ((GuiCraftingRecipe) opened).prevGui == gui) {
            ((GuiCraftingRecipe) opened).prevGui = gui.prevGui;
        }
        return true;
    }

    private View view(int recipe) {
        return (View) arecipes.get(recipe);
    }

    @Override
    public List<String> getSearchText(int recipe) {
        View card = view(recipe);
        List<String> lines = new ArrayList<>();
        if (card.path == null) lines.add(label("indexTitle"));
        else {
            lines.add(label("line." + card.path.key));
            for (String id : card.path.devices) {
                lines.add(
                    devices.copy(id)
                        .getDisplayName());
                lines.add(label("step." + id));
                lines.add(devices.tier(id));
            }
        }
        return lines;
    }

    @Override
    public void drawBackground(int recipe) {
        PathPanel.background(view(recipe));
    }

    @Override
    public void drawForeground(int recipe) {
        Point mouse = null;
        GuiScreen screen = Minecraft.getMinecraft().currentScreen;
        if (screen instanceof GuiRecipe && ((GuiRecipe<?>) screen).getHandler() == this)
            mouse = ((GuiRecipe<?>) screen).getRecipeMousePosition(recipe);
        PathPanel.foreground(view(recipe), devices, mouse);
    }

    @Override
    public boolean mouseClicked(GuiRecipe<?> gui, int button, int recipe) {
        if (button != 0) return false;
        Point mouse = gui.getRecipeMousePosition(recipe);
        View card = view(recipe);
        if (card.path == null) {
            Path selected = PathPanel.entry(mouse);
            return selected != null && devices.available(selected) && go(gui, selected.key);
        }
        if (PathPanel.index(mouse)) return go(gui, INDEX);
        if (PathPanel.quote(card.path, mouse)) {
            if (gui.getHandler() == this && gui.getRecipeIndices()
                .contains(recipe)) PathQuoteScreen.open(gui, PathPanel.device(card.path, mouse), devices);
            return true;
        }
        int delta = PathPanel.turn(card.path, mouse);
        if (delta != 0) {
            List<Path> paths = WorkshopPaths.ALL;
            int current = paths.indexOf(card.path);
            for (int step = 1; step < paths.size(); step++) {
                Path next = paths.get(Math.floorMod(current + delta * step, paths.size()));
                if (devices.available(next)) return go(gui, next.key);
            }
            return false;
        }
        return openHovered(gui, recipe, PathPanel.make(mouse));
    }

    boolean openHovered(GuiRecipe<?> gui, int recipe, boolean recipeKey) {
        String id = PathPanel.device(view(recipe).path, gui.getRecipeMousePosition(recipe));
        if (id == null) return false;
        ItemStack station = devices.copy(id);
        if (recipeKey) return GuiCraftingRecipe.openRecipeGui("item", station);
        if (!GuiUsageRecipe.openRecipeGui("item", station)) return false;
        // A previous path tab would otherwise win over the selected station's own operation tab.
        GuiScreen screen = Minecraft.getMinecraft().currentScreen;
        if (screen instanceof GuiUsageRecipe && screen != gui
            && ((GuiUsageRecipe) screen).getHandler() instanceof PathHandler)
            ((GuiUsageRecipe) screen).openTargetRecipe(null);
        return true;
    }

    @Override
    public List<String> handleTooltip(GuiRecipe<?> gui, List<String> tip, int recipe) {
        if (!tip.isEmpty()) return tip;
        Point mouse = gui.getRecipeMousePosition(recipe);
        View card = view(recipe);
        if (card.path == null) {
            Path path = PathPanel.entry(mouse);
            if (path != null && devices.available(path)) {
                tip.add(label("line." + path.key));
                for (String id : path.devices) tip.add(
                    devices.copy(id)
                        .getDisplayName());
            }
        } else {
            String id = PathPanel.device(card.path, mouse);
            if (PathPanel.quote(card.path, mouse)) {
                tip.add(PathQuoteScreen.label("choose"));
                tip.add(PathQuoteScreen.label("private"));
            } else if (id != null) {
                tip.add(
                    devices.copy(id)
                        .getDisplayName() + " · "
                        + label(PathPanel.make(mouse) ? "make" : "how"));
                tip.add(label("step." + id));
            } else if (PathPanel.index(mouse)) tip.add(label("page"));
            else if (PathPanel.turn(card.path, mouse) != 0)
                tip.add(label(PathPanel.turn(card.path, mouse) < 0 ? "back" : "next"));
        }
        return tip;
    }

    final class View extends CachedRecipe {

        final Path path;
        final int focus;
        private final List<PositionedStack> machines = new ArrayList<>();

        View(Path path, Object focus) {
            this.path = path;
            this.focus = path == null ? -1 : path.devices.indexOf(focus);
            if (path != null) for (String id : path.devices) {
                machines.add(new PositionedStack(devices.copy(id), 6, PathPanel.top(machines.size()) + 4, false));
            }
        }

        @Override
        public PositionedStack getResult() {
            return null;
        }

        @Override
        public List<PositionedStack> getAuxiliaries() {
            return machines;
        }
    }
}
