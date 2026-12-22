package biotech.platform.gtnh;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.Facing;
import net.minecraft.util.IIcon;
import net.minecraft.util.StatCollector;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;

import biotech.content.gtnh.ProjectRecipes;
import biotech.content.gtnh.RecordsRecipes;
import biotech.content.gtnh.archipelago.FreightRecipes;
import biotech.content.gtnh.archipelago.MedusaRecipes;
import biotech.content.gtnh.archipelago.ReefRecipes;
import biotech.content.gtnh.archipelago.RefitRecipes;
import biotech.content.gtnh.bridge.GraftBeamRecipe;
import biotech.content.gtnh.canopy.CanopyRecipes;
import biotech.content.gtnh.construction.NestingDeskRecipe;
import biotech.content.gtnh.corridor.CorridorLinkRecipes;
import biotech.content.gtnh.corridor.MoltingWallRecipe;
import biotech.content.gtnh.corridor.RingWindowRecipe;
import biotech.content.gtnh.corridor.SeasonValveRecipe;
import biotech.content.gtnh.corridor.ToolWallRecipe;
import biotech.content.gtnh.fabrication.FabricationRecipes;
import biotech.content.gtnh.foundry.FoundryRecipes;
import biotech.content.gtnh.garden.DigesterRecipes;
import biotech.content.gtnh.garden.HangingGardensRecipe;
import biotech.content.gtnh.lunar.HabitatRecipes;
import biotech.content.gtnh.mendel.MendelBenchRecipe;
import biotech.content.gtnh.minerals.MineralRecipes;
import biotech.content.gtnh.neural.NeuralRecipes;
import biotech.content.gtnh.planet.HomeRecipe;
import biotech.content.gtnh.refinery.RefineryRecipes;
import biotech.content.gtnh.resonance.PulseRecipes;
import biotech.content.gtnh.stellar.StellarRecipes;
import biotech.content.gtnh.street.StreetRecipes;
import biotech.content.gtnh.tidal.TideRecipes;
import biotech.content.gtnh.water.WaterRecipes;
import biotech.content.plan.Era;
import biotech.content.plan.ProjectCatalog;
import biotech.content.plan.ProjectCatalog.Part;
import biotech.content.plan.ProjectCatalog.Style;
import biotech.core.symbiosis.GreenMilestones;
import biotech.integrations.cropsnh.CropEvidence;
import biotech.platform.gtnh.archipelago.ArtisanReef;
import biotech.platform.gtnh.archipelago.FreightStation;
import biotech.platform.gtnh.archipelago.RefitStation;
import biotech.platform.gtnh.archipelago.SkyMedusa;
import biotech.platform.gtnh.archipelago.TwinPearls;
import biotech.platform.gtnh.ark.ArkStation;
import biotech.platform.gtnh.bridge.GraftBeamStation;
import biotech.platform.gtnh.canopy.CanopyStation;
import biotech.platform.gtnh.client.WorkIcons;
import biotech.platform.gtnh.construction.NestingDesk;
import biotech.platform.gtnh.corridor.CorridorLink;
import biotech.platform.gtnh.corridor.RingWindow;
import biotech.platform.gtnh.district.WindowJournal;
import biotech.platform.gtnh.district.WindowLine;
import biotech.platform.gtnh.fabrication.FabricationStation;
import biotech.platform.gtnh.farm.DigesterStation;
import biotech.platform.gtnh.farm.EdenStation;
import biotech.platform.gtnh.farm.HangingGardens;
import biotech.platform.gtnh.farm.MendelStation;
import biotech.platform.gtnh.farm.Nursery;
import biotech.platform.gtnh.farm.NurseryNaming;
import biotech.platform.gtnh.farm.NurseryView;
import biotech.platform.gtnh.farm.SeedReport;
import biotech.platform.gtnh.farm.SolarField;
import biotech.platform.gtnh.flowerbed.FlowerRackStation;
import biotech.platform.gtnh.foundry.FoundryStation;
import biotech.platform.gtnh.gallery.GalleryStation;
import biotech.platform.gtnh.lunar.HabitatStation;
import biotech.platform.gtnh.lunar.LunarStation;
import biotech.platform.gtnh.machine.ShiftManager;
import biotech.platform.gtnh.minerals.MineralStation;
import biotech.platform.gtnh.neural.NeuralStation;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.platform.gtnh.planet.HomeStation;
import biotech.platform.gtnh.planter.SproutPot;
import biotech.platform.gtnh.platinum.MineralGills;
import biotech.platform.gtnh.platinum.PlatinumGarden;
import biotech.platform.gtnh.refinery.RefineryStation;
import biotech.platform.gtnh.resonance.PulseStation;
import biotech.platform.gtnh.stellar.StellarStation;
import biotech.platform.gtnh.story.StoryService;
import biotech.platform.gtnh.street.CargoStation;
import biotech.platform.gtnh.street.SplitStation;
import biotech.platform.gtnh.street.StreetMark;
import biotech.platform.gtnh.street.WindowDesk;
import biotech.platform.gtnh.swarm.SwarmLine;
import biotech.platform.gtnh.tidal.TideStation;
import biotech.platform.gtnh.water.WaterStation;
import cpw.mods.fml.common.registry.GameRegistry;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Metadata blocks with no tile entities. A model's ports never masquerade as working GT hatches. */
public final class Works extends Block {

