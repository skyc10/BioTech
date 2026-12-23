package biotech.integrations.nei.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import org.lwjgl.opengl.GL11;

import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.client.FieldPage;
import biotech.platform.gtnh.farm.WildPlant;
import biotech.platform.gtnh.farm.WildPlants;
import codechicken.nei.PositionedStack;
import codechicken.nei.recipe.TemplateRecipeHandler;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Wild harvest only. Native crafting, machine and crop-stick handlers own their respective processes. */
@SideOnly(Side.CLIENT)
public final class FieldHandler extends TemplateRecipeHandler {

    static final int HEIGHT = 154;
    private static final String ID = "biotech.field";

    private static String label(String key) {
        return StatCollector.translateToLocal("biotech.plant." + key);
    }

    @Override
    public FieldHandler newInstance() {
        return new FieldHandler();
    }

    @Override
    public String getOverlayIdentifier() {
        return ID;
    }

    @Override
    public String getRecipeName() {
        return label("nei");
    }

    @Override
    public String getGuiTexture() {
        return "minecraft:textures/gui/container/crafting_table.png";
    }

    @Override
    public boolean hasOverlay(GuiContainer gui, Container container, int recipe) {
        return false;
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
    public void loadCraftingRecipes(String id, Object... query) {
        if (ID.equals(id) || "all".equals(id)) all();
        else if ("item".equals(id) && query.length > 0 && query[0] instanceof ItemStack)
            loadCraftingRecipes((ItemStack) query[0]);
    }

    private void all() {
        for (WildPlant p : WildPlants.all()) arecipes.add(new Harvest(p));
    }

    @Override
    public void loadCraftingRecipes(ItemStack result) {
        if (result == null) return;
        WildPlant p = WildPlants.byItem(result.getItem());
        if (p != null && result.getItem() == p.product) arecipes.add(new Harvest(p));
    }

    @Override
    public void loadUsageRecipes(String id, Object... query) {
        if ("item".equals(id) && query.length > 0 && query[0] instanceof ItemStack)
            loadUsageRecipes((ItemStack) query[0]);
    }

    @Override
    public void loadUsageRecipes(ItemStack input) {
        if (input == null) return;
        WildPlant p = WildPlants.byItem(input.getItem());
        if (p != null && input.getItem() == p.seed) arecipes.add(new Harvest(p));
        else if (input.isItemEqual(Works.stack("biotech:seed_atlas"))) all();
    }

    @Override
    public void drawBackground(int recipe) {
        RoutePanel.begin();
        try {
            RoutePanel.rect(0, 0, RouteHandler.WIDTH, HEIGHT, 0xff193535);
            RoutePanel.rect(2, 20, RouteHandler.WIDTH - 4, 33, 0xff37605a);
            RoutePanel.rect(2, 54, RouteHandler.WIDTH - 4, 65, 0xffe6f3eb);
            RoutePanel.rect(6, 27, 19, 19, 0xffcee0d7);
            RoutePanel.rect(141, 27, 19, 19, 0xffffda8b);
        } finally {
            GL11.glPopAttrib();
        }
    }

    @Override
    public void drawForeground(int recipe) {
        WildPlant p = ((Harvest) arecipes.get(recipe)).plant;
        RoutePanel.begin();
        try {
            FontRenderer font = Minecraft.getMinecraft().fontRenderer;
            RoutePanel.text(
                font,
                StatCollector.translateToLocal("tile.biotech." + p.slug + ".name"),
                6,
                6,
                154,
                0xff98e8c0,
                true);
            for (int i = 0; i < 4; i++) FieldPage.sprite(p, i + 1, 28 + 28 * i, 22, 27);
            RoutePanel.text(font, label(p.slug + ".find"), 6, 58, 154, 0xff31695d, true);
            FieldPage.wrap(font, label(p.slug + ".grow"), 7, 69, 152, 3, 0x163537);
            FieldPage.wrap(font, label(p.slug + ".use"), 7, 98, 152, 2, 0x643a18);
            FieldPage.wrap(font, label("pick"), 7, 122, 152, 3, 0xffedb5);
        } finally {
            GL11.glPopAttrib();
        }
    }

    private final class Harvest extends CachedRecipe {

        final WildPlant plant;
        final PositionedStack seed, product;

        Harvest(WildPlant plant) {
            this.plant = plant;
            seed = new PositionedStack(new ItemStack(plant.seed), 8, 29, false);
            product = new PositionedStack(new ItemStack(plant.product, plant.productCount), 143, 29, false);
        }

        @Override
        public PositionedStack getIngredient() {
            return seed;
        }

        @Override
        public PositionedStack getResult() {
            return product;
        }
    }
}
