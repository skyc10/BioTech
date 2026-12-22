package biotech.platform.gtnh.canopy;

import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings.GameType;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.util.ForgeDirection;

import org.apache.logging.log4j.LogManager;

import biotech.content.plan.CanopyPlan;
import biotech.content.plan.Era;
import biotech.content.plan.GardenPlan;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.construction.SitePorts;
import biotech.platform.gtnh.machine.AttendedJob;
import biotech.platform.gtnh.machine.AttendedJob.Step;
import biotech.platform.gtnh.machine.HatchAccess;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;

/** One server interaction, one loaded chunk. The two tools never share an inventory or own stored power. */
public final class CanopyStation {

    private static boolean busy;
    final WorldServer world;
    final int x, y, z;
    final EntityPlayerMP owner;
    final Chunk chunk;
    private final String name;
    private final UUID team;
    private final FlytrapLedger ledger;
    private final long tick;

    private CanopyStation(String name, WorldServer world, int x, int y, int z, EntityPlayerMP owner, UUID team,
        FlytrapLedger ledger) {
        this.name = name;
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.owner = owner;
        this.team = team;
        this.ledger = ledger;
        tick = world.getTotalWorldTime();
        chunk = loaded();
    }

    public static boolean activate(String name, World world, int x, int y, int z, EntityPlayer player, UUID team,
        FlytrapLedger ledger) {
        boolean solar = CanopyPlan.ARRAY.equals(name);
        if (!solar && !CanopyPlan.TREE.equals(name)) return false;
        if (busy || !InteractionAccess.online(world, player)) return true;
        busy = true;
        try {
            CanopyStation station = new CanopyStation(
                name,
                (WorldServer) world,
                x,
                y,
                z,
                (EntityPlayerMP) player,
                team,
                ledger);
            ChatComponentTranslation response;
            try {
                if (!station.authorized()) response = message("denied");
                else if (!station.unlocked()) response = message("unlock");
                else response = solar ? Sunlight.charge(station, null)
                    .chat() : CanopyStock.deposit(station);
            } catch (RuntimeException failure) {
                LogManager.getLogger("biotech")
                    .error("Canopy operation stopped at {},{},{}", x, y, z, failure);
                response = message("review");
            }
            player.addChatMessage(response);
            return true;
        } finally {
            busy = false;
        }
    }

    /** Inspect the real array while the operator still holds the shift control. The tree always needs a sample. */
    public static AttendedJob prepare(String name, WorldServer world, int x, int y, int z, EntityPlayerMP owner,
        UUID team, FlytrapLedger ledger) {
        if (!CanopyPlan.ARRAY.equals(name) || busy || !InteractionAccess.online(world, owner)) return null;
        busy = true;
        try {
            CanopyStation start = new CanopyStation(name, world, x, y, z, owner, team, ledger);
            if (!start.current()) return null;
            Sunlight.Link link = Sunlight.inspect(start);
            return link == null ? null : () -> start.pulse(link);
        } catch (RuntimeException failure) {
            LogManager.getLogger("biotech")
                .error("Could not inspect array at {},{},{}", x, y, z, failure);
            return null;
        } finally {
            busy = false;
        }
    }

    private Step pulse(Sunlight.Link link) {
        if (busy || !InteractionAccess.online(world, owner)) return Step.STOP;
        busy = true;
        try {
            // Take a fresh tick snapshot without transferring the authorization to a replacement chunk or hatch.
            CanopyStation site = new CanopyStation(name, world, x, y, z, owner, team, ledger);
            if (site.chunk != chunk || !site.current()) return Step.STOP;
            return Sunlight.charge(site, link).step;
        } catch (RuntimeException failure) {
            LogManager.getLogger("biotech")
                .error("Stopped array shift at {},{},{}", x, y, z, failure);
            return Step.STOP;
        } finally {
            busy = false;
        }
    }

    static ChatComponentTranslation message(String key, Object... args) {
        return new ChatComponentTranslation("biotech.canopy." + key, args);
    }

    private boolean unlocked() {
        return GardenPlan.unlocked(ledger.evidence(team, Era.HV.goal));
    }

