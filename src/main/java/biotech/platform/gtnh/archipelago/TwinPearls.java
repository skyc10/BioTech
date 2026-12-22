package biotech.platform.gtnh.archipelago;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings.GameType;

import biotech.content.gtnh.archipelago.PearlRecipes;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.archipelago.PearlPack.Status;
import biotech.platform.gtnh.persistence.FlytrapLedger;

/** The workstation handles a single player's physical inventory. No harbour, campaign or team stock is opened. */
public final class TwinPearls {

    // One synchronous server action, including notifications. A repeated click must not undo the first exchange.
    private static boolean busy;
    private static final Map<EntityPlayerMP, Integer> LAST = new WeakHashMap<>();

    private TwinPearls() {}

    public static boolean interact(World world, int x, int y, int z, EntityPlayer actor, UUID team,
        FlytrapLedger ledger) {
        if (!(world instanceof WorldServer) || world.isRemote || !(actor instanceof EntityPlayerMP)) return false;
        EntityPlayerMP player = (EntityPlayerMP) actor;
        if (busy || Integer.valueOf(player.ticksExisted)
            .equals(LAST.get(player))) return true;
        busy = true;
        try {
            if (!allowed(PearlRecipes.STATION, world, x, y, z, player, team, ledger)) return notice(player, "denied");
            InventoryPlayer inventory = player.inventory;
            PearlPack plan = new PearlPack(inventory.mainInventory, inventory.currentItem, PearlRecipes.frame());
            if (plan.status == Status.PACKED) {
                String problem = PearlRecipes.verify();
                if (problem != null) return notice(player, "recipe", problem);
            }
            if (plan.status == Status.PACKED || plan.status == Status.UNPACKED) {
                if (!allowed(PearlRecipes.STATION, world, x, y, z, player, team, ledger)
                    || player.inventory != inventory
                    || !plan.commit(inventory.mainInventory, inventory.currentItem)) return notice(player, "changed");
                LAST.put(player, player.ticksExisted);
                inventory.markDirty();
            }
            return notice(
                player,
                plan.status.name()
                    .toLowerCase(Locale.ROOT));
        } finally {
            busy = false;
        }
    }

    private static boolean notice(EntityPlayerMP actor, String key, Object... args) {
        actor.addChatMessage(new ChatComponentTranslation("biotech.pearls." + key, args));
        return true;
    }

    static boolean allowed(String id, World world, int x, int y, int z, EntityPlayerMP actor, UUID team,
        FlytrapLedger ledger) {
        if (!InteractionAccess.online(world, actor) || actor.isSneaking()
            || actor.theItemInWorldManager.getGameType() != GameType.SURVIVAL
            || actor.capabilities.isCreativeMode
            || !actor.capabilities.allowEdit
            || actor.openContainer != actor.inventoryContainer
            || actor.inventory.getItemStack() != null
            || actor.inventory.currentItem < 0
            || actor.inventory.currentItem >= 9
            || actor.inventory.mainInventory.length < 36
            || actor.getHeldItem() != actor.inventory.mainInventory[actor.inventory.currentItem]
            || team == null
            || !team.equals(FlytrapTile.teamOf(actor))
            || ledger == null
            || ledger != FlytrapLedger.get(world)
            || !ledger.available()
            || !team.equals(ledger.resolve(team))) return false;
        double reach = Math.min(8, actor.theItemInWorldManager.getBlockReachDistance());
        ItemStack station = Works.stack(id);
        return station != null && reach > 0
            && actor.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) <= reach * reach
            && InteractionAccess.editable(world, actor, x, y, z)
            && world.getBlock(x, y, z) == Block.getBlockFromItem(station.getItem())
            && world.getBlockMetadata(x, y, z) == station.getItemDamage()
            && world.getTileEntity(x, y, z) == null;
    }
}
