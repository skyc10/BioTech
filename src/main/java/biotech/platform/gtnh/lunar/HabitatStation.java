package biotech.platform.gtnh.lunar;

import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings.GameType;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

import org.apache.logging.log4j.LogManager;

import biotech.content.gtnh.EdenCrop;
import biotech.content.gtnh.lunar.LunarCatalog;
import biotech.content.gtnh.lunar.LunarCatalog.Sample;
import biotech.content.gtnh.lunar.LunarProgram;
import biotech.content.plan.Era;
import biotech.content.plan.GardenPlan;
import biotech.content.plan.HabitatPlan;
import biotech.content.plan.IntroCrops;
import biotech.integrations.cropsnh.Platina;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.machine.HatchAccess;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.platform.gtnh.persistence.ProjectWorld;
import cpw.mods.fml.common.eventhandler.Event;
import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;

/** Ground prototypes share the existing project and player inventory. No remote dimensions or passive ticks. */
public final class HabitatStation {

    private final String name;
    private final World world;
    private final int x, y, z, hand;
    private final EntityPlayerMP actor;
    private final UUID team;
    private final FlytrapLedger ledger;
    private final ItemStack[] slots;

    private HabitatStation(String name, World world, int x, int y, int z, EntityPlayerMP actor, UUID team,
        FlytrapLedger ledger) {
        this.name = name;
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.actor = actor;
        this.team = team;
        this.ledger = ledger;
        slots = actor.inventory.mainInventory;
        hand = actor.inventory.currentItem;
    }

    public static boolean activate(String name, World world, int x, int y, int z, EntityPlayer player, UUID team,
        FlytrapLedger ledger) {
        if (!HabitatPlan.CHAMBER.equals(name) && !HabitatPlan.CRADLE.equals(name)
            && !HabitatPlan.CATHEDRAL.equals(name)) return false;
        if (LunarStation.active || !InteractionAccess.online(world, player)) return true;
        LunarStation.active = true;
        try {
            HabitatStation station = new HabitatStation(name, world, x, y, z, (EntityPlayerMP) player, team, ledger);
            if (!station.session()) station.say("denied");
            else if (HabitatPlan.CATHEDRAL.equals(name)) station.sow();
            else station.supply();
        } catch (RuntimeException error) {
            LogManager.getLogger("biotech")
                .error("Habitat station stopped at {},{},{}", x, y, z, error);
            player.addChatMessage(new ChatComponentTranslation("biotech.habitat.review"));
        } finally {
            LunarStation.active = false;
        }
        return true;
    }

    private void say(String key, Object... args) {
        actor.addChatMessage(new ChatComponentTranslation("biotech.habitat." + key, args));
    }

    private boolean session() {
        return InteractionAccess.online(world, actor) && actor.theItemInWorldManager.getGameType() == GameType.SURVIVAL
            && !actor.capabilities.isCreativeMode
            && !actor.isSneaking()
            && actor.openContainer == actor.inventoryContainer
            && actor.inventory.getItemStack() == null
            && hand >= 0
            && hand < 9
            && actor.inventory.mainInventory == slots
            && slots.length >= LunarPack.SIZE
            && actor.inventory.currentItem == hand
            && actor.getHeldItem() == slots[hand]
            && team != null
            && team.equals(FlytrapTile.teamOf(actor))
            && ledger != null
            && ledger.available()
            && ledger == FlytrapLedger.get(world)
            && team.equals(ledger.resolve(team))
            && console("biotech:" + name, z);
    }

    private boolean reachable(int bx, int by, int bz) {
        double reach = Math.min(8, actor.theItemInWorldManager.getBlockReachDistance());
        return by >= 0 && by < world.getActualHeight()
            && reach > 0
            && actor.getDistanceSq(bx + 0.5, by + 0.5, bz + 0.5) <= reach * reach
            && InteractionAccess.editable(world, actor, bx, by, bz);
    }

    private boolean console(String id, int targetZ) {
        ItemStack station = Works.stack(id);
        return station != null && reachable(x, y, targetZ)
            && world.getBlock(x, y, targetZ) == Block.getBlockFromItem(station.getItem())
            && world.getBlockMetadata(x, y, targetZ) == station.getItemDamage()
            && world.getTileEntity(x, y, targetZ) == null;
    }

    private boolean proven(EdenCrop crop) {
        return crop != null && GardenPlan.unlocked(ledger.evidence(team, Era.HV.goal))
            && ledger.registered(team, IntroCrops.byId(crop.species))
            && ledger.harvested(team, crop.species);
    }