    private static final ProjectCatalog CATALOG = ProjectCatalog.load();
    private static final Map<String, Works> BLOCKS = new LinkedHashMap<>();
    private final Map<Integer, Part> variants;
    private final boolean station;

    /** Read-only mapping shared by registered blocks, manufacturing views and client-side lookups. */
    public static ProjectCatalog catalog() {
        return CATALOG;
    }

    private Works(Map<Integer, Part> variants, Part first, CreativeTabs tab) {
        super(first.style == Style.GLASS ? Material.glass : Material.iron);
        this.variants = variants;
        station = first.style == Style.CONSOLE;
        setBlockName("biotech." + first.name);
        setBlockTextureName(first.texture());
        setCreativeTab(tab);
        setStepSound(isOpaqueCube() ? soundTypeMetal : soundTypeGlass);
        setHardness(station ? 3F : 1.5F);
        setResistance(6F);
        setHarvestLevel("pickaxe", 0);
        if (first.style == Style.LAMP) setLightLevel(0.8F);
    }

    static void register(Side side) {
        CreativeTabs materials = tab("architecture", "bio_frame");
        CreativeTabs projects = tab("stations", "station_seed");
        for (String key : CATALOG.banks()) {
            Map<Integer, Part> variants = CATALOG.variants(key);
            Part first = variants.values()
                .iterator()
                .next();
            Works block = new Works(variants, first, first.style == Style.CONSOLE ? projects : materials);
            GameRegistry.registerBlock(block, VariantItem.class, key);
            BLOCKS.put(key, block);
        }
        if (side.isClient()) registerIcons();
    }

    @SideOnly(Side.CLIENT)
    private static void registerIcons() {
        MinecraftForge.EVENT_BUS.register(new WorkIcons(CATALOG));
    }

    private static CreativeTabs tab(String key, String bank) {
        return new CreativeTabs("biotech." + key) {

            @Override
            @SideOnly(Side.CLIENT)
            public Item getTabIconItem() {
                return Item.getItemFromBlock(BLOCKS.get(bank));
            }
        };
    }

    public static ItemStack stack(String id) {
        Part part = CATALOG.part(id);
        if (part == null || !BLOCKS.containsKey(part.bank)) return null;
        return new ItemStack(BLOCKS.get(part.bank), 1, part.meta);
    }

    /** Look up the usable device for players. Keep stack() exact for saved palette variants and study cards. */
    public static ItemStack device(String name) {
        Part part = CATALOG.part(BioTech.ID + ":" + name);
        if (part != null && !part.marker()) return stack(part.id);
        return GameRegistry.findItemStack(BioTech.ID, part == null ? name : part.device(), 1);
    }

    public static ItemStack device(ItemStack sample) {
        if (sample == null || !(sample.getItem() instanceof VariantItem)) return sample;
        Part part = ((VariantItem) sample.getItem()).block.variants.get(sample.getItemDamage());
        return part != null && part.marker() ? device(part.name) : sample;
    }

