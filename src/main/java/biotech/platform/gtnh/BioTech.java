package biotech.platform.gtnh;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import biotech.Tags;
import biotech.content.gtnh.ConstructionRecipe;
import biotech.content.gtnh.FlytrapBalance;
import biotech.content.gtnh.FlytrapRecipes;
import biotech.content.gtnh.PlatinumRecipe;
import biotech.content.gtnh.archipelago.PearlRecipes;
import biotech.content.gtnh.ark.ArkRecipes;
import biotech.content.gtnh.platinum.PlatinumRecipes;
import biotech.content.gtnh.swarm.SwarmRecipes;
import biotech.content.plan.StudyPlan;
import biotech.integrations.cropsnh.Platina;
import biotech.integrations.cropsnh.SilverthreadCard;
import biotech.integrations.nei.client.NEIBioTechConfig;
import biotech.integrations.structurepreview.FlytrapPreview;
import biotech.platform.gtnh.archipelago.SkyMedusa;
import biotech.platform.gtnh.bamboo.BambooStation;
import biotech.platform.gtnh.bill.BillCommand;
import biotech.platform.gtnh.client.FieldLabelOverlay;
import biotech.platform.gtnh.client.MakeTooltips;
import biotech.platform.gtnh.client.SpecialTooltip;
import biotech.platform.gtnh.client.layout.LayoutSession;
import biotech.platform.gtnh.construction.SiteBlock;
import biotech.platform.gtnh.construction.SitePorts;
import biotech.platform.gtnh.construction.SiteProjectionPacket;
import biotech.platform.gtnh.construction.SiteTile;
import biotech.platform.gtnh.corridor.CorridorStation;
import biotech.platform.gtnh.farm.Ambervine;
import biotech.platform.gtnh.farm.LanternMoss;
import biotech.platform.gtnh.farm.SaltReed;
import biotech.platform.gtnh.farm.Silverthread;
import biotech.platform.gtnh.lotus.LotusStation;
import biotech.platform.gtnh.lunar.LunarStation;
import biotech.platform.gtnh.machine.ShiftManager;
import biotech.platform.gtnh.machine.WatchCommand;
import biotech.platform.gtnh.planet.HomeStation;
import biotech.platform.gtnh.resonance.ResonanceModule;
import biotech.platform.gtnh.story.StoryService;
import biotech.platform.gtnh.street.CargoStation;
import biotech.platform.gtnh.street.WindowDesk;
import biotech.platform.gtnh.study.StudyCommand;
import biotech.platform.gtnh.swarm.SwarmLine;
import biotech.platform.gtnh.tidal.TidalModule;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLLoadCompleteEvent;
import cpw.mods.fml.common.event.FMLPostInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartedEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;
import cpw.mods.fml.common.event.FMLServerStoppedEvent;
import cpw.mods.fml.common.registry.GameRegistry;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

@Mod(
    modid = BioTech.ID,
    version = Tags.VERSION,
    name = "BioTech",
    acceptedMinecraftVersions = "[1.7.10]",
    dependencies = "required-after:gregtech;required-after:gtnhlib@[0.11.60,);required-after:modularui2;after:cropsnh")
public final class BioTech {

