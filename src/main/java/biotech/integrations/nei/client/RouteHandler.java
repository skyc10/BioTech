package biotech.integrations.nei.client;

import java.awt.Point;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;
import net.minecraftforge.fluids.FluidStack;

import biotech.content.gtnh.guide.GuideBook;
import biotech.content.gtnh.guide.GuideBook.Kind;
import biotech.content.gtnh.guide.GuideBook.Page;
import biotech.content.gtnh.guide.GuideBook.Place;
import biotech.content.gtnh.guide.GuideBook.Text;
import biotech.platform.gtnh.Works;
import biotech.presentation.ProcessCost;
import codechicken.nei.PositionedStack;
import codechicken.nei.recipe.GuiCraftingRecipe;
import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.recipe.IUsageHandler;
import codechicken.nei.recipe.StackInfo;
import codechicken.nei.recipe.TemplateRecipeHandler;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.util.GTUtility;

/** Only the immutable pack index is shared. NEI mutates and filters positioned stacks on its query threads. */
@SideOnly(Side.CLIENT)
public class RouteHandler extends TemplateRecipeHandler {

    static final int WIDTH = 166, HEIGHT = 128;
    static final String STATION = "biotech.routes.station";
    private static final String ROUTES = "biotech.routes";
    final GuideBook index;
    private boolean stationQuery;

    RouteHandler(GuideBook index) {
        this.index = index;
    }

    @Override
    public RouteHandler newInstance() {
        return new RouteHandler(index);
    }

    @Override
    public String getRecipeName() {
        return label("name");
    }

    @Override
    public String getOverlayIdentifier() {
        return stationQuery ? STATION : ROUTES;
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
        return WIDTH;
    }

    @Override
    public int getRecipeHeight(int recipe) {
        return card(recipe).height();
    }

    @Override
    public void loadCraftingRecipes(String id, Object... results) {
        if (ROUTES.equals(id) || STATION.equals(id) || "all".equals(id)) add(index.all());
        else if ("item".equals(id) && results.length > 0 && results[0] instanceof ItemStack)
            loadCraftingRecipes((ItemStack) results[0]);
    }

    @Override
    public void loadUsageRecipes(String id, Object... ingredients) {
        if ("item".equals(id) && ingredients.length > 0 && ingredients[0] instanceof ItemStack)
            loadUsageRecipes((ItemStack) ingredients[0]);
    }

    @Override
    public void loadCraftingRecipes(ItemStack result) {
        find(result, false);
    }

    @Override
    public void loadUsageRecipes(ItemStack input) {
        input = Works.device(input);
        stationQuery = index.hasStation(input);
        find(input, true);
    }

    @Override
    public IUsageHandler getUsageAndCatalystHandler(String id, Object... ingredients) {
        // A console opens its own steps, not every machine registered in this tab.
        return getUsageHandler(id, ingredients);
    }

    private void find(ItemStack stack, boolean usage) {
        if (stack == null || stack.getItem() == null) return;
        List<Page> direct = usage ? index.usages(stack) : index.recipes(stack);
        // NEI may replace GT fluid displays with its own NBT-based fluid drops before sending a query.
        if (StackInfo.isFluidDisplayItem(stack) || StackInfo.isFluidContainer(stack)) {
            FluidStack fluid = StackInfo.getFluid(stack);
            if (fluid != null && fluid.getFluid() != null) {
                ItemStack display = GTUtility.getFluidDisplayStack(fluid.getFluid());
                Set<Page> union = new LinkedHashSet<>(direct);
                union.addAll(usage ? index.usages(display) : index.recipes(display));
                add(union);
                return;
            }
        }
        add(direct);
    }

    final void add(Iterable<Page> pages) {
        for (Page page : pages) arecipes.add(new Card(page));
    }

    static String label(String key) {
        return StatCollector.translateToLocal("biotech.route.nei." + key);
    }

    private static String detail(String key, Object... values) {
        return StatCollector.translateToLocalFormatted("biotech.route.nei.cycle." + key, values);
    }

    static String translate(Text text) {
        Object[] values = text.arguments();
        return values.length == 0 ? StatCollector.translateToLocal(text.key)
            : StatCollector.translateToLocalFormatted(text.key, values);
    }

    final Card card(int recipe) {
        return (Card) arecipes.get(recipe);
    }

    @Override
    public List<String> getSearchText(int recipe) {
        Card card = card(recipe);
        Page page = card.page;
        List<String> lines = new ArrayList<>();
        lines.add(StatCollector.translateToLocal(page.titleKey()));
        lines.add(
            label(
                page.kind.name()
                    .toLowerCase(Locale.ROOT)));
        for (Text text : page.lines) lines.add(translate(text));
        if (page.cost != null) lines.add(card.summary());
        Collections.addAll(lines, card.chances);
        return lines;
    }