    private boolean authorized() {
        if (owner.inventory == null || owner.inventory.mainInventory == null || owner.inventoryContainer == null)
            return false;
        int slot = owner.inventory.currentItem;
        return InteractionAccess.online(world, owner) && !owner.isSneaking()
            && owner.theItemInWorldManager.getGameType() == GameType.SURVIVAL
            && !owner.capabilities.isCreativeMode
            && owner.openContainer == owner.inventoryContainer
            && owner.inventory.getItemStack() == null
            && slot >= 0
            && slot < 9
            && owner.inventory.mainInventory.length >= 36
            && owner.inventory.mainInventory[slot] == owner.getHeldItem()
            && team != null
            && team.equals(FlytrapTile.teamOf(owner))
            && ledger != null
            && ledger.available()
            && ledger == FlytrapLedger.get(world)
            && team.equals(ledger.resolve(team))
            && part(0, 0, 0, name);
    }

    boolean current() {
        return authorized() && unlocked() && world.getTotalWorldTime() == tick;
    }

    boolean harvested(String species) {
        return ledger.harvested(team, species);
    }

    private Chunk loaded() {
        long key = ChunkCoordIntPair.chunkXZ2Int(x >> 4, z >> 4);
        return (Chunk) world.theChunkProviderServer.loadedChunkHashMap.getValueByKey(key);
    }

    private boolean accessible(int wx, int wy, int wz) {
        double reach = Math.min(8, owner.theItemInWorldManager.getBlockReachDistance());
        return chunk != null && chunk == loaded()
            && chunk.isChunkLoaded
            && chunk.worldObj == world
            && (wx >> 4) == chunk.xPosition
            && (wz >> 4) == chunk.zPosition
            && wy >= 0
            && wy < world.getActualHeight()
            && reach > 0
            && owner.getDistanceSq(wx + 0.5, wy + 0.5, wz + 0.5) <= reach * reach
            && InteractionAccess.editable(world, owner, wx, wy, wz);
    }

    boolean part(int dx, int dy, int dz, String key) {
        int wx = x + dx, wy = y + dy, wz = z + dz;
        ItemStack item = Works.stack("biotech:" + key);
        return item != null && accessible(wx, wy, wz)
            && !SitePorts.locked(world, wx, wy, wz)
            && chunk.getBlock(wx & 15, wy, wz & 15) == Block.getBlockFromItem(item.getItem())
            && chunk.getBlockMetadata(wx & 15, wy, wz & 15) == item.getItemDamage()
            && !chunk.chunkTileEntityMap.containsKey(new ChunkPosition(wx & 15, wy, wz & 15));
    }

    /** Test the pre-existing owner before any GT operation. Never create or bind a missing tile during inspection. */
    <T extends MTEHatch> T port(int dx, ForgeDirection front, Class<T> type) {
        int wx = x + dx;
        if (!accessible(wx, y, z) || chunk.getBlock(wx & 15, y, z & 15) != GregTechAPI.sBlockMachines) return null;
        TileEntity tile = chunk.chunkTileEntityMap.get(new ChunkPosition(wx & 15, y, z & 15));
        if (!(tile instanceof BaseMetaTileEntity) || tile.isInvalid()
            || tile.getWorldObj() != world
            || tile.xCoord != wx
            || tile.yCoord != y
            || tile.zCoord != z) return null;
        BaseMetaTileEntity base = (BaseMetaTileEntity) tile;
        if (!HatchAccess.available(base) || base.getTimer() <= 1
            || base.privateAccess()
            || !owner.getUniqueID()
                .equals(base.getOwnerUuid())
            || base.getFrontFacing() != front
            || base.getMetaTileEntity() == null
            || base.getMetaTileEntity()
                .getClass() != type)
            return null;
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) if (base.hasCoverAtSide(side)) return null;
        T port = type.cast(base.getMetaTileEntity());
        return port.getBaseMetaTileEntity() == base && port.isValid()
            && port.isAccessAllowed(owner)
            && port.getMachineCraftingIcon() == null
            && port.getTileEntityBaseType() == chunk.getBlockMetadata(wx & 15, y, z & 15) ? port : null;
    }
}