    static void recipes() {
        ProjectRecipes.register(CATALOG, Works::stack);
        RecordsRecipes.register(Works::stack);
        RingWindowRecipe.register(Works::stack);
        MendelBenchRecipe.register(Works::stack);
        HangingGardensRecipe.register(Works::stack);
        DigesterRecipes.register(Works::stack);
        NestingDeskRecipe.register(Works::stack);
        CorridorLinkRecipes.register(Works::stack);
        SeasonValveRecipe.register(Works::stack);
        ToolWallRecipe.register(Works::stack);
        GraftBeamRecipe.register(Works::stack);
        MoltingWallRecipe.register(Works::stack);
        MedusaRecipes.register(Works::stack);
        ReefRecipes.register(Works::stack);
        RefitRecipes.register(Works::stack);
        CanopyRecipes.register(Works::stack);
        RefineryRecipes.register(Works::stack);
        MineralRecipes.register(Works::stack);
        TideRecipes.register(Works::stack);
        PulseRecipes.register(Works::stack);
        FreightRecipes.register(Works::stack);
        HabitatRecipes.register(Works::stack);
        StellarRecipes.register(Works::stack);
        NeuralRecipes.register(Works::stack);
        FabricationRecipes.register(Works::stack);
        FoundryRecipes.register(Works::stack);
        StreetRecipes.register(Works::stack);
        WaterRecipes.register(Works::stack);
        HomeRecipe.register(Works::stack);
    }

    static void verify() {
        int consoles = 0;
        for (Part part : CATALOG.parts()) {
            Works block = BLOCKS.get(part.bank);
            ItemStack item = stack(part.id);
            if (block == null || GameRegistry.findBlock(BioTech.ID, part.bank) != block
                || item == null
                || item.getItem() != GameRegistry.findItem(BioTech.ID, part.bank)
                || item.getItem()
                    .getMetadata(item.getItemDamage()) != part.meta
                || !item.getUnlocalizedName()
                    .equals("tile.biotech." + part.name)
                || block.damageDropped(part.meta) != part.meta
                || block.hasTileEntity(part.meta)) throw new IllegalStateException("Broken project variant " + part.id);
            if (block.station) consoles++;
        }
        BioTech.LOG.info(
            "Project registry verified: {} banks, {} materials, {} consoles",
            BLOCKS.size(),
            CATALOG.parts()
                .size() - consoles,
            consoles);
    }

    @Override
    public boolean isOpaqueCube() {
        // Block's constructor calls this before our fields have been initialized.
        return blockMaterial != Material.glass;
    }

    @Override
    public boolean renderAsNormalBlock() {
        return isOpaqueCube();
    }

