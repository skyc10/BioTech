package biotech.platform.gtnh.tidal;

import static biotech.content.gtnh.tidal.TideRecipes.BLACK;
import static biotech.content.gtnh.tidal.TideRecipes.DUAL;
import static biotech.content.gtnh.tidal.TideRecipes.LUNG;
import static biotech.content.gtnh.tidal.TideRecipes.PORT;
import static biotech.content.gtnh.tidal.TideRecipes.STORAGE;
import static biotech.content.gtnh.tidal.TideRecipes.TOWERS;

import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;

import org.apache.logging.log4j.LogManager;

import biotech.content.gtnh.tidal.TideRecipes;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.construction.SitePorts;
import biotech.platform.gtnh.persistence.FlytrapLedger;

/** Vertical controls on the backplane's own column. They never hold EU or request another chunk. */
public final class TideStation {

    enum Command {
        READ,
        STOP,
        REGISTER,
        SELECT,
        CHARGE,
        SUPPLY
    }

    private static boolean serving;

    private TideStation() {}

    public static boolean activate(String name, World world, int x, int y, int z, EntityPlayer player, UUID team,
        FlytrapLedger ledger) {
        if (!PORT.equals(name) && !BLACK.equals(name)
            && !STORAGE.equals(name)
            && !DUAL.equals(name)
            && !LUNG.equals(name)
            && !TOWERS.equals(name)) return false;
        if (serving || world == null || world.isRemote) return true;
        serving = true;
        try {
            if (!allowed(name, world, x, y, z, player, team, ledger)) return true;
            ItemStack held = player.getHeldItem();
            if (held != null && (held.getItem() == null || held.hasTagCompound()
                || held.getItemDamage() != 0
                || held.stackSize < 1
                || held.stackSize > held.getMaxStackSize())) {
                tell(player, "plain");
                return true;
            }
            if (TOWERS.equals(name)) {
                TideStock.use(world, x, y, z, player, team, ledger);
                return true;
            }
            int height = TideRecipes.height(name);
            int by = y - height;
            if (by < 0 || by >= world.getActualHeight() || !InteractionAccess.editable(world, player, x, by, z)) {
                tell(player, "position", height);
                return true;
            }
            Chunk chunk = TidalStructure.loaded(world, x, z);
            TileEntity tile = chunk == null ? null
                : chunk.chunkTileEntityMap.get(new ChunkPosition(x & 15, by, z & 15));
            if (!(tile instanceof TidalTile) || tile.xCoord != x
                || tile.yCoord != by
                || tile.zCoord != z
                || tile.getWorldObj() != world
                || !attached((TidalTile) tile, name)) {
                tell(player, "position", height);
                return true;
            }
            Command command = command(name, held == null ? null : held.getItem());
            if (command == null) tell(player, "controls." + name);
            else((TidalTile) tile).control(name, player, command);
        } catch (RuntimeException | LinkageError failure) {
            LogManager.getLogger("biotech")
                .error("Tidal control failed at {},{},{}", x, y, z, failure);
            tell(player, "fault");
        } finally {
            serving = false;
        }
        return true;
    }

    private static Command command(String name, Item item) {
        if (item == null) return Command.READ;
        if (item == Items.stick) return Command.STOP;
        if (item == Items.redstone) {
            if (PORT.equals(name)) return Command.REGISTER;
            if (BLACK.equals(name) || STORAGE.equals(name)) return Command.CHARGE;
        }
        if (item == Item.getItemFromBlock(Blocks.lever) && !PORT.equals(name)) return Command.SUPPLY;
        if (item == Item.getItemFromBlock(TidalModule.bus) && STORAGE.equals(name)) return Command.SELECT;
        return null;
    }

    static boolean allowed(String name, World world, int x, int y, int z, EntityPlayer player, UUID team,
        FlytrapLedger ledger) {
        if (!InteractionAccess.online(world, player) || team == null
            || !team.equals(FlytrapTile.teamOf(player))
            || ledger == null
            || ledger != FlytrapLedger.get(world)
            || !ledger.available()
            || !team.equals(ledger.resolve(team))
            || player.isSneaking()
            || player.openContainer != player.inventoryContainer
            || player.inventory.getItemStack() != null
            || player.inventory.currentItem < 0
            || player.inventory.currentItem > 8
            || !InteractionAccess.editable(world, player, x, y, z)) return false;
        double reach = Math.min(8, ((EntityPlayerMP) player).theItemInWorldManager.getBlockReachDistance());
        return reach > 0 && player.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) <= reach * reach
            && panel(TidalStructure.loaded(world, x, z), x, y, z, name);
    }

    private static boolean panel(Chunk chunk, int x, int y, int z, String name) {
        if (chunk == null || y < 0
            || y >= chunk.worldObj.getActualHeight()
            || SitePorts.locked(chunk.worldObj, x, y, z)
            || chunk.chunkTileEntityMap.containsKey(new ChunkPosition(x & 15, y, z & 15))) return false;
        ItemStack sample = Works.stack("biotech:" + name);
        return sample != null && chunk.getBlock(x & 15, y, z & 15) == Block.getBlockFromItem(sample.getItem())
            && chunk.getBlockMetadata(x & 15, y, z & 15) == sample.getItemDamage();
    }

    /** The backplane checks operator membership and claims every tick. A removed panel cannot keep running it. */
    static boolean attached(TidalTile tile, String name) {
        World world = tile.getWorldObj();
        int x = tile.xCoord, y = tile.yCoord, z = tile.zCoord;
        Chunk chunk = TidalStructure.loaded(world, x, z);
        return !tile.isInvalid() && chunk != null
            && chunk.getBlock(x & 15, y, z & 15) == TidalModule.backplane
            && chunk.chunkTileEntityMap.get(new ChunkPosition(x & 15, y, z & 15)) == tile
            && !SitePorts.locked(world, x, y, z)
            && panel(chunk, x, y + TideRecipes.height(name), z, name);
    }

    static void tell(EntityPlayer player, String id, Object... args) {
        player.addChatMessage(new ChatComponentTranslation("biotech.tide." + id, args));
    }
}
