package biotech.platform.gtnh.lunar;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings.GameType;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.util.ForgeDirection;

import biotech.content.gtnh.lunar.LunarCatalog;
import biotech.content.gtnh.lunar.LunarCatalog.Sample;
import biotech.content.gtnh.lunar.LunarProgram;
import biotech.content.plan.Era;
import biotech.core.batch.WorkOrder;
import biotech.core.campaign.Progression.Proof;
import biotech.core.structure.FlytrapShape;
import biotech.integrations.cropsnh.Platina;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.machine.FlytrapStructure;
import biotech.platform.gtnh.machine.HatchAccess;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.platform.gtnh.persistence.ProjectWorld;
import biotech.platform.gtnh.planet.PlanetData;
import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;

/** Two existing Works variants. Each physical exchange is synchronous and never loads the Moon from home. */
public final class LunarStation {

    public static final class Result {

        public final Era milestone;
        public final UUID receipt;

        private Result(Era milestone, UUID receipt) {
            this.milestone = milestone;
            this.receipt = receipt;
        }
    }

    /** Opaque outside this class. Only the inspection obtained from the adjacent live controller is used. */
    public static final class Inspection {

        private final FlytrapTile tile;
        private final UUID plate, host;
        private final FlytrapStructure ports;

        public Inspection(FlytrapTile tile, UUID plate, UUID host, FlytrapStructure ports) {
            this.tile = tile;
            this.plate = plate;
            this.host = host;
            this.ports = ports;
        }
    }

    private static final Result NONE = new Result(null, null);
    private static final Map<EntityPlayerMP, LunarOffer> OFFERS = new WeakHashMap<>();
    // Both ground stations and the original array share one server-thread exchange guard.
    static boolean active;
    private final World world;
    private final int x, y, z;
    private final EntityPlayerMP player;
    private final UUID team;
    private final FlytrapLedger ledger;
    private final LunarPack pack;
    private Era machine;
    private UUID projectOwner;
    private IGregTechTileEntity hatch;

    private LunarStation(World world, int x, int y, int z, EntityPlayerMP player, UUID team, FlytrapLedger ledger) {
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.player = player;
        this.team = team;
        this.ledger = ledger;
        pack = new LunarPack(player.inventory.mainInventory, player.inventory.currentItem);
    }

    public static void register() {
        LunarCatalog.register();
    }

    public static void recipes() {
        LunarCatalog.recipes(Works::stack);
    }

    public static boolean ordinary(ItemStack stack, UUID team) {
        return Sample.LOCAL.matches(stack, team);
    }

    /**
     * Called after the real host advanced its plate and settled the order. The optional receipt is separate from
     * the EV branch, which must keep its original new-machine narrative. The reader gates this receipt on UEV.
     */
    public static boolean moonWork(World world, FlytrapLedger ledger, UUID team, UUID plate, UUID host, String location,
        WorkOrder order) {
        if (plate == null || host == null
            || team == null
            || order == null
            || order.stage() != WorkOrder.Stage.DELIVERED
            || !order.plan.hasOrgan
            || order.plan.units <= 0
            || !live(world)
            || world.provider.dimensionId != LunarProgram.MOON_DIMENSION
            || !LunarProgram.PROVIDER.equals(
                world.provider.getClass()
                    .getName())
            || location == null
            || !location.startsWith(LunarProgram.MOON_DIMENSION + "@")
            || ledger == null
            || ledger != FlytrapLedger.get(world)
            || !ledger.available()
            || !team.equals(ledger.resolve(team))
            || !ledger.bound(plate, team, host, location)
            || ledger.lastSequence(plate) < 2
            || ledger.units(plate) < 2) return false;
        UUID veteran = ledger.veteran(team);
        if (veteran != null && (!plate.equals(veteran) || !ledger.activeVeteran(team))) return false;
        WorldServer clock = DimensionManager.getWorld(0);
        if (clock == null) return false;
        Proof home = ledger.evidence(team, Era.UHV.aside());
        if (home != null && (!home.receipt.equals(LunarOffer.receipt(plate)) || home.at > clock.getTotalWorldTime()))
            return false;
        UUID receipt = UUID
            .nameUUIDFromBytes(("biotech:moon_work/" + plate + "/" + order.id).getBytes(StandardCharsets.UTF_8));
        return ledger.aside(team, Era.UEV, receipt, clock.getTotalWorldTime());
    }

    private static boolean live(World world) {
        return world instanceof WorldServer && !world.isRemote
            && world.provider != null
            && DimensionManager.getWorld(world.provider.dimensionId) == world;
    }

    private static LunarTrial trial(World world, UUID team, boolean edit) {
        WorldServer clock = DimensionManager.getWorld(0);
        if (clock == null || !live(world)) return null;
        ProjectWorld.Record record = ProjectWorld.project(world, team, edit);
        if (record == null) return null;
        PlanetData data = record.lunar();
        if (!data.available() || !data.archive().team.equals(record.owner())) return null;
        // A newly loaded lunar world may have a different clock. Always compare chronology in overworld ticks.
        return new LunarTrial(data, world.provider.dimensionId, clock.getTotalWorldTime());
    }