    @Override
    public void drawBackground(int recipe) {
        RoutePanel.background(card(recipe));
    }

    @Override
    public void drawForeground(int recipe) {
        RoutePanel.foreground(card(recipe), recipe);
    }

    @Override
    public boolean mouseClicked(GuiRecipe<?> gui, int button, int recipe) {
        Card card = card(recipe);
        if (button != 0) return false;
        Point mouse = gui.getRecipeMousePosition(recipe);
        if (onPath(mouse)) return PathHandler.openRelated(card.page.station());
        if (card.onMachine(mouse)) return MachineRecipeHandler.open(card.page.station());
        if (!card.onButton(mouse)) return false;
        return GuiCraftingRecipe.openRecipeGui(AssemblyHandler.ID, card.page.id);
    }

    static boolean onPath(Point mouse) {
        return mouse != null && mouse.x >= 103 && mouse.x < 131 && mouse.y >= 4 && mouse.y < 18;
    }

    @Override
    public List<String> handleTooltip(GuiRecipe<?> gui, List<String> tip, int recipe) {
        Point mouse = gui.getRecipeMousePosition(recipe);
        Card card = card(recipe);
        if (tip.isEmpty() && onPath(mouse)) tip.add(PathHandler.label("open"));
        if (tip.isEmpty() && card.onMachine(mouse)) tip.add(label("openMachine"));
        if (tip.isEmpty() && card.onButton(mouse)) tip.add(label("open3d"));
        if (tip.isEmpty() && card.onSummary(mouse)) card.describe(tip);
        return tip;
    }

    final class Card extends CachedRecipe {

        static final int SUMMARY_HEIGHT = 14;
        final Page page;
        final MachinePanel machine;
        final List<PositionedStack> inputs = new ArrayList<>();
        final List<PositionedStack> results = new ArrayList<>();
        final List<PositionedStack> references = new ArrayList<>();
        final boolean paired, rolled, machineButton;
        final String[] chances;
        final int gridWidth, gridRows, padding;
        final int footerRows;
        int focusX, focusY;

        Card(Page page) {
            this.page = page;
            boolean dedicated = RouteHandler.this instanceof MachineRecipeHandler;
            List<ItemStack> left = page.inputs();
            List<ItemStack> right = page.outputs();
            paired = !left.isEmpty() && !right.isEmpty();
            chances = chanceLabels(page, right.size());
            rolled = chances.length != 0;
            PositionedStack station = slot(page.station(), 4, 3);
            machineButton = !dedicated && page.kind == Kind.PROCESS
                && !right.isEmpty()
                && index.hasStation(station.item);
            references.add(station);
            List<ItemStack> links = page.links();
            int west = 0, east = 0, north = 0, south = 0;
            for (Place place : page.layout) {
                west = Math.min(west, place.east);
                east = Math.max(east, place.east);
                north = Math.min(north, place.south);
                south = Math.max(south, place.south);
            }
            gridWidth = east - west + 1;
            gridRows = south - north + 1;
            int linkRows = left.isEmpty() && right.isEmpty() && page.layout.isEmpty() ? (links.size() + 6) / 7 : 0;
            padding = 18 * Math.max(Math.max(0, linkRows - 1), gridRows - 3);
            if (!page.layout.isEmpty()) {
                footerRows = 0;
                focusX = 83 - (west + east) * 9;
                focusY = 50 + padding / 2 - (north + south) * 9;
                for (Place place : page.layout) {
                    PositionedStack block = slot(
                        place.stack(),
                        focusX + place.east * 18 - 8,
                        focusY + place.south * 18 - 8);
                    block.setTooltipProvider(
                        item -> Collections.singletonList(
                            place.east == 0 && place.south == 0 ? label("origin")
                                : label("offset") + " X " + signed(place.east) + "  Z " + signed(place.south)));
                    references.add(block);
                }
            } else if (left.isEmpty() && right.isEmpty()) {
                footerRows = 0;
                row(links, references, 83, 50 + padding / 2, 7, false);
            } else {
                row(left, inputs, paired ? 39 : 83, rolled ? 36 : 56, paired ? 3 : 6, false);
                row(
                    right,
                    page.kind == Kind.TRANSFER ? references : results,
                    paired ? 127 : 83,
                    rolled ? 50 : 56,
                    3,
                    true);
                ItemStack selector = page.circuit();
                if (selector != null) {
                    PositionedStack dial = slot(selector, 75, 26);
                    dial.setTooltipProvider(item -> Collections.singletonList(label("dial")));
                    references.add(dial);
                }
                footerRows = (links.size() + 5) / 6;
                if (footerRows > 0) {
                    row(links, references, 101, HEIGHT + 3 + footerRows * 9, 6, false);
                }
            }
            machine = dedicated ? new MachinePanel(this) : null;
        }

