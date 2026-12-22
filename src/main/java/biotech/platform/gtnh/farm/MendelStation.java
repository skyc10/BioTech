package biotech.platform.gtnh.farm;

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

import biotech.integrations.cropsnh.mendel.Mendel;
import biotech.integrations.cropsnh.mendel.Mendel.Report;
import biotech.integrations.cropsnh.mendel.Mendel.Status;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.construction.SitePorts;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;

/** One server-side reading of the owner's generator directly under the console. No order or saved state. */
public final class MendelStation {

    private MendelStation() {}

    public static boolean inspect(World world, int x, int y, int z, EntityPlayer player, UUID team,
        FlytrapLedger ledger) {
        if (!InteractionAccess.online(world, player) || player.isSneaking()) return false;
        EntityPlayerMP actor = (EntityPlayerMP) player;
        if (!emptyHand(actor) || actor.theItemInWorldManager.getGameType() != GameType.SURVIVAL
            || actor.capabilities.isCreativeMode) {
            actor.addChatMessage(new ChatComponentTranslation("biotech.project.mendel_lab.hint"));
            return true;
        }
        Report report = read((WorldServer) world, x, y, z, actor, team, ledger);
        if (report == null || report.status == Status.UNAVAILABLE || report.status == Status.WRONG_MACHINE) {
            send(actor, "unavailable");
        } else if (report.status == Status.SEED) {
            send(actor, "seed");
        } else if (report.status == Status.INVALID) {
            send(actor, "invalid");
        } else if (report.status == Status.BUSY) {
            send(actor, "busy");
        } else {
            String species = report.species.substring(report.species.indexOf(':') + 1);
            send(
                actor,
                "cost",
                new ChatComponentTranslation("biotech.crop." + species),
                report.fertilizer,
                Mendel.POWER,
                Mendel.TICKS);
            if (report.missingAtlas) send(actor, "atlas");
            if (report.missingFertilizer > 0) send(actor, "fertilizer", report.missingFertilizer);
            if (report.missingPlatinum > 0) send(actor, "platinum", report.missingPlatinum);
            if (report.missingEU > 0) send(actor, "power", report.missingEU, Mendel.START_EU);
            if (report.status == Status.NO_SPACE) send(actor, "output");
            if (report.status == Status.READY) send(actor, "ready");
        }
        return true;
    }

    private static void send(EntityPlayer player, String key, Object... args) {
        player.addChatMessage(new ChatComponentTranslation("biotech.mendel." + key, args));
    }

    private static boolean emptyHand(EntityPlayerMP actor) {
        InventoryPlayer inventory = actor.inventory;
        return actor.openContainer == actor.inventoryContainer && inventory.getItemStack() == null
            && inventory.currentItem >= 0
            && inventory.currentItem < 9
            && inventory.mainInventory.length >= 36
            && inventory.mainInventory[inventory.currentItem] == null
            && actor.getHeldItem() == null;
    }

    private static Report read(WorldServer world, int x, int y, int z, EntityPlayerMP actor, UUID team,
        FlytrapLedger ledger) {
        if (y < 1 || y >= 256
            || team == null
            || ledger == null
            || !ledger.available()
            || ledger != FlytrapLedger.get(world)
            || !team.equals(ledger.resolve(team))
            || !team.equals(FlytrapTile.teamOf(actor))) return null;
        double reach = Math.min(8, actor.theItemInWorldManager.getBlockReachDistance());
        double machineDistance = actor.getDistanceSq(x + 0.5, y - 0.5, z + 0.5);
        if (!(reach > 0 && actor.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) <= reach * reach
            && machineDistance <= reach * reach
            && machineDistance < 64)) return null;
        if (!InteractionAccess.editable(world, actor, x, y, z)
            || !InteractionAccess.editable(world, actor, x, y - 1, z)) return null;

        // World.getTileEntity may create a missing tile. Both positions belong to the same already loaded chunk.
        long key = ChunkCoordIntPair.chunkXZ2Int(x >> 4, z >> 4);
        Chunk chunk = (Chunk) world.theChunkProviderServer.loadedChunkHashMap.getValueByKey(key);
        if (chunk == null || !chunk.isChunkLoaded
            || chunk.worldObj != world
            || chunk.xPosition != (x >> 4)
            || chunk.zPosition != (z >> 4)) return null;
        int cx = x & 15, cz = z & 15;
        ItemStack station = Works.stack("biotech:mendel_lab");
        if (station == null || chunk.getBlock(cx, y, cz) != Block.getBlockFromItem(station.getItem())
            || chunk.getBlockMetadata(cx, y, cz) != station.getItemDamage()
            || chunk.chunkTileEntityMap.containsKey(new ChunkPosition(cx, y, cz))
            || chunk.getBlock(cx, y - 1, cz) != GregTechAPI.sBlockMachines
            || SitePorts.locked(world, x, y - 1, z)) return null;
        TileEntity tile = chunk.chunkTileEntityMap.get(new ChunkPosition(cx, y - 1, cz));
        if (!(tile instanceof BaseMetaTileEntity) || tile.isInvalid()
            || tile.getWorldObj() != world
            || tile.xCoord != x
            || tile.yCoord != y - 1
            || tile.zCoord != z) return null;
        BaseMetaTileEntity base = (BaseMetaTileEntity) tile;
        // GT's isUseableByPlayer can assign an unowned machine to the caller. Compare existing credentials only.
        if (!base.canAccessData() || base.getTimer() <= 1
            || base.getMetaTileID() != Mendel.GENERATOR_ID
            || !actor.getUniqueID()
                .equals(base.getOwnerUuid())
            || base.privateAccess()
            || !base.isAllowedToWork()
            || base.hasCoverAtSide(ForgeDirection.UP)) return null;
        IMetaTileEntity machine = base.getMetaTileEntity();
        if (!Mendel.generator(machine) || machine.getBaseMetaTileEntity() != base
            || machine.getTileEntityBaseType() != chunk.getBlockMetadata(cx, y - 1, cz)
            || !machine.isAccessAllowed(actor)
            || base.getInputVoltage() != Mendel.VOLTAGE) return null;
        return Mendel.inspect(machine, crop -> ledger.registered(team, crop), base.getStoredEU());
    }
}