    private EdenCrop crop(boolean seed) {
        ItemStack held = slots[hand];
        for (EdenCrop crop : EdenCrop.values()) {
            if (EdenCrop.plain(held, seed ? crop.seed : crop.produce)
                && held.stackSize <= Math.min(64, held.getMaxStackSize())) return crop;
        }
        return null;
    }

    private void supply() {
        ProjectWorld.Record record = ProjectWorld.project(world, team, false);
        if (trial(record) == null) {
            say("home");
            return;
        }
        if (HabitatPlan.CRADLE.equals(name)) {
            EdenCrop crop = crop(false);
            if (!proven(crop)) {
                say("crop");
                return;
            }
            LunarPack pack = new LunarPack(slots, hand);
            if (!pack.spendHeld(new ItemStack(crop.produce)) || !pack.spend(Sample.ESSENCE.stack(record.owner()))
                || !pack.water()
                || !pack.give(new ItemStack(crop.seed), EdenCrop.PLANTS)) {
                say("kit");
                return;
            }
            say(exchange(record, pack, crop) ? "ready" : "power", Era.UHV.voltage);
            return;
        }
        ItemStack silver = LunarCatalog.silver(), leaf = Platina.findLeaf();
        if (silver == null || leaf == null) {
            say("mapping");
            return;
        }
        int done = 0;
        boolean failed = false;
        // Each lot has its own one-tick paid trial. A later shortage never reopens an earlier delivery.
        while (done < HabitatPlan.LIMIT && slots[hand] != null) {
            LunarPack pack = new LunarPack(slots, hand);
            if (!pack.spendHeld(silver) || !pack.spend(leaf)
                || !pack.water()
                || !pack.give(Sample.LOCAL.stack(record.owner()))
                || !pack.give(Sample.ESSENCE.stack(record.owner()))) {
                break;
            }
            LunarTrial trial = trial(record);
            if (trial == null || trial.grow(() -> exchange(record, pack, null)) == null) {
                failed = true;
                break;
            }
            done++;
        }
        if (done > 0) say("supplied", done, done * Era.UHV.voltage);
        if (failed) say("power", Era.UHV.voltage);
        else if (done == 0 || (done < HabitatPlan.LIMIT && slots[hand] != null)) say("stock");
    }

    private LunarTrial trial(ProjectWorld.Record record) {
        WorldServer clock = DimensionManager.getWorld(0);
        if (record == null || clock == null
            || world.provider.dimensionId == LunarProgram.MOON_DIMENSION
            || LunarProgram.PROVIDER.equals(
                world.provider.getClass()
                    .getName())
            || !record.owner()
                .equals(ledger.projectOwner(team))
            || ProjectWorld.project(world, team, false) != record) return null;
        LunarTrial trial = new LunarTrial(record.lunar(), world.provider.dimensionId, clock.getTotalWorldTime());
        return trial.canRepeat(ledger.projectEvidence(team, Era.UHV)) ? trial : null;
    }

    /** Resolve the installed tile without constructing a missing GT machine during preflight. */
    private BaseMetaTileEntity energy() {
        if (!reachable(x, y - 1, z) || world.getBlock(x, y - 1, z) != GregTechAPI.sBlockMachines) return null;
        TileEntity tile = world.getChunkFromBlockCoords(x, z).chunkTileEntityMap
            .get(new ChunkPosition(x & 15, y - 1, z & 15));
        if (!(tile instanceof BaseMetaTileEntity) || tile.isInvalid()
            || tile.getWorldObj() != world
            || tile.xCoord != x
            || tile.yCoord != y - 1
            || tile.zCoord != z) return null;
        BaseMetaTileEntity base = (BaseMetaTileEntity) tile;
        if (!HatchAccess.available(base) || !actor.getUniqueID()
            .equals(base.getOwnerUuid())
            || base.getMetaTileEntity() == null
            || base.getMetaTileEntity()
                .getClass() != MTEHatchEnergy.class)
            return null;
        MTEHatchEnergy hatch = (MTEHatchEnergy) base.getMetaTileEntity();
        return hatch.getBaseMetaTileEntity() == base && hatch.isValid()
            && hatch.isAccessAllowed(actor)
            && hatch.getTileEntityBaseType() == world.getBlockMetadata(x, y - 1, z)
            && hatch.getMachineCraftingIcon() == null
            && base.getInputVoltage() >= Era.UHV.voltage
            && base.getInputAmperage() == 2
            && base.getStoredEU() >= Era.UHV.voltage ? base : null;
    }