    @Override
    @SideOnly(Side.CLIENT)
    public int getRenderBlockPass() {
        return isOpaqueCube() ? 0 : 1;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public boolean shouldSideBeRendered(IBlockAccess world, int x, int y, int z, int side) {
        if (!isOpaqueCube() && world.getBlock(x, y, z) == this && side >= 0 && side < 6) {
            return world.getBlockMetadata(x, y, z) != world.getBlockMetadata(
                x - Facing.offsetsXForSide[side],
                y - Facing.offsetsYForSide[side],
                z - Facing.offsetsZForSide[side]);
        }
        return super.shouldSideBeRendered(world, x, y, z, side);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIcon(int side, int meta) {
        IIcon sprite = WorkIcons.sprite(variants.get(meta), side);
        return sprite == null ? super.getIcon(side, meta) : sprite;
    }

    @Override
    public int damageDropped(int meta) {
        return meta;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void getSubBlocks(Item item, CreativeTabs tab, List<ItemStack> stacks) {
        for (Part part : variants.values()) if (!part.marker()) stacks.add(new ItemStack(item, 1, part.meta));
    }

    @Override
    public void breakBlock(World world, int x, int y, int z, Block old, int meta) {
        if (station) {
            CargoStation.removed(world, x, y, z);
            WindowDesk.removed(world, x, y, z);
            ShiftManager.removed(world, x, y, z);
            PulseStation.removed(world, x, y, z);
            FreightStation.removed(world, x, y, z);
            SwarmLine.removed(world, x, y, z);
        }
        super.breakBlock(world, x, y, z, old, meta);
    }

    @Override
    public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player, int side, float hitX,
        float hitY, float hitZ) {
        if (!station || player.isSneaking()) return false;
        Part part = variants.get(world.getBlockMetadata(x, y, z));
        if (part == null) return false;
        if (world.isRemote) return true;
        if (player.worldObj != world || player.isDead
            || player.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) > 64
            || world.getBlock(x, y, z) != this) return false;
        UUID team = FlytrapTile.teamOf(player);
        FlytrapLedger ledger = FlytrapLedger.get(world);
        if (team == null || !ledger.available()) {
            player.addChatMessage(tr("biotech.project.offline"));
            return true;
        }
        boolean handled = activate(world, x, y, z, player, part, team, ledger);
        // The 1.7.10 placement handler snapshots all slots with updates suppressed after this callback.
        // Flush changes outside the selected slot first, only for a connected player still using their inventory.
        if (player.openContainer == player.inventoryContainer && InteractionAccess.online(world, player)) {
            player.inventoryContainer.detectAndSendChanges();
        }
        return handled;
    }

    private static boolean activate(World world, int x, int y, int z, EntityPlayer player, Part part, UUID team,
        FlytrapLedger ledger) {
        if (part.marker()) {
            player.addChatMessage(tr("biotech.project." + part.name + ".hint"));
            return true;
        }
        if (WorkshopShifts.request(part.name, world, x, y, z, player, team, ledger)) return true;
        if (WindowDesk.activate(part.name, world, x, y, z, player, team, ledger)) return true;
        if (WaterStation.activate(part.name, world, x, y, z, player, team, ledger)) return true;
        if (StreetMark.activate(part.name, world, x, y, z, player, team, ledger)) return true;
        if (SplitStation.activate(part.name, world, x, y, z, player, team, ledger)) return true;
        if (CargoStation.activate(part.name, world, x, y, z, player, team, ledger)) return true;
        if (FlowerRackStation.activate(part.name, world, x, y, z, player, team, ledger)) return true;
        if (GalleryStation.activate(part.name, world, x, y, z, player, team, ledger)) return true;
        if (CanopyStation.activate(part.name, world, x, y, z, player, team, ledger)) return true;
        if (RefineryStation.activate(part.name, world, x, y, z, player, team, ledger)) return true;
        if (MineralStation.activate(part.name, world, x, y, z, player, team, ledger)) return true;
        if (TideStation.activate(part.name, world, x, y, z, player, team, ledger)) return true;
        if (PulseStation.activate(part.name, world, x, y, z, player, team, ledger)) return true;
        if (FreightStation.activate(part.name, world, x, y, z, player, team, ledger)) return true;
        if (HabitatStation.activate(part.name, world, x, y, z, player, team, ledger)) return true;
        if (StellarStation.activate(part.name, world, x, y, z, player, team, ledger)) return true;
        if (NeuralStation.activate(part.name, world, x, y, z, player, team, ledger)) return true;
        if (FabricationStation.activate(part.name, world, x, y, z, player, team, ledger)) return true;
        if (WindowLine.activate(part.name, world, x, y, z, player, team, ledger)) return true;
        if (FoundryStation.activate(part.name, world, x, y, z, player, team, ledger)) return true;
        if (RecordsStation.activate(part.name, player, team, ledger)) return true;
        if (HangingGardens.activate(part.name, world, x, y, z, player, team, ledger)) return true;
        if (DigesterStation.activate(part.name, world, x, y, z, player, team, ledger)) return true;
        if (NestingDesk.activate(part.name, world, x, y, z, player, team, ledger)) return true;
        if (CorridorLink.activate(part.name, world, x, y, z, player, team, ledger)) return true;
        if (GraftBeamStation.activate(part.name, world, x, y, z, player, team, ledger)) return true;
        if (SkyMedusa.activate(part.name, world, x, y, z, player, team, ledger)) return true;
        if (RefitStation.activate(part.name, world, x, y, z, player, team, ledger)) return true;
        if (ArtisanReef.activate(part.name, world, x, y, z, player, team, ledger)) return true;
        if (HomeStation.activate(part.name, world, x, y, z, player, team, ledger)) return true;
        if ("mendel_lab".equals(part.name)) return MendelStation.inspect(world, x, y, z, player, team, ledger);
        if ("solar_field".equals(part.name)) return SolarField.inspect(world, x, y, z, player, team, ledger);
        if ("mineral_gills".equals(part.name)) return MineralGills.inspect(world, x, y, z, player, team, ledger);
        if ("echo_theatre".equals(part.name)) return EchoTheatre.inspect(world, x, y, z, player, team, ledger);
        if ("ring_window".equals(part.name)) {
            return WindowJournal.inspect(world, x, y, z, player, team)
                || RingWindow.inspect(world, x, y, z, player, team);
        }
        if ("seed_atlas".equals(part.name)) {
            if (SeedReport.inspect(world, x, y, z, player, team, ledger)) return true;
            inspectSeed(player, ledger, team, world.getTotalWorldTime());
        } else if ("sprout_pot".equals(part.name)) {
            return SproutPot.interact(world, x, y, z, player, team, ledger);
        } else if ("eve_habitat".equals(part.name)) {
            StoryService.habitat(player);
            return true;
        } else if ("nursery".equals(part.name)) {
            if (player.getHeldItem() != null && player.getHeldItem()
                .getItem() == Items.name_tag) nameLot(player, ledger, team, world.getTotalWorldTime());
            else {
                inspectLots(player);
                player.addChatMessage(tr("biotech.nursery.naming"));
            }
            return true;
        } else if ("metal_garden".equals(part.name) || "platinum_colony".equals(part.name)) {
            boolean colony = "platinum_colony".equals(part.name);
            if (!PlatinumGarden.interact(world, x, y, z, player, colony)) return true;
            ledger.confirmed(team, colony ? Era.LUV : Era.IV, UUID.randomUUID(), world.getTotalWorldTime());
            if (!colony) PlatinumGarden.recordSite(world, player, ledger, team);
        } else if ("swarm_dispatcher".equals(part.name) || "platinum_devourer".equals(part.name)) {
            boolean deliver = "platinum_devourer".equals(part.name);
            UUID receipt = SwarmLine.interact(world, x, y, z, player, deliver);
            if (receipt == null) return true;
            ledger.confirmed(team, deliver ? Era.UV : Era.ZPM, receipt, world.getTotalWorldTime());
        } else if ("twin_pearls".equals(part.name)) {
            return TwinPearls.interact(world, x, y, z, player, team, ledger);
        } else if ("planet_array".equals(part.name) || "golden_realm".equals(part.name)) {
            LunarStation.Result result = LunarStation.use(world, x, y, z, player, team, ledger);
            if (result.milestone == null) return true;
            ledger.confirmed(team, result.milestone, result.receipt, world.getTotalWorldTime());
        } else if (ArkStation.activate(part.name, world, x, y, z, player, team, ledger)) {
            return true;
        } else if ("eden".equals(part.name)) {
            EdenStation.Result result = EdenStation.harvest(world, x, y, z, player, team, ledger);
            if (result.status == EdenStation.Status.DELIVERED) {
                ledger.confirmed(team, Era.HV, result.receipt, world.getTotalWorldTime());
                player.addChatMessage(tr("biotech.eden.delivered", cropName(result.species), result.quantity));
            } else {
                player.addChatMessage(
                    tr(
                        "biotech.eden." + result.status.name()
                            .toLowerCase(Locale.ROOT)));
                return true;
            }
        } else {
            player.addChatMessage(
                tr(
                    "biotech.project.info",
                    part.era == null ? tr("biotech.project.tbd") : part.era.label,
                    tr("biotech.project." + part.name)));
        }
        player.addChatMessage(tr("biotech.project.count", ledger.completed(team), Era.values().length));
        player.addChatMessage(
            tr(
                "biotech.project.green",
                ledger.greenCount(team),
                GreenMilestones.Task.values().length,
                ledger.species(team)));
        return true;
    }

    private static void nameLot(EntityPlayer player, FlytrapLedger ledger, UUID team, long tick) {
        NurseryNaming.Result result = NurseryNaming.examine(player);
        if (result.failure != null) {
            player.addChatMessage(
                tr(
                    "biotech.nursery." + result.failure.name()
                        .toLowerCase(Locale.ROOT)));
        } else if (ledger.firstLot(team) != null) {
            String name = ledger.firstLot(team)
                .nameFor(player.getUniqueID());
            player.addChatMessage(name == null ? tr("biotech.nursery.already") : tr("biotech.nursery.named", name));
        } else if (ledger.group(team, player.getUniqueID(), result.lot, tick)) {
            player.addChatMessage(tr("biotech.nursery.named", result.lot.nameFor(player.getUniqueID())));
        } else player.addChatMessage(tr("biotech.eden.unrecorded"));
    }

    private static void inspectLots(EntityPlayer player) {
        NurseryView view = Nursery.inspect(player.inventory.mainInventory);
        if (view.groups.isEmpty() && view.unscanned == 0) {
            player.addChatMessage(tr("biotech.project.nursery.empty"));
            return;
        }
        int shown = Math.min(5, view.groups.size());
        for (int i = 0; i < shown; i++) {
            NurseryView.Group group = view.groups.get(i);
            player.addChatMessage(
                group.scanned
                    ? tr(
                        "biotech.project.nursery.scanned",
                        cropName(group.species),
                        group.count,
                        group.gr,
                        group.ga,
                        group.re)
                    : tr("biotech.project.nursery.plain", cropName(group.species), group.count));
        }
        if (view.groups.size() > shown)
            player.addChatMessage(tr("biotech.project.nursery.more", view.groups.size() - shown));
        if (view.unscanned > 0) player.addChatMessage(tr("biotech.project.nursery.unscanned", view.unscanned));
        player.addChatMessage(tr("biotech.project.nursery.substrate"));
        player.addChatMessage(tr("biotech.project.nursery.environment"));
    }

    private static void inspectSeed(EntityPlayer player, FlytrapLedger ledger, UUID team, long tick) {
        ItemStack held = player.getHeldItem();
        if (held == null || held.stackSize < 1) {
            player.addChatMessage(tr("biotech.project.atlas"));
            player.addChatMessage(tr("biotech.project.harvest_hint"));
            return;
        }
        ItemStack sample = held.copy();
        sample.stackSize = 1;
        String key = CropEvidence.seed(sample);
        if (key == null) {
            player.addChatMessage(tr("biotech.project.unmapped"));
            return;
        }
        boolean fresh = ledger.registerSeed(team, key, tick);
        player.addChatMessage(tr(fresh ? "biotech.project.recorded" : "biotech.project.known", cropName(key)));
    }

    static ChatComponentTranslation cropName(String key) {
        return tr("biotech.crop." + key.substring(key.indexOf(':') + 1));
    }

    private static ChatComponentTranslation tr(String key, Object... args) {
        return new ChatComponentTranslation(key, args);
    }

    public static final class VariantItem extends ItemBlock {

        private final Works block;

        public VariantItem(Block block) {
            super(block);
            this.block = (Works) block;
            setHasSubtypes(true);
            setMaxDamage(0);
        }

        @Override
        public int getMetadata(int damage) {
            return damage;
        }

        @Override
        public String getUnlocalizedName(ItemStack stack) {
            Part part = block.variants.get(stack.getItemDamage());
            return "tile.biotech." + (part == null ? "unknown_variant" : part.name);
        }

        @Override
        public boolean placeBlockAt(ItemStack stack, EntityPlayer player, World world, int x, int y, int z, int side,
            float hitX, float hitY, float hitZ, int meta) {
            return meta == stack.getItemDamage() && block.variants.containsKey(meta)
                && super.placeBlockAt(stack, player, world, x, y, z, side, hitX, hitY, hitZ, meta);
        }

        @Override
        @SideOnly(Side.CLIENT)
        public IIcon getIconFromDamage(int meta) {
            return block.getIcon(1, meta);
        }

        @Override
        @SideOnly(Side.CLIENT)
        public void addInformation(ItemStack stack, EntityPlayer player, List<String> lines, boolean verbose) {
            Part part = block.variants.get(stack.getItemDamage());
            if (part == null) {
                lines.add(StatCollector.translateToLocal("biotech.project.unknown"));
                return;
            }
            if (!block.station) {
                lines.add(StatCollector.translateToLocal("biotech.project.inert"));
            } else {
                String tier = part.era == null ? StatCollector.translateToLocal("biotech.project.tbd") : part.era.label;
                lines.add(tier + " · " + StatCollector.translateToLocal("biotech.project." + part.name));
                String hint = "biotech.project." + part.name + ".hint";
                if ("seed_atlas".equals(part.name)) hint = "biotech.project.atlas";
                else if ("metal_garden".equals(part.name) || "platinum_colony".equals(part.name))
                    hint = "biotech.project.routing.hint";
                else if ("star_loom".equals(part.name) || "dyson_tree".equals(part.name)
                    || "myriad_brain".equals(part.name)
                    || "life_ark".equals(part.name)
                    || "cosmic_dish".equals(part.name)) hint = "biotech.project.ark.hint";
                else if (ArkStation.supported(part.id)) hint = "biotech.project.berth.hint";
                lines.add(
                    StatCollector
                        .translateToLocal(StatCollector.canTranslate(hint) ? hint : "biotech.project.console"));
                if (WorkshopShifts.stations()
                    .contains(part.name)) lines.add(StatCollector.translateToLocal("biotech.project.watch.hint"));
            }
            if (verbose) lines.add(part.id);
        }
    }
}
