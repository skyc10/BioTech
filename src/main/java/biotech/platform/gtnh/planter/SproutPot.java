package biotech.platform.gtnh.planter;

import java.util.Locale;
import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings.GameType;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent.Action;
import net.minecraftforge.event.world.BlockEvent.BreakEvent;

import biotech.content.gtnh.EdenCrop;
import biotech.content.plan.Era;
import biotech.integrations.cropsnh.PlanterLeaves;
import biotech.integrations.serverutilities.StudyClaims;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import cpw.mods.fml.common.eventhandler.Event.Result;

/** Harvest a single real east-side plant. Only the existing drop-to-inventory receipt can grant first harvest. */
public final class SproutPot {

    enum Status {
        PLAYER,
        STATION,
        PROTECTED,
        FIELD,
        GROWING,
        REGISTER,
        FULL,
        CHANGED,
        PICKUP,
        FIRST,
        RECEIVER,
        LEAVES,
        EMPTY,
        DELIVERED,
        BLOCKED,
        RETRY,
        ELSEWHERE,
        RECOVERED,
        NO_PARCEL,
        NO_ROOM,
        FROZEN
    }

    private static boolean harvesting;

    final World world;
    final int x, y, z;
    final EntityPlayerMP player;
    final UUID team;
    final FlytrapLedger ledger;

    private SproutPot(World world, int x, int y, int z, EntityPlayerMP player, UUID team, FlytrapLedger ledger) {
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.player = player;
        this.team = team;
        this.ledger = ledger;
    }

    public static boolean interact(World world, int x, int y, int z, EntityPlayer player, UUID team,
        FlytrapLedger ledger) {
        if (!(world instanceof WorldServer) || world.isRemote || !(player instanceof EntityPlayerMP)) return false;
        if (harvesting) return true;
        harvesting = true;
        try {
            SproutPot pot = new SproutPot(world, x, y, z, (EntityPlayerMP) player, team, ledger);
            Status status = pot.harvest();
            player.addChatMessage(
                new ChatComponentTranslation(
                    "biotech.planter." + status.name()
                        .toLowerCase(Locale.ROOT)));
            return true;
        } finally {
            harvesting = false;
        }
    }

    private boolean bowl() {
        ItemStack held = player.getHeldItem();
        return held != null && held.getItem() == Items.bowl && held.stackSize > 0;
    }

    Status station(boolean recover) {
        if (player.worldObj != world || !player.isEntityAlive()
            || player.isSneaking()
            || player.theItemInWorldManager.theWorld != world
            || player.theItemInWorldManager.thisPlayerMP != player
            || player.theItemInWorldManager.getGameType() != GameType.SURVIVAL
            || player.capabilities.isCreativeMode
            || !player.capabilities.allowEdit
            || player.inventory.currentItem < 0
            || player.inventory.currentItem >= 9
            || player.inventory.mainInventory.length < 36
            || (recover ? !bowl() : player.getHeldItem() != null)
            || player.inventory.mainInventory[player.inventory.currentItem] != player.getHeldItem()
            || team == null
            || !team.equals(FlytrapTile.teamOf(player))
            || ledger == null
            || ledger != FlytrapLedger.get(world)
            || !ledger.available()
            || !team.equals(ledger.resolve(team))) return Status.PLAYER;
        if (world.captureBlockSnapshots || world.restoringBlockSnapshots
            || (!recover && !world.getGameRules()
                .getGameRuleBooleanValue("doTileDrops")))
            return Status.PROTECTED;
        if (x < -29999999 || x >= 29999998
            || z < -29999999
            || z >= 29999999
            || y <= 0
            || y >= world.getActualHeight() - 1
            || (!recover && !world.checkChunksExist(x, y - 1, z - 1, x + 2, y + 1, z + 1))) {
            return Status.STATION;
        }
        if (!editable(x, y) || (!recover && (!editable(x + 1, y) || !editable(x + 1, y - 1)))) return Status.PROTECTED;
        ItemStack station = Works.stack(Era.LV.machine);
        if (station == null || world.getBlock(x, y, z) != Block.getBlockFromItem(station.getItem())
            || world.getBlockMetadata(x, y, z) != station.getItemDamage()) return Status.STATION;
        return null;
    }

    boolean editable(int bx, int by) {
        double reach = Math.min(8, player.theItemInWorldManager.getBlockReachDistance());
        return reach > 0 && player.getDistanceSq(bx + 0.5, by + 0.5, z + 0.5) <= reach * reach
            && world.blockExists(bx, by, z)
            && StudyClaims.allowed(player.getUniqueID(), world.provider.dimensionId, bx >> 4, z >> 4)
            && world.canMineBlock(player, bx, by, z)
            && player.canPlayerEdit(bx, by, z, 1, null);
    }

    boolean clicked(int bx, Action action) {
        PlayerInteractEvent event = ForgeEventFactory.onPlayerInteract(player, action, bx, y, z, 1, world);
        return !event.isCanceled() && event.useBlock != Result.DENY && event.useItem != Result.DENY;
    }

    private Status inspect(EdenCrop crop) {
        if (crop == null || world.getBlock(x + 1, y, z) != crop.plant
            || world.getBlock(x + 1, y - 1, z) != Blocks.farmland) return Status.FIELD;
        if (world.getBlockMetadata(x + 1, y, z) != EdenCrop.MATURE) return Status.GROWING;
        if (!ledger.canHarvest(team, crop.species) && !ledger.harvested(team, crop.species)) return Status.REGISTER;
        int free = 0;
        for (int i = 0; i < 36; i++) if (player.inventory.mainInventory[i] == null) free++;
        return free < EdenCrop.FREE_SLOTS ? Status.FULL : null;
    }

    private Status harvest() {
        boolean recover = player.inventory.currentItem >= 0 && player.inventory.currentItem < 9
            && player.inventory.mainInventory.length >= 36
            && bowl();
        Status error = station(recover);
        if (error != null) return error;
        if (recover) return LeafDelivery.recover(this);
        int bx = x + 1;
        Block block = world.getBlock(bx, y, z);
        EdenCrop crop = EdenCrop.of(block);
        if (LeafDelivery.pending(this, crop != null) || (crop == null && PlanterLeaves.sticks(block))) {
            return LeafDelivery.run(this);
        }
        error = inspect(crop);
        if (error != null) return error;
        if (!clicked(bx, Action.LEFT_CLICK_BLOCK)) return Status.PROTECTED;
        if (station(false) != null || inspect(crop) != null) return Status.CHANGED;

        // Follow the survival block hooks, rechecking after permission callbacks. A callback can replace the crop
        // or the tool, so never break whatever happens to be at this position after the event.
        int age = EdenCrop.MATURE;
        Block plant = crop.plant;
        BreakEvent event = new BreakEvent(bx, y, z, world, plant, age, player);
        if (MinecraftForge.EVENT_BUS.post(event) || !plant.canHarvestBlock(player, age)) return Status.PROTECTED;
        if (station(false) != null || inspect(crop) != null) return Status.CHANGED;
        plant.onBlockHarvested(world, bx, y, z, age, player);
        if (!plant.removedByPlayer(world, player, bx, y, z, true)) return Status.CHANGED;
        plant.onBlockDestroyedByPlayer(world, bx, y, z, age);
        plant.harvestBlock(world, player, bx, y, z, age);
        plant.dropXpOnBlockBreak(world, bx, y, z, event.getExpToDrop());
        return Status.PICKUP;
    }
}
