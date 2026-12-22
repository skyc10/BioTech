package biotech.integrations.nei.client;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;

import biotech.Tags;
import biotech.content.gtnh.guide.GuideBook;
import biotech.content.plan.ProjectCatalog;
import biotech.core.batch.BatchRules;
import biotech.platform.gtnh.Works;
import codechicken.nei.NEIClientConfig;
import codechicken.nei.api.API;
import codechicken.nei.api.IConfigureNEI;
import codechicken.nei.event.NEIConfigsLoadedEvent;
import codechicken.nei.event.NEIRegisterHandlerInfosEvent;
import codechicken.nei.guihook.GuiContainerManager;
import codechicken.nei.recipe.HandlerInfo;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Metadata is requested before NEI discovers plugins. A separate instance receives loadConfig on world entry. */
@SideOnly(Side.CLIENT)
public final class NEIBioTechConfig implements IConfigureNEI {

    private static BatchRules rules;
    private static ItemStack icon;
    private static volatile GuideBook book;
    private static volatile PathDevices directory;
    private static volatile PaletteHandler palette;

    static ItemStack target(Block block, int meta) {
        ItemStack device = directory == null ? null : directory.target(block, meta);
        return device == null && palette != null ? palette.target(block, meta) : device;
    }

    static PathDevices devices() {
        return directory;
    }

    public static void install(BatchRules balance, ItemStack controller) {
        rules = balance;
        icon = controller.copy();
        GuiContainerManager.addInputHandler(new AssemblyKeys());
        FMLCommonHandler.instance()
            .bus()
            .register(new WorldQuery());
        MinecraftForge.EVENT_BUS.register(new NEIBioTechConfig());
    }

    @SubscribeEvent
    public void handlers(NEIRegisterHandlerInfosEvent event) {
        event.registerHandlerInfo(
            new HandlerInfo.Builder(RouteHandler.class, getName(), "biotech").setDisplayStack(icon.copy())
                .setWidth(RouteHandler.WIDTH)
                .setHeight(RouteHandler.HEIGHT)
                .setMultipleWidgetsAllowed(false)
                .setShowFavoritesButton(false)
                .setShowOverlayButton(false)
                .build());
        event.registerHandlerInfo(
            new HandlerInfo.Builder(PathHandler.class, getName(), "biotech").setDisplayStack(new ItemStack(Items.map))
                .setWidth(RouteHandler.WIDTH)
                .setHeight(PathPanel.HEIGHT)
                .setMultipleWidgetsAllowed(false)
                .setShowFavoritesButton(false)
                .setShowOverlayButton(false)
                .build());
        event.registerHandlerInfo(
            new HandlerInfo.Builder(PaletteHandler.class, getName(), "biotech")
                .setDisplayStack(new ItemStack(Blocks.stained_glass, 1, 5))
                .setWidth(RouteHandler.WIDTH)
                .setHeight(PaletteHandler.HEIGHT)
                .setMultipleWidgetsAllowed(false)
                .setShowFavoritesButton(false)
                .setShowOverlayButton(false)
                .build());
        event.registerHandlerInfo(
            new HandlerInfo.Builder(AssemblyHandler.class, getName(), "biotech")
                .setDisplayStack(new ItemStack(Blocks.glass))
                .setWidth(RouteHandler.WIDTH)
                .setHeight(AssemblyPanel.HEIGHT)
                .setMultipleWidgetsAllowed(false)
                .setShowFavoritesButton(false)
                .setShowOverlayButton(false)
                .build());
    }

    @SubscribeEvent
    public void hint(ItemTooltipEvent event) {
        GuideBook index = book;
        boolean material = palette != null && palette.contains(event.itemStack);
        boolean device = index != null && index.hasStation(event.itemStack);
        if (!material && !device || !NEIClientConfig.isLoaded() || !NEIClientConfig.isEnabled()) return;
        int usage = NEIClientConfig.getKeyBinding("recipe.usage");
        int recipe = NEIClientConfig.getKeyBinding("recipe.recipe");
        if (usage > 0 && recipe > 0
            && usage != recipe
            && (material || directory != null && directory.key(event.itemStack) != null)) {
            event.toolTip.add(
                EnumChatFormatting.GREEN + StatCollector.translateToLocalFormatted(
                    material ? "biotech.palette.world" : "biotech.atlas.world",
                    NEIClientConfig.getKeyName("recipe.usage"),
                    NEIClientConfig.getKeyName("recipe.recipe")));
        } else if (device) {
            event.toolTip.add(EnumChatFormatting.GREEN + StatCollector.translateToLocal("biotech.route.nei.station"));
        }
    }

    @Override
    public void loadConfig() {
        ProjectCatalog catalog = Works.catalog();
        for (ProjectCatalog.Part part : catalog.parts()) {
            if (part.marker()) API.hideItem(Works.stack(part.id));
        }
        // BartWorks adds the salt chain in loadComplete. Never cache the incomplete preInit maps.
        GuideBook index = GuideBook.load(rules);
        book = index;
        RouteHandler routes = new RouteHandler(index);
        API.registerRecipeHandler(routes);
        API.registerUsageHandler(routes);
        AssemblyHandler assemblies = new AssemblyHandler(index);
        API.registerRecipeHandler(assemblies);
        API.registerUsageHandler(assemblies);
        directory = new PathDevices(catalog);
        PathHandler paths = new PathHandler(directory);
        API.registerRecipeHandler(paths);
        API.registerUsageHandler(paths);
        palette = new PaletteHandler(catalog);
        API.registerUsageHandler(palette);
    }

    @SubscribeEvent
    public void defaults(NEIConfigsLoadedEvent event) {
        if (!NEIClientConfig.handlerOrdering.containsKey(PaletteHandler.class.getName()))
            NEIClientConfig.handlerOrdering.putIfAbsent(PaletteHandler.ID, -1);
        // Only prefer BioTech's own stations over generic facade tabs. Keep pack and player overrides.
        if (!NEIClientConfig.handlerOrdering.containsKey(RouteHandler.class.getName())
            && !NEIClientConfig.handlerOrdering.containsKey("biotech.routes")) {
            NEIClientConfig.handlerOrdering.putIfAbsent(RouteHandler.STATION, -1);
        }
    }

    @Override
    public String getName() {
        return "BioTech";
    }

    @Override
    public String getVersion() {
        return Tags.VERSION;
    }
}