    /** Used by the next chapter. Only a paid local delivery in this team's registered dimension counts. */
    public static String homeKey(World world, UUID team) {
        LunarTrial trial = trial(world, team, false);
        return trial != null && trial.delivered() ? LunarProgram.SITE + world.provider.dimensionId : null;
    }

    public static Result use(World world, int x, int y, int z, EntityPlayer player, UUID team, FlytrapLedger ledger) {
        if (active || !live(world) || !(player instanceof EntityPlayerMP)) return NONE;
        active = true;
        try {
            return new LunarStation(world, x, y, z, (EntityPlayerMP) player, team, ledger).run();
        } finally {
            active = false;
        }
    }

    private Result notice(String key) {
        player.addChatMessage(new ChatComponentTranslation("biotech.lunar." + key));
        return NONE;
    }

    private boolean validPlayer() {
        return player.worldObj == world && player.dimension == world.provider.dimensionId
            && player.theItemInWorldManager.theWorld == world
            && player.theItemInWorldManager.thisPlayerMP == player
            && player.theItemInWorldManager.getGameType() == GameType.SURVIVAL
            && player.isEntityAlive()
            && !player.isSneaking()
            && !player.capabilities.isCreativeMode
            && player.capabilities.allowEdit
            && player.inventory.currentItem >= 0
            && player.inventory.currentItem < 9
            && player.inventory.mainInventory.length >= LunarPack.SIZE
            && player.getHeldItem() == player.inventory.mainInventory[player.inventory.currentItem]
            && player.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) <= 64
            && team != null
            && team.equals(FlytrapTile.teamOf(player))
            && ledger != null
            && ledger == FlytrapLedger.get(world)
            && ledger.available()
            && team.equals(ledger.resolve(team))
            && !world.captureBlockSnapshots
            && !world.restoringBlockSnapshots;
    }

    private boolean matches(Era era) {
        ItemStack station = Works.stack(era.machine);
        return station != null && world.getBlock(x, y, z) == Block.getBlockFromItem(station.getItem())
            && world.getBlockMetadata(x, y, z) == station.getItemDamage();
    }

    private boolean editable() {
        return InteractionAccess.editable(world, player, x, y, z)
            && InteractionAccess.editable(world, player, x, y - 1, z);
    }

    private Result run() {
        LunarOffer previous = OFFERS.remove(player);
        if (!validPlayer()) return notice("player");
        if (!editable()) return notice("denied");
        machine = matches(Era.UHV) ? Era.UHV : matches(Era.UEV) ? Era.UEV : null;
        if (machine == null) return notice("denied");
        LunarTrial trial = trial(world, team, true);
        if (trial == null) return notice("offline");
        projectOwner = trial.owner();
        boolean dimension = world.provider.dimensionId == LunarProgram.MOON_DIMENSION;
        boolean provider = LunarProgram.PROVIDER.equals(
            world.provider.getClass()
                .getName());
        if (dimension != provider) return notice("mapping");
        if (dimension) {
            if (machine != Era.UHV) return notice("home");
            if (trial.visited()) return notice("return");
            ItemStack stone = LunarCatalog.moonstone();
            if (stone == null || world.getBlock(x, y - 1, z) != Block.getBlockFromItem(stone.getItem())
                || world.getBlockMetadata(x, y - 1, z) != stone.getItemDamage()) return notice("terrain");
            if (!samples()) return notice("specimen");
            // This is a survey, not a delivery. Both specimens travel back in the player's inventory.
            return notice(trial.visit(player.getUniqueID()) ? "visited" : "offline");
        }
        if (!trial.visited()) return notice("visit");
        if (machine == Era.UHV && !trial.home()) {
            // Ordinary moon rock always takes the original path, even with an outstanding optional offer.
            if (pack.held(LunarCatalog.ore())) return survey(trial, null);
            if (player.getHeldItem() == null && previous != null) return survey(trial, previous);
            if (!samples()) return notice("specimen");
            return notice(trial.study(this::exchange) ? "studied" : "home");
        }
        if (!trial.researched()) return notice("home");
        UUID receipt;
        if (machine == Era.UHV) {
            ItemStack leaf = Platina.findLeaf();
            ItemStack silver = LunarCatalog.silver();
            if (leaf == null || silver == null) return notice("mapping");
            if (!pack.spendHeld(silver) || !pack.spend(leaf) || !pack.water()) return notice("local");
            if (!pack.give(Sample.LOCAL.stack(projectOwner)) || !pack.give(Sample.ESSENCE.stack(projectOwner)))
                return notice("space");
            if (!power()) return notice("uhv");
            receipt = trial.grow(this::exchange);
        } else {
            if (!trial.delivered()) return notice("first");
            if (!pack.showHeld(Sample.LOCAL.stack(projectOwner)) || !pack.spend(Sample.ESSENCE.stack(projectOwner))
                || !pack.water()) return notice("golden");
            if (!pack.give(Sample.REBUILT.stack(projectOwner))) return notice("space");
            if (!power()) return notice("uev");
            receipt = trial.rebuild(hatch.getInputVoltage(), this::exchange);
        }
        if (receipt == null) return notice("offline");
        notice(machine == Era.UHV ? "delivered" : "rebuilt");
        return new Result(machine, receipt);
    }

    private boolean samples() {
        return pack.spendHeld(LunarCatalog.moonstone()) && pack.spend(LunarCatalog.ore());
    }

    private Inspection inspect() {
        FlytrapTile target = null;
        ForgeDirection facing = null;
        for (ForgeDirection front : ForgeDirection.VALID_DIRECTIONS) {
            if (front.offsetY != 0) continue;
            int tx = x - front.offsetX, tz = z - front.offsetZ;
            if (!InteractionAccess.editable(world, player, tx, y, tz)) continue;
            TileEntity tile = world.getTileEntity(tx, y, tz);
            if (!(tile instanceof FlytrapTile) || !((FlytrapTile) tile).canInspect(player, front)) continue;
            if (target != null || !player.canPlayerEdit(tx, y, tz, front.ordinal(), player.getHeldItem())) return null;
            target = (FlytrapTile) tile;
            facing = front;
        }
        if (target == null) return null;
        // The controller can be on our side of a claim boundary while its energy hatch is on the other side.
        // Inspect exactly the rotated footprint that the machine will read, on both preview and confirmation.
        for (FlytrapShape.Cell cell : FlytrapShape.cells(FlytrapShape.Facing.valueOf(facing.name()))) {
            if (!InteractionAccess
                .editable(world, player, target.xCoord + cell.dx, target.yCoord + cell.dy, target.zCoord + cell.dz))
                return null;
        }
        return target.inspectLunar(player, facing);
    }

    private Result survey(LunarTrial trial, LunarOffer previous) {
        WorldServer clock = DimensionManager.getWorld(0);
        if (clock == null || !trial.canStudy()
            || ledger.evidence(team, Era.EV.goal) == null
            || ledger.evidence(team, Era.UEV.aside()) != null) return notice("sifter");
        long now = clock.getTotalWorldTime();
        int slot = previous == null ? player.inventory.currentItem : previous.slot;
        if (!pack.spendAt(slot, LunarCatalog.ore()) || !pack.spend(LunarCatalog.moonstone())) return notice("samples");
        Inspection sifter = inspect();
        if (sifter == null) return notice("sifter");
        UUID receipt = LunarOffer.receipt(sifter.plate);
        if (!ledger.canAside(team, Era.UHV, receipt, now)) return notice("sifter");
        String site = world.provider.dimensionId + "@" + x + "," + y + "," + z;
        if (previous == null) {
            OFFERS.put(player, new LunarOffer(team, sifter.plate, sifter.host, site, slot, now));
            return notice("confirm");
        }
        // The second click already rescanned the entire structure and its history. Do not retain ports between clicks.
        if (!previous.current(team, sifter.plate, sifter.host, site, now) || !trial.study(() -> {
            if (!validExchange() || player.getHeldItem() != null
                || !ledger.canAside(team, Era.UHV, receipt, now)
                || !sifter.ports.drain(LunarProgram.SURVEY_EU)) return false;
            pack.apply();
            player.inventory.markDirty();
            sifter.tile.markDirty();
            return true;
        })) return notice("expired");
        return notice(ledger.aside(team, Era.UHV, receipt, now) ? "screened" : "studied");
    }

    private boolean power() {
        TileEntity tile = world.getTileEntity(x, y - 1, z);
        if (world.getBlock(x, y - 1, z) != GregTechAPI.sBlockMachines || !(tile instanceof IGregTechTileEntity)
            || tile.isInvalid()
            || (hatch != null && hatch != tile)) return false;
        IGregTechTileEntity base = (IGregTechTileEntity) tile;
        if (!HatchAccess.available(base) || !player.getUniqueID()
            .equals(base.getOwnerUuid())) return false;
        IMetaTileEntity meta = base.getMetaTileEntity();
        if (meta == null || meta.getClass() != MTEHatchEnergy.class
            || meta.getBaseMetaTileEntity() != base
            || !((MTEHatchEnergy) meta).isValid()
            || ((MTEHatchEnergy) meta).getMachineCraftingIcon() != null
            || base.getInputVoltage() < machine.voltage
            || base.getInputAmperage() < 1
            || base.getStoredEU() < machine.voltage) return false;
        hatch = base;
        return true;
    }

    private boolean validExchange() {
        return validPlayer() && editable()
            && matches(machine)
            && projectOwner.equals(ledger.projectOwner(team))
            && pack.current(player.inventory.mainInventory, player.inventory.currentItem);
    }

    private boolean exchange() {
        if (!validExchange()) return false;
        if (hatch != null && (!power() || !hatch.decreaseStoredEnergyUnits(machine.voltage, false))) return false;
        pack.apply();
        player.inventory.markDirty();
        if (hatch != null) hatch.markDirty();
        return true;
    }
}
