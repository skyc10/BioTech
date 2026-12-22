package biotech.platform.gtnh.corridor;

import java.util.Locale;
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
import net.minecraft.world.chunk.Chunk;

import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.presentation.corridor.RingWindowView;

/** The station immediately below is the only source. No polling, neighbour search or cached readings. */
public final class RingWindow {

    private RingWindow() {}

    public static boolean inspect(World world, int x, int y, int z, EntityPlayer player, UUID team) {
        if (!InteractionAccess.online(world, player) || player.isSneaking()) return false;
        EntityPlayerMP actor = (EntityPlayerMP) player;
        InventoryPlayer inventory = actor.inventory;
        if (actor.openContainer != actor.inventoryContainer || inventory.getItemStack() != null
            || inventory.currentItem < 0
            || inventory.currentItem >= 9
            || inventory.mainInventory.length < 36
            || inventory.mainInventory[inventory.currentItem] != null
            || actor.getHeldItem() != null) {
            actor.addChatMessage(new ChatComponentTranslation("biotech.project.ring_window.hint"));
            return true;
        }
        RingWindowView view = read((WorldServer) world, x, y, z, actor, team);
        if (view == null) {
            actor.addChatMessage(new ChatComponentTranslation("biotech.ring_window.unavailable"));
            return true;
        }
        actor.addChatMessage(
            new ChatComponentTranslation(
                "biotech.ring_window.inner",
                new ChatComponentTranslation(
                    "biotech.corridor.status." + view.status.name()
                        .toLowerCase(Locale.ROOT)),
                view.progress,
                view.duration,
                view.pending));
        actor.addChatMessage(
            new ChatComponentTranslation(
                "biotech.ring_window.outer",
                view.feed,
                view.fines,
                view.reference,
                new ChatComponentTranslation(
                    "biotech.corridor.block." + view.lastBlocked.name()
                        .toLowerCase(Locale.ROOT))));
        if (view.heldFeed > 0)
            actor.addChatMessage(new ChatComponentTranslation("biotech.corridor.held", view.heldFeed, view.heldSmall));
        return true;
    }

    private static RingWindowView read(WorldServer world, int x, int y, int z, EntityPlayerMP actor, UUID team) {
        if (y <= 0 || y >= 256 || team == null || !team.equals(FlytrapTile.teamOf(actor))) return null;
        double reach = Math.min(8, actor.theItemInWorldManager.getBlockReachDistance());
        if (!(reach > 0 && actor.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) <= reach * reach)) return null;
        if (!InteractionAccess.editable(world, actor, x, y, z)
            || !InteractionAccess.editable(world, actor, x, y - 1, z)) return null;
        // World.getTileEntity may create a missing station. Read both positions from the same existing chunk.
        long key = ChunkCoordIntPair.chunkXZ2Int(x >> 4, z >> 4);
        Chunk chunk = (Chunk) world.theChunkProviderServer.loadedChunkHashMap.getValueByKey(key);
        if (chunk == null || !chunk.isChunkLoaded
            || chunk.worldObj != world
            || chunk.xPosition != (x >> 4)
            || chunk.zPosition != (z >> 4)) return null;
        ItemStack window = Works.stack("biotech:ring_window");
        int cx = x & 15, cz = z & 15;
        if (window == null || chunk.getBlock(cx, y, cz) != Block.getBlockFromItem(window.getItem())
            || chunk.getBlockMetadata(cx, y, cz) != window.getItemDamage()
            || chunk.chunkTileEntityMap.containsKey(new ChunkPosition(cx, y, cz))
            || chunk.getBlock(cx, y - 1, cz) != CorridorStation.block) return null;
        FlytrapLedger ledger = FlytrapLedger.get(world);
        if (!ledger.available() || !team.equals(ledger.resolve(team))) return null;
        TileEntity tile = chunk.chunkTileEntityMap.get(new ChunkPosition(cx, y - 1, cz));
        if (!(tile instanceof CorridorTile) || tile.isInvalid()
            || tile.getWorldObj() != world
            || tile.xCoord != x
            || tile.yCoord != y - 1
            || tile.zCoord != z) return null;
        return ((CorridorTile) tile).inspect(actor);
    }
}
