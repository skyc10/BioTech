package biotech.platform.gtnh;

import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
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

import biotech.core.batch.BatchOutlook;
import biotech.core.structure.FlytrapShape;
import biotech.core.structure.FlytrapShape.Cell;
import biotech.core.structure.FlytrapShape.Facing;
import biotech.core.structure.FlytrapShape.Role;
import biotech.platform.gtnh.construction.SitePorts;
import biotech.platform.gtnh.machine.FlytrapStructure;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;

/** One synchronous observation. The console stores no orders, world references or forecast history. */
public final class EchoTheatre {

    private final WorldServer world;
    private final EntityPlayerMP actor;
    private final int x, y, z;

    private EchoTheatre(WorldServer world, EntityPlayerMP actor, int x, int y, int z) {
        this.world = world;
        this.actor = actor;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public static boolean inspect(World world, int x, int y, int z, EntityPlayer player, UUID team,
        FlytrapLedger ledger) {
        if (!InteractionAccess.online(world, player) || player.isSneaking()) return false;
        EntityPlayerMP actor = (EntityPlayerMP) player;
        InventoryPlayer inventory = actor.inventory;
        if (actor.theItemInWorldManager.getGameType() != GameType.SURVIVAL || actor.capabilities.isCreativeMode
            || actor.openContainer != actor.inventoryContainer
            || inventory.getItemStack() != null
            || inventory.currentItem < 0
            || inventory.currentItem >= 9
            || inventory.mainInventory.length < 36
            || inventory.mainInventory[inventory.currentItem] != null
            || actor.getHeldItem() != null) {
            actor.addChatMessage(new ChatComponentTranslation("biotech.project.echo_theatre.hint"));
            return true;
        }
        EchoTheatre station = new EchoTheatre((WorldServer) world, actor, x, y, z);
        station.report(station.read(team, ledger));
        return true;
    }

    private void report(BatchOutlook result) {
        if (result == null) {
            say("unavailable");
        } else if (result.id == null) {
            say("idle");
        } else {
            String batch = result.id.toString()
                .substring(0, 8);
            if (result.paused) say("paused");
            if (result.pending > 0) {
                say("pending", batch, result.pending);
            } else {
                say("actual", batch, result.progress, result.duration, result.power, result.stored);
                say("off", result.reserveTicks, result.shortfall);
                say("on", result.poweredTicks, result.energyNeeded);
            }
        }
    }

    private void say(String key, Object... args) {
        actor.addChatMessage(new ChatComponentTranslation("biotech.echo." + key, args));
    }

    private BatchOutlook read(UUID team, FlytrapLedger ledger) {
        double reach = Math.min(8, actor.theItemInWorldManager.getBlockReachDistance());
        if (!(reach > 0 && actor.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) <= reach * reach) || team == null
            || !team.equals(FlytrapTile.teamOf(actor))
            || ledger == null
            || !ledger.available()
            || ledger != FlytrapLedger.get(world)
            || !team.equals(ledger.resolve(team))) return null;
        ForgeDirection front = facing();
        if (front == null) return null;
        int kx = x - front.offsetX, kz = z - front.offsetZ;
        TileEntity controller = existing(chunk(kx, y, kz), kx, y, kz);
        if (!(controller instanceof FlytrapTile) || !((FlytrapTile) controller).canInspect(actor, front)) return null;
        FlytrapTile machine = (FlytrapTile) controller;
        BaseMetaTileEntity energy = energyHatch(machine, front);
        if (energy == null || facing() != front
            || !InteractionAccess.online(world, actor)
            || !team.equals(FlytrapTile.teamOf(actor))
            || BioTech.recipe == null
            || BioTech.recipe.error != null) return null;
        FlytrapStructure ports = FlytrapStructure
            .inspect(world, kx, y, kz, front, BioTech.frame, BioTech.glass, BioTech.stem, BioTech.controller);
        Chunk current = chunk(energy.xCoord, energy.yCoord, energy.zCoord);
        if (existing(current, energy.xCoord, energy.yCoord, energy.zCoord) != energy || !ports.live()
            || ports.voltage() < BioTech.recipe.power
            || ports.powerLimit() <= 0
            || !(energy.getMetaTileEntity() instanceof MTEHatchEnergy)) return null;
        // The last GT packet can exceed capacity. Production debits the raw counter beneath the capped display.
        long stored = ((MTEHatchEnergy) energy.getMetaTileEntity()).getEUVar();
        long capacity = energy.getEUCapacity();
        if (stored < 0 || capacity <= 0 || energy.getStoredEU() != Math.min(stored, capacity)) return null;
        return machine.outlook(actor, front, ledger, stored, ports.powerLimit());
    }

