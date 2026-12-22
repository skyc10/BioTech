package biotech.platform.gtnh.farm;

import static biotech.content.gtnh.EdenCrop.EU_PER_BED;
import static biotech.content.gtnh.EdenCrop.LIGHT;
import static biotech.content.gtnh.EdenCrop.MATURE;
import static biotech.content.gtnh.EdenCrop.PLANTS;

import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;

import biotech.content.gtnh.EdenCrop;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.construction.SitePorts;
import biotech.platform.gtnh.persistence.FlytrapLedger;

/** One server reading from the north side of Eden. No harvest event, inventory reservation or energy transfer. */
public final class SolarField {

    private SolarField() {}

    public static boolean inspect(World world, int x, int y, int z, EntityPlayer player, UUID team,
        FlytrapLedger ledger) {
        if (!InteractionAccess.online(world, player) || player.isSneaking()) return false;
        EntityPlayerMP actor = (EntityPlayerMP) player;
        if (actor.openContainer != actor.inventoryContainer || actor.inventory.getItemStack() != null
            || actor.inventory.currentItem < 0
            || actor.inventory.currentItem >= 9
            || actor.inventory.mainInventory.length < 36
            || actor.inventory.mainInventory[actor.inventory.currentItem] != null
            || actor.getHeldItem() != null) {
            actor.addChatMessage(new ChatComponentTranslation("biotech.project.solar_field.hint"));
            return true;
        }
        EdenStation bed = bed((WorldServer) world, x, y, z, actor, team, ledger);
        if (bed == null) actor.addChatMessage(tr("unavailable"));
        else report(world, y, actor, team, ledger, bed);
        return true;
    }

    private static EdenStation bed(WorldServer world, int x, int y, int z, EntityPlayerMP actor, UUID team,
        FlytrapLedger ledger) {
        double reach = Math.min(8, actor.theItemInWorldManager.getBlockReachDistance());
        if (y < 1 || y >= world.getActualHeight() - 1
            || !(reach > 0 && actor.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) <= reach * reach)
            || team == null
            || ledger == null
            || !team.equals(ledger.resolve(team))
            || !InteractionAccess.editable(world, actor, x, y, z)) return null;
        // The entire light sampling envelope is 4 by 4, including neighbours used by partial blocks.
        // Its four corners cover every touched chunk, including a bed crossing both chunk boundaries.
        Chunk panel = loaded(world, x, z);
        if (panel == null || loaded(world, x + 3, z) == null
            || loaded(world, x, z + 3) == null
            || loaded(world, x + 3, z + 3) == null) return null;
        ItemStack station = Works.stack("biotech:solar_field");
        if (station == null || panel.getBlock(x & 15, y, z & 15) != Block.getBlockFromItem(station.getItem())
            || panel.getBlockMetadata(x & 15, y, z & 15) != station.getItemDamage()
            || !plain(world, x, y, z)) return null;
        EdenStation bed = EdenStation.survey(world, x, y, z + 1, actor, team, ledger);
        if (bed == null || !plain(world, x, y, z + 1)) return null;
        for (int i = 0; i < PLANTS; ++i) {
            int bx = bed.px(i), bz = bed.pz(i);
            if (!InteractionAccess.editable(world, actor, bx, y + 1, bz) || !plain(world, bx, y, bz)
                || !plain(world, bx, y - 1, bz)) return null;
        }
        return bed;
    }

    private static Chunk loaded(WorldServer world, int x, int z) {
        long key = ChunkCoordIntPair.chunkXZ2Int(x >> 4, z >> 4);
        Chunk chunk = (Chunk) world.theChunkProviderServer.loadedChunkHashMap.getValueByKey(key);
        return chunk != null && chunk.isChunkLoaded
            && chunk.worldObj == world
            && chunk.xPosition == (x >> 4)
            && chunk.zPosition == (z >> 4) ? chunk : null;
    }

    /** World.getTileEntity can construct a missing tile during an otherwise read-only check. */
    private static boolean plain(WorldServer world, int x, int y, int z) {
        Chunk chunk = loaded(world, x, z);
        return chunk != null && !chunk.chunkTileEntityMap.containsKey(new ChunkPosition(x & 15, y, z & 15))
            && !SitePorts.locked(world, x, y, z);
    }

    private static void report(World world, int y, EntityPlayerMP actor, UUID team, FlytrapLedger ledger,
        EdenStation bed) {
        EdenCrop group = EdenCrop.of(world.getBlock(bed.px(0), y, bed.pz(0)));
        int[] light = new int[PLANTS];
        int ripe = 0, dark = 0, dry = 0, first = -1, growing = -1;
        String repair = null;
        for (int i = 0; i < PLANTS; ++i) {
            int bx = bed.px(i), bz = bed.pz(i);
            EdenCrop crop = EdenCrop.of(world.getBlock(bx, y, bz));
            boolean wet = bed.moist(i);
            light[i] = bed.light(i);
            if (!wet) ++dry;
            if (light[i] < LIGHT) ++dark;
            int age = crop == null ? -1 : world.getBlockMetadata(bx, y, bz);
            if (age == MATURE) ++ripe;
            else if (growing < 0) growing = i;
            // A fixable condition in the last square matters more than a healthy seedling in the first.
            if (first >= 0) continue;
            if (crop == null || crop != group || age > MATURE) repair = "plant";
            else if (!wet) repair = "water";
            else if (light[i] < LIGHT) repair = "light";
            if (repair != null) first = i;
        }
        long charge = bed.harvestCharge();
        boolean missing = group != null && !ledger.harvested(team, group.species);
        actor.addChatMessage(tr("levels", LIGHT, light[0], light[1], light[2], light[3]));
        actor.addChatMessage(tr("plants", dark, dry, ripe, PLANTS));
        if (first >= 0) actor.addChatMessage(tr("first", bed.px(first), y, bed.pz(first), tr(repair)));
        else if (growing >= 0) actor.addChatMessage(tr("first", bed.px(growing), y, bed.pz(growing), tr("wait")));
        else actor.addChatMessage(tr("ripe", PLANTS, EdenCrop.FREE_SLOTS));
        if (missing) actor.addChatMessage(new ChatComponentTranslation("biotech.eden.unrecorded"));
        if (charge < 0) actor.addChatMessage(tr("power", EU_PER_BED));
        else if (charge < EU_PER_BED) actor.addChatMessage(tr("short", EU_PER_BED, EU_PER_BED - charge));
        else actor.addChatMessage(tr("enough", EU_PER_BED));
    }

    private static ChatComponentTranslation tr(String key, Object... args) {
        return new ChatComponentTranslation("biotech.solar." + key, args);
    }
}
