package biotech.integrations.nei.client;

import java.util.Collections;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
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
import biotech.platform.gtnh.client.MakeTooltips;
import codechicken.nei.NEIClientConfig;
import codechicken.nei.api.API;
import codechicken.nei.api.IConfigureNEI;
import codechicken.nei.event.NEIConfigsLoadedEvent;
import codechicken.nei.event.NEIRegisterHandlerInfosEvent;
import codechicken.nei.guihook.GuiContainerManager;
import codechicken.nei.recipe.HandlerInfo;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.EventPriority;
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
        if (block instanceof biotech.platform.gtnh.farm.WildPlant)
            return new ItemStack(((biotech.platform.gtnh.farm.WildPlant) block).seed);
        ItemStack device = directory == null ? null : directory.target(block, meta);
        if (device == null && palette != null) device = palette.target(block, meta);
        GuideBook index = book;
        if (device != null || index == null || block == null) return device;
        Item item = Item.getItemFromBlock(block);
        if (!ownItem(item)) return null;
        ItemStack part = new ItemStack(item, 1, meta);
        return index.isComponent(part) ? part : null;
    }

    private static boolean ownItem(Item item) {
        String key = item == null ? null : Item.itemRegistry.getNameForObject(item);
        return key != null && key.startsWith("biotech:");
    }

    static boolean hasProcesses(ItemStack stack) {
        GuideBook index = book;
        return index != null && index.hasStation(stack) && index.hasProcesses(stack);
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
            new HandlerInfo.Builder(MachineRecipeHandler.class, getName(), "biotech")
                .setDisplayStack(new ItemStack(Blocks.crafting_table))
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
        event.registerHandlerInfo(
            new HandlerInfo.Builder(FieldHandler.class, getName(), "biotech")
                .setDisplayStack(Works.stack("biotech:seed_atlas"))
                .setWidth(RouteHandler.WIDTH)
                .setHeight(FieldHandler.HEIGHT)
                .setMultipleWidgetsAllowed(false)
                .setShowFavoritesButton(false)
                .setShowOverlayButton(false)
                .build());
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public void hint(ItemTooltipEvent event) {
        GuideBook index = book;
        ItemStack stack = event.itemStack;
        if (index == null || stack == null
            || !ownItem(stack.getItem())
            || !NEIClientConfig.isLoaded()
            || !NEIClientConfig.isEnabled()) return;
        boolean material = palette != null && palette.contains(stack);
        boolean device = index.hasStation(stack);
        boolean part = index.isComponent(stack);
        if (!material && !device && !part) return;
        boolean model = device && index.hasAssembly(stack);
        boolean output = device && index.hasProcesses(stack);
        String action = model ? (output ? "both" : "model")
            : output ? "output" : part ? "part" : material ? "palette" : "steps";
        int usage = NEIClientConfig.getKeyBinding("recipe.usage");
        int recipe = NEIClientConfig.getKeyBinding("recipe.recipe");
        String hint = StatCollector.translateToLocal("biotech.nav." + action);
        if (usage > 0 && usage != recipe) {
            hint = shortcut("recipe.usage") + hint;
            if (recipe > 0)
                hint += "   " + shortcut("recipe.recipe") + StatCollector.translateToLocal("biotech.nav.make");
        } else {
            hint = EnumChatFormatting.GRAY + "NEI · " + hint;
        }
        MakeTooltips.append(event.toolTip, Collections.singletonList(hint));
    }

    private static String shortcut(String key) {
        return EnumChatFormatting.AQUA + "[" + NEIClientConfig.getKeyName(key) + "] " + EnumChatFormatting.GRAY;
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
        MachineRecipeHandler recipes = new MachineRecipeHandler(index);
        API.registerRecipeHandler(recipes);
        API.registerUsageHandler(recipes);
        AssemblyHandler assemblies = new AssemblyHandler(index);
        API.registerRecipeHandler(assemblies);
        API.registerUsageHandler(assemblies);
        directory = new PathDevices(catalog);
        PathHandler paths = new PathHandler(directory);
        API.registerRecipeHandler(paths);
        API.registerUsageHandler(paths);
        palette = new PaletteHandler(catalog);
        API.registerUsageHandler(palette);
        FieldHandler field = new FieldHandler();
        API.registerRecipeHandler(field);
        API.registerUsageHandler(field);
    }

    @SubscribeEvent
    public void defaults(NEIConfigsLoadedEvent event) {
        usageOrder(NEIClientConfig.handlerOrdering);
    }

    /** Both world and inventory U use NEI's ascending query sort. Never select a tab by screen index. */
    static void usageOrder(Map<String, Integer> order) {
        if (!order.containsKey(PaletteHandler.class.getName())) order.putIfAbsent(PaletteHandler.ID, -1);
        // NEI checks overlay IDs before class names. If a pack or player has ordered even one of these tabs,
        // keep the entire group on their scale. Carry old overlay preferences to query-specific variants only.
        String routes = "biotech.routes";
        if (order.containsKey(AssemblyHandler.class.getName()) || order.containsKey(AssemblyHandler.ID)
            || order.containsKey(AssemblyHandler.RELATED)
            || order.containsKey(RouteHandler.class.getName())
            || order.containsKey(MachineRecipeHandler.class.getName())
            || order.containsKey(MachineRecipeHandler.ID)
            || order.containsKey(routes)
            || order.containsKey(RouteHandler.STATION)
            || order.containsKey(PathHandler.class.getName())
            || order.containsKey(PathHandler.ID)) {
            if (order.containsKey(AssemblyHandler.ID))
                order.putIfAbsent(AssemblyHandler.RELATED, order.get(AssemblyHandler.ID));
            if (order.containsKey(routes)) order.putIfAbsent(RouteHandler.STATION, order.get(routes));
            return;
        }
        order.put(AssemblyHandler.ID, -4);
        order.put(MachineRecipeHandler.ID, -3);
        order.put(RouteHandler.STATION, -2);
        order.put(PathHandler.ID, -1);
        order.put(AssemblyHandler.RELATED, 0);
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
