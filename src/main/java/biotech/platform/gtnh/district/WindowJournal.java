package biotech.platform.gtnh.district;

import java.util.Locale;
import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;

import biotech.core.industry.district.WindowOrder;
import biotech.core.industry.district.WindowVisit.Status;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;

/** Personal field notes only. There is no global index or reference to a player after an interaction ends. */
public final class WindowJournal {

    private WindowJournal() {}

    /** Invoked after a successful inventory commit. Neither a damaged journal nor a chat failure can undo it. */
    static void transferred(WorldServer world, int x, int y, int z, EntityPlayerMP owner, UUID team, WindowOrder step) {
        try {
            if (!InteractionAccess.online(world, owner) || !team.equals(FlytrapTile.teamOf(owner))) return;
            WindowNotes saved = WindowNotes.append(
                owner.getEntityData(),
                owner.getUniqueID(),
                team,
                world.provider.dimensionId,
                x,
                y,
                z,
                world.getTotalWorldTime(),
                step);
            if (saved != null && saved.current.status() == Status.COMPLETE) owner.addChatMessage(message("lit"));
        } catch (RuntimeException | LinkageError unavailable) {
            // The inventory commit already succeeded. Never retry a transfer on account of these optional notes.
        }
    }

    /** Empty hands and unrelated tools retain the sorter behavior. Never inspect the block below the window. */
    public static boolean inspect(World world, int x, int y, int z, EntityPlayer actor, UUID team) {
        if (actor == null || actor.isSneaking()) return false;
        ItemStack book = actor.getHeldItem();
        if (book == null || book.getItem() != Items.book) return false;
        if (!InteractionAccess.online(world, actor)) return true;
        EntityPlayerMP owner = (EntityPlayerMP) actor;
        int choice = actor.inventory.currentItem;
        if (book.getItemDamage() != 0 || book.hasTagCompound()
            || book.stackSize < 1
            || book.stackSize > book.getMaxStackSize()
            || owner.openContainer != owner.inventoryContainer
            || actor.inventory.getItemStack() != null
            || choice < 0
            || choice >= 9
            || choice >= actor.inventory.mainInventory.length
            || actor.inventory.mainInventory[choice] != book
            || team == null
            || !team.equals(FlytrapTile.teamOf(actor))
            || !window((WorldServer) world, x, y, z, owner)) {
            actor.addChatMessage(message("access"));
            return true;
        }
        try {
            WindowNotes notes = WindowNotes.read(owner.getEntityData(), owner.getUniqueID());
            owner.addChatMessage(summary(notes, team));
        } catch (RuntimeException | LinkageError unavailable) {
            owner.addChatMessage(message("unavailable"));
        }
        return true;
    }

    private static boolean window(WorldServer world, int x, int y, int z, EntityPlayerMP actor) {
        double reach = Math.min(8, actor.theItemInWorldManager.getBlockReachDistance());
        if (y < 0 || y >= Math.min(256, world.getActualHeight())
            || !(reach > 0)
            || !(actor.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) <= reach * reach)) return false;
        long key = ChunkCoordIntPair.chunkXZ2Int(x >> 4, z >> 4);
        Chunk chunk = (Chunk) world.theChunkProviderServer.loadedChunkHashMap.getValueByKey(key);
        ItemStack pane = Works.stack("biotech:ring_window");
        return chunk != null && chunk.isChunkLoaded
            && chunk.worldObj == world
            && chunk.xPosition == (x >> 4)
            && chunk.zPosition == (z >> 4)
            && pane != null
            && InteractionAccess.editable(world, actor, x, y, z)
            && chunk.getBlock(x & 15, y, z & 15) == Block.getBlockFromItem(pane.getItem())
            && chunk.getBlockMetadata(x & 15, y, z & 15) == pane.getItemDamage()
            && !chunk.chunkTileEntityMap.containsKey(new ChunkPosition(x & 15, y, z & 15));
    }

    /** Only static labels are sent. Do not send the stored team, player, coordinates or clock to the client. */
    static ChatComponentTranslation summary(WindowNotes notes, UUID team) {
        if (notes == null) return message("unavailable");
        if (notes.current == null) return message("empty");
        if (!notes.current.team.equals(team)) return message("other");
        String key = notes.current.status()
            .name()
            .toLowerCase(Locale.ROOT);
        ChatComponentTranslation result = message(key);
        if (notes.keepsake != null) result.appendText(" ")
            .appendSibling(message("memory"));
        result.appendText(" ")
            .appendSibling(message("scope"));
        return result;
    }

    private static ChatComponentTranslation message(String key) {
        return new ChatComponentTranslation("biotech.windowjournal." + key);
    }
}
