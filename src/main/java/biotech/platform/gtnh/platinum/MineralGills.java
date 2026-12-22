package biotech.platform.gtnh.platinum;

import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraft.world.WorldSettings.GameType;

import biotech.content.plan.SiftingEstimate;
import biotech.platform.gtnh.FlytrapSupplies;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.persistence.FlytrapLedger;

/** Read the inventory and optionally a detached team plate. Never bind a sifter or post a team event. */
public final class MineralGills {

    private MineralGills() {}

    public static boolean inspect(World world, int x, int y, int z, EntityPlayer player, UUID team,
        FlytrapLedger ledger) {
        if (!InteractionAccess.online(world, player) || player.isSneaking()) return false;
        EntityPlayerMP actor = (EntityPlayerMP) player;
        if (!permitted(world, x, y, z, actor, team, ledger)) {
            send(actor, "denied");
            return true;
        }
        FlytrapSupplies stock = FlytrapSupplies
            .read(actor.inventory.mainInventory, actor.inventory.currentItem, team, ledger);
        switch (stock.status) {
            case REJECTED:
                send(actor, "rejected");
                break;
            case COMPARE:
                compare(actor, stock);
                break;
            case REFINED:
                send(actor, "refined");
                break;
            case UNAVAILABLE:
                send(actor, "unavailable");
                break;
            case SAMPLE:
                actor.addChatMessage(new ChatComponentTranslation("biotech.project.mineral_gills.hint"));
                break;
            case READY:
                report(actor, stock);
                break;
        }
        return true;
    }

    private static boolean permitted(World world, int x, int y, int z, EntityPlayerMP actor, UUID team,
        FlytrapLedger ledger) {
        InventoryPlayer inventory = actor.inventory;
        double reach = Math.min(8, actor.theItemInWorldManager.getBlockReachDistance());
        if (actor.theItemInWorldManager.getGameType() != GameType.SURVIVAL || actor.capabilities.isCreativeMode
            || actor.openContainer != actor.inventoryContainer
            || inventory.getItemStack() != null
            || inventory.currentItem < 0
            || inventory.currentItem >= 9
            || inventory.mainInventory.length < 36
            || inventory.mainInventory[inventory.currentItem] != actor.getHeldItem()
            || y < 0
            || y >= world.getActualHeight()
            || !(reach > 0 && actor.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) <= reach * reach)
            || team == null
            || ledger == null
            || !ledger.available()
            || ledger != FlytrapLedger.get(world)
            || !team.equals(ledger.resolve(team))
            || !team.equals(FlytrapTile.teamOf(actor))
            || !InteractionAccess.editable(world, actor, x, y, z)) return false;
        ItemStack station = Works.stack("biotech:mineral_gills");
        return station != null && world.getBlock(x, y, z) == Block.getBlockFromItem(station.getItem())
            && world.getBlockMetadata(x, y, z) == station.getItemDamage();
    }

    private static void report(EntityPlayer player, FlytrapSupplies stock) {
        SiftingEstimate run = stock.estimate;
        send(player, "stock", stock.dust, stock.leaves, run.parallel);
        if (!stock.leafAvailable) send(player, "ordinary");
        if (run.batches == 0) {
            send(player, "empty");
            return;
        }
        send(player, "orders", run.batches, run.boosted, run.usedLeaves, stock.leaves - run.usedLeaves);
        if (run.tail > 0) send(player, "tail", run.tail);
        send(player, "cost", run.ticks, run.energy, run.peakPower);
        send(player, "space", run.batchSpace, run.totalSpace);
    }

    private static void compare(EntityPlayer player, FlytrapSupplies stock) {
        if (stock.dust == 0) {
            send(player, "empty");
            return;
        }
        send(player, "compare", stock.dust, stock.leaves);
        if (!stock.leafAvailable) send(player, "no_leaf");
        player.addChatMessage(option("biotech.gills.base", stock.estimate));
        player.addChatMessage(option("biotech.ui.growth", stock.growth));
        player.addChatMessage(option("biotech.ui.efficiency", stock.efficiency));
        send(player, "settled");
        send(player, "assume");
    }

    static ChatComponentTranslation option(String label, SiftingEstimate run) {
        return new ChatComponentTranslation(
            "biotech.gills.option",
            new ChatComponentTranslation(label),
            run.batches,
            run.ticks,
            run.energy,
            run.usedLeaves,
            run.peakPower,
            run.startSpeed,
            run.nextSpeed);
    }

    private static void send(EntityPlayer player, String key, Object... args) {
        player.addChatMessage(new ChatComponentTranslation("biotech.gills." + key, args));
    }
}