        int height() {
            if (machine != null) return machine.height;
            return summaryTop() + (page.cost == null ? 0 : SUMMARY_HEIGHT);
        }

        int summaryTop() {
            if (machine != null) return machine.details;
            return HEIGHT + padding + (footerRows == 0 ? 0 : 6 + footerRows * 18);
        }

        boolean onSummary(Point mouse) {
            return page.cost != null && mouse != null
                && mouse.x >= 1
                && mouse.x < WIDTH - 1
                && mouse.y >= summaryTop()
                && mouse.y < height() - 1;
        }

        private String basis() {
            if (page.kind == Kind.TRANSFER) return "receiver";
            return page.cost.basis.name()
                .toLowerCase(Locale.ROOT);
        }

        String summary() {
            ProcessCost cost = page.cost;
            return detail(basis(), cost.seconds, cost.basis == ProcessCost.Basis.SIFTER ? cost.average : cost.energy);
        }

        private void describe(List<String> tip) {
            ProcessCost cost = page.cost;
            tip.add(label("cycle." + basis() + ".hint"));
            tip.add(detail("energy", cost.power, cost.ticks, cost.energy));
            tip.add(detail("time", cost.seconds));
            if (cost.basis == ProcessCost.Basis.SIFTER) {
                tip.add(detail("yield", cost.units, cost.average, cost.space));
                tip.add(label("local"));
            }
        }

        boolean onButton(Point mouse) {
            return mouse != null && !page.layout.isEmpty()
                && mouse.x >= 131
                && mouse.x < 161
                && mouse.y >= 50 + padding / 2
                && mouse.y < 65 + padding / 2;
        }

        boolean onMachine(Point mouse) {
            return machineButton && mouse != null && mouse.x >= 134 && mouse.x < 162 && mouse.y >= 4 && mouse.y < 18;
        }

        private void row(List<ItemStack> samples, List<PositionedStack> into, int cx, int cy, int columns,
            boolean output) {
            int rows = (samples.size() + columns - 1) / columns;
            for (int i = 0; i < samples.size(); i++) {
                int row = i / columns, column = i % columns;
                int width = Math.min(columns, samples.size() - row * columns);
                int x = cx - 8 - (width - 1) * 10 + column * 20;
                int y = cy - 8 - (rows - 1) * 9 + row * 18;
                PositionedStack positioned = slot(samples.get(i), x, y);
                if (output) {
                    int chance = page.chance(i);
                    positioned.setChance(chance);
                    if (chance < PositionedStack.CHANCE_FULL) {
                        positioned.setTooltipProvider(item -> {
                            List<String> tip = new ArrayList<>();
                            tip.add(percent(chance) + " · " + label("roll"));
                            ProcessCost cost = page.cost;
                            if (cost != null && cost.basis == ProcessCost.Basis.SIFTER)
                                tip.add(detail("yield", cost.units, cost.average, cost.space));
                            return tip;
                        });
                    }
                    if (page.kind == Kind.TRANSFER)
                        positioned.setTooltipProvider(item -> Collections.singletonList(label("retained")));
                }
                into.add(positioned);
            }
        }

        @Override
        public PositionedStack getResult() {
            return null;
        }

        @Override
        public List<PositionedStack> getIngredients() {
            return inputs;
        }

        @Override
        public List<PositionedStack> getOtherStacks() {
            return results;
        }

        @Override
        public List<PositionedStack> getAuxiliaries() {
            return references;
        }
    }

    private static PositionedStack slot(ItemStack stack, int x, int y) {
        return new PositionedStack(stack, x, y, false);
    }

    private static String signed(int value) {
        return value > 0 ? "+" + value : Integer.toString(value);
    }

    private static String percent(int chance) {
        return (chance % 100 == 0 ? Integer.toString(chance / 100) : Float.toString(chance / 100F)) + "%";
    }

    private static String[] chanceLabels(Page page, int count) {
        int guaranteed = 0;
        while (guaranteed < count && page.chance(guaranteed) == PositionedStack.CHANCE_FULL) guaranteed++;
        if (guaranteed == count) return new String[0];
        List<String> groups = new ArrayList<>();
        int first = 0;
        while (first < count) {
            int end = first + 1;
            while (end < count && page.chance(end) == page.chance(first)) end++;
            groups.add((end - first) + " × " + percent(page.chance(first)));
            first = end;
        }
        return groups.toArray(new String[0]);
    }
}
