package biotech.integrations.nei.client;

import java.util.List;

import net.minecraft.item.ItemStack;

import biotech.content.gtnh.guide.GuideBook;
import biotech.platform.gtnh.Works;
import codechicken.nei.recipe.GuiCraftingRecipe;
import codechicken.nei.recipe.GuiRecipe;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** A station's productive steps, accessible from U or an explicit station link. R stays with the original handlers. */
@SideOnly(Side.CLIENT)
public final class MachineRecipeHandler extends RouteHandler {

    static final String ID = "biotech.machine_recipes";

    MachineRecipeHandler(GuideBook index) {
        super(index);
    }

    @Override
    public MachineRecipeHandler newInstance() {
        return new MachineRecipeHandler(index);
    }

    @Override
    public String getRecipeName() {
        if (arecipes.isEmpty()) return label("machineTab");
        return card(0).page.station()
            .getDisplayName() + " · " + label("machine");
    }

    @Override
    public String getOverlayIdentifier() {
        return ID;
    }

    @Override
    public void loadUsageRecipes(ItemStack input) {
        ItemStack station = Works.device(input);
        if (index.hasStation(station)) add(index.processes(station));
    }

    @Override
    public void loadCraftingRecipes(String id, Object... query) {
        if (ID.equals(id) && query.length == 1 && query[0] instanceof ItemStack) loadUsageRecipes((ItemStack) query[0]);
    }

    @Override
    public void loadCraftingRecipes(ItemStack result) {
        // A second source tab would duplicate the real output index in RouteHandler.
    }

    @Override
    public void drawBackground(int recipe) {
        card(recipe).machine.background();
    }

    @Override
    public void drawForeground(int recipe) {
        card(recipe).machine.foreground(recipe);
    }

    @Override
    public List<String> handleTooltip(GuiRecipe<?> gui, List<String> tip, int recipe) {
        Card card = card(recipe);
        if (tip.isEmpty() && card.onSummary(gui.getRecipeMousePosition(recipe))) {
            super.handleTooltip(gui, tip, recipe);
            for (biotech.content.gtnh.guide.GuideBook.Text line : card.page.lines) tip.add(translate(line));
            return tip;
        }
        return super.handleTooltip(gui, tip, recipe);
    }

    static boolean open(ItemStack station) {
        if (station == null || station.getItem() == null) return false;
        return GuiCraftingRecipe.openRecipeGui(ID, new ItemStack(station.getItem(), 1, station.getItemDamage()));
    }
}