    private BaseMetaTileEntity energyHatch(FlytrapTile machine, ForgeDirection front) {
        BaseMetaTileEntity energy = null;
        // Require live, already present tiles before invoking the same structure checker used for production.
        for (Cell cell : FlytrapShape.cells(Facing.valueOf(front.name()))) {
            int px = machine.xCoord + cell.dx, py = machine.yCoord + cell.dy, pz = machine.zCoord + cell.dz;
            Chunk chunk = chunk(px, py, pz);
            if (chunk == null) return null;
            switch (cell.role) {
                case FRAME:
                case GLASS:
                case STEM:
                case AIR:
                    break;
                case CONTROLLER:
                    if (existing(chunk, px, py, pz) != machine) return null;
                    break;
                default:
                    TileEntity tile = existing(chunk, px, py, pz);
                    if (!(tile instanceof BaseMetaTileEntity)
                        || chunk.getBlock(px & 15, py, pz & 15) != GregTechAPI.sBlockMachines) return null;
                    BaseMetaTileEntity base = (BaseMetaTileEntity) tile;
                    if (!accessible(base, cell.role, chunk.getBlockMetadata(px & 15, py, pz & 15))) return null;
                    if (cell.role == Role.ENERGY) energy = base;
            }
        }
        return energy;
    }

    /** GT's GUI ownership check can assign an unowned bus. Only inspect the existing credentials. */
    private boolean accessible(BaseMetaTileEntity base, Role role, int metadata) {
        if (!actor.getUniqueID()
            .equals(base.getOwnerUuid()) || !FlytrapStructure.matchesHatch(base, role)
            || base.privateAccess()
            || !base.getMetaTileEntity()
                .isAccessAllowed(actor)
            || base.getMetaTileEntity()
                .getTileEntityBaseType() != metadata)
            return false;
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) if (base.hasCoverAtSide(side)) return false;
        return true;
    }

    /** Never narrow the choice by testing ownership. A hidden or unread side could also face the console. */
    private ForgeDirection facing() {
        Chunk console = chunk(x, y, z);
        ItemStack station = Works.stack("biotech:echo_theatre");
        if (console == null || station == null
            || console.getBlock(x & 15, y, z & 15) != Block.getBlockFromItem(station.getItem())
            || console.getBlockMetadata(x & 15, y, z & 15) != station.getItemDamage()
            || console.chunkTileEntityMap.containsKey(new ChunkPosition(x & 15, y, z & 15))
            || SitePorts.locked(world, x, y, z)) return null;
        ForgeDirection front = null;
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
            if (side.offsetY != 0) continue;
            int px = x - side.offsetX, pz = z - side.offsetZ;
            Chunk adjacent = chunk(px, y, pz);
            if (adjacent == null) return null;
            if (adjacent.getBlock(px & 15, y, pz & 15) != BioTech.controller
                || adjacent.getBlockMetadata(px & 15, y, pz & 15) != side.ordinal()) continue;
            if (front != null || SitePorts.locked(world, px, y, pz)) return null;
            front = side;
        }
        return front;
    }

    private Chunk chunk(int px, int py, int pz) {
        if (py < 0 || py >= 256 || px < -30000000 || px >= 30000000 || pz < -30000000 || pz >= 30000000) return null;
        long key = ChunkCoordIntPair.chunkXZ2Int(px >> 4, pz >> 4);
        Chunk chunk = (Chunk) world.theChunkProviderServer.loadedChunkHashMap.getValueByKey(key);
        return chunk != null && chunk.isChunkLoaded
            && chunk.worldObj == world
            && chunk.xPosition == (px >> 4)
            && chunk.zPosition == (pz >> 4)
            && InteractionAccess.editable(world, actor, px, py, pz) ? chunk : null;
    }

    private TileEntity existing(Chunk chunk, int px, int py, int pz) {
        if (chunk == null) return null;
        TileEntity tile = chunk.chunkTileEntityMap.get(new ChunkPosition(px & 15, py, pz & 15));
        return tile != null && !tile.isInvalid()
            && tile.getWorldObj() == world
            && tile.xCoord == px
            && tile.yCoord == py
            && tile.zCoord == pz ? tile : null;
    }
}
