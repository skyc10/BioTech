package biotech.platform.gtnh.neural;

import static biotech.content.gtnh.neural.NeuralLayout.LOWER;
import static biotech.content.gtnh.neural.NeuralLayout.VALVE;
import static biotech.content.gtnh.neural.NeuralLayout.VALVE_X;

import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings.GameType;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.util.ForgeDirection;

import biotech.content.gtnh.corridor.CorridorParts;
import biotech.content.gtnh.neural.NeuralLayout;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.construction.SitePorts;
import biotech.platform.gtnh.corridor.CorridorStation;
import biotech.platform.gtnh.corridor.CorridorTile;
import biotech.platform.gtnh.machine.HatchAccess;
import biotech.platform.gtnh.machine.ShiftManager;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;

/** One click or attended attempt. Never load a neighbouring chunk, create a tile, or claim a port while reading. */
final class NeuralSite {

    final EntityPlayerMP actor;
    final ItemStack held;
    final UUID team;
    final long tick;
    final NeuralLayout station;
    private final FlytrapLedger ledger;
    private final Object connection;
    private final WorldServer world;
    private final Chunk chunk;
    private final int x, y, z;

    boolean currentShift() {
        return ShiftManager.current(world, x, y + station.height, z, actor);
    }

    NeuralSite(NeuralLayout station, WorldServer world, int x, int y, int z, EntityPlayerMP actor, UUID team,
        FlytrapLedger ledger) {
        this.station = station;
        this.world = world;
        this.x = x;
        this.y = y - station.height;
        this.z = z;
        this.actor = actor;
        this.team = team;
        this.ledger = ledger;
        tick = world.getTotalWorldTime();
        connection = actor.playerNetServerHandler;
        chunk = loaded();
        held = ItemStack.copyItemStack(actor.getHeldItem());
    }

    private Chunk loaded() {
        long key = ChunkCoordIntPair.chunkXZ2Int(x >> 4, z >> 4);
        return (Chunk) world.theChunkProviderServer.loadedChunkHashMap.getValueByKey(key);
    }

    private boolean editable(int px, int py, int pz) {
        return py >= 0 && py < Math.min(256, world.getActualHeight())
            && chunk != null
            && chunk == loaded()
            && chunk.isChunkLoaded
            && chunk.worldObj == world
            && chunk.xPosition == px >> 4
            && chunk.zPosition == pz >> 4
            && InteractionAccess.editable(world, actor, px, py, pz)
            && !SitePorts.locked(world, px, py, pz);
    }

    private TileEntity tile(int px, int py, int pz) {
        TileEntity tile = chunk.chunkTileEntityMap.get(new ChunkPosition(px & 15, py, pz & 15));
        return tile != null && !tile.isInvalid()
            && tile.getWorldObj() == world
            && tile.xCoord == px
            && tile.yCoord == py
            && tile.zCoord == pz ? tile : null;
    }

    private boolean project(String name, int px, int py, int pz) {
        if (!editable(px, py, pz) || chunk.chunkTileEntityMap.containsKey(new ChunkPosition(px & 15, py, pz & 15)))
            return false;
        ItemStack part = Works.stack("biotech:" + name);
        return part != null && chunk.getBlock(px & 15, py, pz & 15) == Block.getBlockFromItem(part.getItem())
            && chunk.getBlockMetadata(px & 15, py, pz & 15) == part.getItemDamage();
    }

    boolean permitted() {
        if (!InteractionAccess.online(world, actor) || actor.playerNetServerHandler != connection
            || actor.theItemInWorldManager.getGameType() != GameType.SURVIVAL
            || actor.capabilities.isCreativeMode
            || actor.isSneaking()
            || actor.openContainer != actor.inventoryContainer
            || team == null
            || !team.equals(FlytrapTile.teamOf(actor))
            || ledger == null
            || ledger != FlytrapLedger.get(world)
            || !ledger.available()
            || !team.equals(ledger.resolve(team))
            || tick < 0
            || tick != world.getTotalWorldTime()) return false;
        InventoryPlayer inventory = actor.inventory;
        double reach = Math.min(8, actor.theItemInWorldManager.getBlockReachDistance());
        if (!(reach > 0 && actor.getDistanceSq(x + 0.5, y + station.height + 0.5, z + 0.5) <= reach * reach)
            || inventory.getItemStack() != null
            || inventory.currentItem < 0
            || inventory.currentItem >= 9
            || inventory.mainInventory.length < 36
            || actor.getHeldItem() != inventory.mainInventory[inventory.currentItem]
            || !ItemStack.areItemStacksEqual(held, actor.getHeldItem())) return false;
        for (NeuralLayout layer : NeuralLayout.values()) {
            if (layer.height <= station.height && !project(layer.name, x, y + layer.height, z)) return false;
        }
        return true;
    }

    CorridorTile sorter(int lane) {
        int pz = z + lane;
        if (!editable(x, y, pz) || !project(VALVE, x + VALVE_X, y, pz)
            || !(chunk.getBlock(x & 15, y, pz & 15) instanceof CorridorStation)
            || chunk.getBlockMetadata(x & 15, y, pz & 15) != 0) return null;
        TileEntity tile = tile(x, y, pz);
        return tile instanceof CorridorTile ? (CorridorTile) tile : null;
    }

    private <T extends MTEHatch> T port(int lane, Class<T> type) {
        int py = y + LOWER, pz = z + lane;
        if (!editable(x, py, pz) || chunk.getBlock(x & 15, py, pz & 15) != GregTechAPI.sBlockMachines) return null;
        TileEntity tile = tile(x, py, pz);
        if (!(tile instanceof BaseMetaTileEntity)) return null;
        BaseMetaTileEntity base = (BaseMetaTileEntity) tile;
        if (!HatchAccess.available(base) || base.getTimer() <= 1
            || base.privateAccess()
            || !actor.getUniqueID()
                .equals(base.getOwnerUuid())
            || !(actor.getDistanceSq(x + 0.5, py + 0.5, pz + 0.5) < 64)
            || base.getMetaTileEntity() == null
            || base.getMetaTileEntity()
                .getClass() != type)
            return null;
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) if (base.hasCoverAtSide(side)) return null;
        T port = type.cast(base.getMetaTileEntity());
        return port.isValid() && port.getBaseMetaTileEntity() == base
            && port.isAccessAllowed(actor)
            && port.getTileEntityBaseType() == chunk.getBlockMetadata(x & 15, py, pz & 15)
            && port.getMachineCraftingIcon() == null ? port : null;
    }

    MTEHatchInputBus stock() {
        MTEHatchInputBus bus = port(0, MTEHatchInputBus.class);
        return bus != null && bus.mRecipeMap == null
            && bus.getBaseMetaTileEntity()
                .getFrontFacing() == ForgeDirection.WEST ? bus : null;
    }

    MTEHatchEnergy hatch(int lane) {
        MTEHatchEnergy power = port(lane, MTEHatchEnergy.class);
        if (power == null) return null;
        return power.getBaseMetaTileEntity()
            .getInputVoltage() >= CorridorParts.PLAN.voltage
            && power.getBaseMetaTileEntity()
                .getInputAmperage() == 2
            && power.getBaseMetaTileEntity()
                .getStoredEU() >= 0 ? power : null;
    }

    MTEHatchEnergy supply(int lane) {
        MTEHatchEnergy power = hatch(lane);
        return power != null && power.getBaseMetaTileEntity()
            .getStoredEU() >= CorridorParts.PLAN.route.peakPower ? power : null;
    }
}