    public static final String ID = "biotech";
    static final Logger LOG = LogManager.getLogger(ID);
    private static final String FRAME = "flytrap_frame";
    static Block frame, glass, stem, controller, terminal, nursery;
    static FlytrapBalance balance;
    static PlatinumRecipe recipe;
    static ItemStack leaf;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        balance = new FlytrapBalance(event.getSuggestedConfigurationFile());
        MinecraftForge.EVENT_BUS.register(new FlytrapEvents());
        HarvestEvents harvest = new HarvestEvents();
        MinecraftForge.EVENT_BUS.register(harvest);
        FMLCommonHandler.instance()
            .bus()
            .register(harvest);
        Works.register(event.getSide());
        Silverthread.register();
        Ambervine.register();
        if (event.getSide()
            .isClient()) registerVines();
        LanternMoss.register();
        SaltReed.register();
        TidalModule.register();
        SwarmLine.register();
        ShiftManager.register();
        CargoStation.register();
        WindowDesk.register();
        LunarStation.register();
        HomeStation.register();
        ArkRecipes.register();
        PearlRecipes.register();
        StoryService.register(event.getModConfigurationDirectory());
        frame = register(FRAME, new Block(Material.iron) {});
        glass = register("flytrap_glass", new FlytrapGlass());
        stem = register("flytrap_stem", new Block(Material.iron) {});
        controller = register("platinum_flytrap", new FlytrapBlock());
        GameRegistry.registerTileEntity(FlytrapTile.class, ID + ":platinum_flytrap");
        if (event.getSide()
            .isClient() && Loader.isModLoaded("blockrenderer6343")) registerPreview();
        terminal = register("construction_terminal", new SiteBlock(false));
        nursery = register("industrial_nursery", new SiteBlock(true));
        GameRegistry.registerTileEntity(SiteTile.class, ID + ":construction_terminal");
        SitePorts.register();
        SiteProjectionPacket.register(event.getSide());
        ResonanceModule.register();
        CorridorStation.register();
        BambooStation.register();
        LotusStation.register();
        SkyMedusa.register();
        if (event.getSide()
            .isClient() && Loader.isModLoaded("NotEnoughItems")) registerRoutes();
        LOG.info("Registered {}:{} on {}", ID, FRAME, event.getSide());
    }

    @SideOnly(Side.CLIENT)
    private static void registerVines() {
        biotech.platform.gtnh.client.VineRenderer.register();
    }

    private static Block register(String key, Block block) {
        block.setBlockName(ID + "." + key)
            .setBlockTextureName(ID + ":" + key)
            .setHardness(4.0F)
            .setResistance(10.0F)
            .setCreativeTab(CreativeTabs.tabBlock);
        block.setHarvestLevel("pickaxe", 1);
        GameRegistry.registerBlock(block, key);
        return block;
    }

    @Mod.EventHandler
    public void postInit(FMLPostInitializationEvent event) {
        Works.recipes();
        Silverthread.recipes();
        Ambervine.recipes();
        LanternMoss.recipes();
        SaltReed.recipes();
        if (Loader.isModLoaded("cropsnh")) SilverthreadCard.install();
        TidalModule.recipes();
        PlatinumRecipes.register();
        SwarmRecipes.register();
        LunarStation.recipes();
        ArkRecipes.recipes(Works::stack);
        PearlRecipes.recipes();
        FlytrapRecipes.register(frame, glass, stem, controller);
        ConstructionRecipe.terminal(frame, terminal)
            .assemble();
        ConstructionRecipe.nursery(terminal, nursery)
            .assemble();
        ResonanceModule.recipes();
        CorridorStation.recipes();
        BambooStation.recipes();
        LotusStation.recipes();
    }

    @Mod.EventHandler
    public void complete(FMLLoadCompleteEvent event) {
        if (event.getSide()
            .isClient()) addTooltips();
    }

    @SideOnly(Side.CLIENT)
    private static void registerRoutes() {
        NEIBioTechConfig.install(balance.rules, new ItemStack(controller));
    }

    @SideOnly(Side.CLIENT)
    private static void registerPreview() {
        FlytrapPreview.register(controller, frame, glass, stem);
    }

    @SideOnly(Side.CLIENT)
    private static void addTooltips() {
        SpecialTooltip.configure(balance.rules);
        MakeIndex products = MakeIndex.read();
        MinecraftForge.EVENT_BUS.register(new MakeTooltips(products));
        MinecraftForge.EVENT_BUS.register(new FieldLabelOverlay(products, Works.catalog()));
        LayoutSession.register();
    }

    @Mod.EventHandler
    public void starting(FMLServerStartingEvent event) {
        if (StudyPlan.available()) event.registerServerCommand(new StudyCommand());
        else LOG.info("BioTech optional structure library absent. Inspection command disabled.");
        event.registerServerCommand(StoryService.start());
        event.registerServerCommand(new WatchCommand());
        event.registerServerCommand(new BillCommand());
    }

    @Mod.EventHandler
    public void stopped(FMLServerStoppedEvent event) {
        CargoStation.stop();
        WindowDesk.stop();
        ShiftManager.stop();
        StoryService.stop();
        SiteTile.stopped();
    }

    @Mod.EventHandler
    public void started(FMLServerStartedEvent event) {
        if (GameRegistry.findBlock(ID, FRAME) != frame || GameRegistry.findBlock(ID, "flytrap_glass") != glass
            || GameRegistry.findBlock(ID, "flytrap_stem") != stem
            || GameRegistry.findBlock(ID, "platinum_flytrap") != controller
            || GameRegistry.findBlock(ID, "construction_terminal") != terminal
            || GameRegistry.findBlock(ID, "industrial_nursery") != nursery) {
            throw new IllegalStateException("BioTech block registry mismatch");
        }
        LOG.info("BioTech server ready: {}:{} verified", ID, FRAME);
        LOG.info("Flytrap controller, stem and glass verified");
        Works.verify();
        String mismatch = PlatinumRecipes.verify();
        if (mismatch != null) LOG.warn("Platinum route unavailable: {}", mismatch);
        else LOG.info("Platinum routes verified: IV garden and LuV circulation");
        String pearlError = PearlRecipes.verify();
        if (pearlError != null) LOG.warn("Paired sail packing unavailable: {}", pearlError);
        else LOG.info("Twin Pearls verified: both UV sail halves and station");
        String swarmError = SwarmRecipes.verify();
        if (swarmError != null) LOG.warn("Swarm dispatch unavailable: {}", swarmError);
        else LOG.info("Swarm dispatch verified: ZPM reservation and UV handoff");
        recipe = PlatinumRecipe.discover();
        leaf = Platina.findLeaf();
        if (recipe.error != null) {
            LOG.error("Flytrap disabled: {}", recipe.error);
        } else {
            LOG.info(
                "Sifter verified: {} -> {}, up to {} per unit, {} ticks, {} EU/t",
                describe(recipe.input),
                describe(recipe.output),
                recipe.maximumPerUnit,
                recipe.ticks,
                recipe.power);
        }
        LOG.info("Platina leaf: {}", leaf == null ? "unavailable, ordinary batches only" : describe(leaf));
    }

    private static String describe(ItemStack stack) {
        return Item.itemRegistry.getNameForObject(stack.getItem()) + "@" + stack.getItemDamage();
    }
}