    private boolean exchange(ProjectWorld.Record record, LunarPack pack, EdenCrop crop) {
        BaseMetaTileEntity base = energy();
        if (base == null || !session()
            || (crop != null && !proven(crop))
            || base != energy()
            || trial(record) == null
            || ProjectWorld.project(world, team, true) != record
            || !pack.current(actor.inventory.mainInventory, actor.inventory.currentItem)) return false;
        MTEHatchEnergy hatch = (MTEHatchEnergy) base.getMetaTileEntity();
        long before = hatch.getEUVar();
        if (!base.decreaseStoredEnergyUnits(Era.UHV.voltage, false)) return false;
        base.markDirty();
        if (hatch.getEUVar() != before - Era.UHV.voltage) throw new IllegalStateException("Unexpected habitat debit");
        pack.apply();
        actor.inventory.markDirty();
        return true;
    }

    private int window() {
        if (world.provider.dimensionId != 0 || world.provider.hasNoSky || y >= world.getActualHeight() - 1) return 0;
        return HabitatPlan.sowingLimit(
            world.getMoonPhase(),
            world.getWorldTime(),
            !world.isDaytime() && !world.isRaining() && world.canBlockSeeTheSky(x, y + 1, z));
    }

    /** A cathedral is one block south of Eden. All four cells must be an accessible single-species bed. */
    private boolean bed(EdenCrop crop) {
        if (!session() || !proven(crop)
            || crop(true) != crop
            || !console(Era.HV.machine, z + HabitatPlan.BED_NORTH)
            || y <= 0
            || y >= world.getActualHeight() - 1
            || !world.checkChunksExist(x, y - 1, z - 2, x + 3, y + 1, z + 1)) return false;
        for (int i = 0; i < EdenCrop.PLANTS; i++) {
            int bx = x + HabitatPlan.east(i), bz = z + HabitatPlan.south(i);
            if (!reachable(bx, y - 1, bz) || !reachable(bx, y, bz)
                || world.getBlock(bx, y - 1, bz) != Blocks.farmland
                || world.getBlockMetadata(bx, y - 1, bz) == 0
                || world.getBlockLightValue(bx, y + 1, bz) < EdenCrop.LIGHT) return false;
            Block plant = world.getBlock(bx, y, bz);
            if ((plant != Blocks.air && plant != crop.plant) || world.getTileEntity(bx, y, bz) != null) return false;
        }
        return true;
    }

    private void sow() {
        int limit = window();
        if (limit == 0) {
            say("night");
            return;
        }
        EdenCrop crop = crop(true);
        if (crop == null) {
            say("window", limit);
            return;
        }
        if (!bed(crop)) {
            say("bed");
            return;
        }
        int placed = 0;
        for (int i = 0; i < EdenCrop.PLANTS && placed < limit; i++) {
            int bx = x + HabitatPlan.east(i), bz = z + HabitatPlan.south(i);
            if (!bed(crop)) break;
            if (world.getBlock(bx, y, bz) != Blocks.air) continue;
            ItemStack seed = slots[hand];
            int count = seed.stackSize;
            PlayerInteractEvent click = ForgeEventFactory
                .onPlayerInteract(actor, PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK, bx, y - 1, bz, 1, world);
            if (click.isCanceled() || click.useBlock == Event.Result.DENY
                || click.useItem == Event.Result.DENY
                || !bed(crop)
                || window() != limit
                || !world.capturedBlockSnapshots.isEmpty()
                || world.getBlock(bx, y, bz) != Blocks.air
                || slots[hand] != seed
                || seed.stackSize != count) break;
            // Use the real held stack. Forge handles placement callbacks, cancellation and restoring snapshots.
            if (!seed.tryPlaceItemIntoWorld(actor, world, bx, y - 1, bz, 1, 0.5F, 1.0F, 0.5F)) break;
            if (slots[hand] == seed && seed.stackSize == 0) slots[hand] = null;
            actor.inventory.markDirty();
            if (seed.stackSize != count - 1 || !world.blockExists(bx, y, bz) || world.getBlock(bx, y, bz) != crop.plant)
                throw new IllegalStateException("Unexpected seed placement");
            placed++;
            if (slots[hand] != seed) break;
        }
        say("sown", placed, limit);
    }
}
