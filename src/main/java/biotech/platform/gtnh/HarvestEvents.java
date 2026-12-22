package biotech.platform.gtnh;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.event.entity.player.EntityItemPickupEvent;
import net.minecraftforge.event.world.BlockEvent.HarvestDropsEvent;

import biotech.integrations.cropsnh.CropEvidence;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import cpw.mods.fml.common.eventhandler.Event.Result;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent.ItemPickupEvent;

/**
 * Match the original harvest stack at spawn, before GT unifies it into a copy. Then follow the actual entity
 * through Forge and FML pickup. A lost or unloaded entity may miss credit, a warehouse stack cannot earn it.
 */
public final class HarvestEvents {

    private final Map<ItemStack, Drop> pending = new WeakHashMap<>();
    private final Map<EntityItem, Drop> spawned = new WeakHashMap<>();

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void harvest(HarvestDropsEvent event) {
        if (event.world.isRemote || event.harvester == null
            || event.harvester.worldObj != event.world
            || event.harvester.capabilities.isCreativeMode
            || event.isSilkTouching
            || event.dropChance <= 0
            || event.blockMetadata != 7) return;
        String species;
        if (event.block == Blocks.wheat) species = CropEvidence.WHEAT;
        else if (event.block == Blocks.carrots) species = CropEvidence.CARROT;
        else if (event.block == Blocks.potatoes) species = CropEvidence.POTATO;
        else return;
        UUID team = FlytrapTile.teamOf(event.harvester);
        if (team == null || !FlytrapLedger.get(event.world)
            .canHarvest(team, species)) return;
        for (ItemStack drop : event.drops) {
            if (drop != null && drop.stackSize > 0 && species.equals(product(drop))) {
                pending.put(drop, new Drop(team, species, event, drop.stackSize));
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void spawn(EntityJoinWorldEvent event) {
        if (event.world.isRemote || pending.isEmpty() || !(event.entity instanceof EntityItem)) return;
        EntityItem item = (EntityItem) event.entity;
        Drop source = pending.remove(item.getEntityItem());
        if (source == null || source.tick != event.world.getTotalWorldTime()
            || source.dimension != event.world.provider.dimensionId
            || source.x != Math.floor(item.posX)
            || source.y != Math.floor(item.posY)
            || source.z != Math.floor(item.posZ)) return;
        source.entity = item.getUniqueID();
        spawned.put(item, source);
    }

    // The pack may merge a stack into the inventory during the Forge event and return ALLOW.
    // Take the before image at the start; only the later FML receipt and exact delta can grant credit.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void beforePickup(EntityItemPickupEvent event) {
        EntityPlayer player = event.entityPlayer;
        if (player.worldObj.isRemote || spawned.isEmpty()) return;
        ItemStack stack = event.item.getEntityItem();
        Drop source = spawned.get(event.item);
        if (source == null) return;
        source.picker = null;
        if (event.getResult() != Result.DEFAULT || player.capabilities.isCreativeMode
            || event.item.worldObj != player.worldObj
            || stack.stackSize != source.quantity
            || !source.species.equals(product(stack))
            || FlytrapTile.teamOf(player) == null) return;
        source.picker = player.getUniqueID();
        source.before = count(player, stack);
        source.at = player.worldObj.getTotalWorldTime();
    }

    private static long count(EntityPlayer player, ItemStack sample) {
        long result = 0;
        for (ItemStack item : player.inventory.mainInventory) {
            if (item != null && item.stackSize > 0 && !item.hasTagCompound() && sample.isItemEqual(item))
                result += item.stackSize;
        }
        return result;
    }

    @SubscribeEvent
    public void picked(ItemPickupEvent event) {
        if (event.player.worldObj.isRemote || spawned.isEmpty()) return;
        ItemStack stack = event.pickedUp.getEntityItem();
        Drop source = spawned.remove(event.pickedUp);
        // FML fires after inventory insertion. Count only the original stack quantity we can prove was taken.
        if (source == null || stack.stackSize < 0
            || stack.stackSize >= source.quantity
            || !source.species.equals(product(stack))) return;
        long tick = event.player.worldObj.getTotalWorldTime();
        if (tick != source.at || tick < source.tick
            || tick - source.tick > 6000
            || !event.player.getUniqueID()
                .equals(source.picker)
            || !event.pickedUp.getUniqueID()
                .equals(source.entity)
            || count(event.player, stack) - source.before != source.quantity - stack.stackSize) return;
        UUID team = FlytrapTile.teamOf(event.player);
        FlytrapLedger ledger = FlytrapLedger.get(event.player.worldObj);
        if (team == null || !team.equals(ledger.resolve(source.team))) return;
        if (ledger
            .harvest(team, source.species, event.pickedUp.getUniqueID(), source.quantity - stack.stackSize, tick)) {
            event.player.addChatMessage(
                new net.minecraft.util.ChatComponentTranslation(
                    "biotech.project.harvest",
                    Works.cropName(source.species)));
        }
    }

    private static String product(ItemStack stack) {
        ItemStack sample = stack.copy();
        sample.stackSize = 1;
        return CropEvidence.produce(sample);
    }

    private static final class Drop {

        final UUID team;
        final String species;
        final long tick;
        final int quantity, dimension, x, y, z;
        UUID picker, entity;
        long before, at;

        Drop(UUID team, String species, HarvestDropsEvent event, int quantity) {
            this.team = team;
            this.species = species;
            tick = event.world.getTotalWorldTime();
            dimension = event.world.provider.dimensionId;
            x = event.x;
            y = event.y;
            z = event.z;
            this.quantity = quantity;
        }
    }
}
