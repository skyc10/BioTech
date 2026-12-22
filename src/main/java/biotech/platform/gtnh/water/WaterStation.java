package biotech.platform.gtnh.water;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings.GameType;

import org.apache.logging.log4j.LogManager;

import biotech.content.gtnh.bamboo.BambooRecipes.Water;
import biotech.content.gtnh.water.WaterParts;
import biotech.core.industry.water.WaterLayout;
import biotech.core.industry.water.WaterPlan;
import biotech.core.industry.water.WaterTransfer;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.machine.AttendedJob;
import biotech.platform.gtnh.machine.AttendedJob.Step;
import biotech.platform.gtnh.persistence.FlytrapLedger;

/** The pool stages existing purified water. Its only downstream action is to precharge an empty EV cutter. */
public final class WaterStation {

    private static boolean busy;

    private final WorldServer world;
    private final EntityPlayerMP owner;
    private final NetHandlerPlayServer connection;
    private final UUID team;
    private final FlytrapLedger ledger;
    private final ItemStack hand;
    private final boolean paired, watching;
    private WaterLane[] observed;
    final WaterMount mount;

    private WaterStation(boolean paired, WorldServer world, int x, int y, int z, EntityPlayerMP owner, UUID team,
        FlytrapLedger ledger, WaterMount anchor) {
        this.paired = paired;
        this.world = world;
        this.owner = owner;
        connection = owner.playerNetServerHandler;
        this.team = team;
        this.ledger = ledger;
        hand = ItemStack.copyItemStack(owner.getHeldItem());
        watching = anchor != null;
        mount = watching ? anchor : new WaterMount(world, owner, x, y, z, paired);
    }

    public static boolean activate(String name, World world, int x, int y, int z, EntityPlayer actor, UUID team,
        FlytrapLedger ledger) {
        boolean paired = WaterParts.KIDNEY.equals(name);
        if (!paired && !WaterParts.POOL.equals(name)) return false;
        if (busy || !InteractionAccess.online(world, actor)) return true;
        busy = true;
        try {
            new WaterStation(paired, (WorldServer) world, x, y, z, (EntityPlayerMP) actor, team, ledger, null).use();
        } catch (RuntimeException | LinkageError failure) {
            LogManager.getLogger("biotech")
                .error("Water transfer at {},{},{} failed. Inspect both ends.", x, y, z, failure);
            if (InteractionAccess.online(world, actor)) actor.addChatMessage(text("review"));
        } finally {
            busy = false;
        }
        return true;
    }

    private boolean connected() {
        return InteractionAccess.online(world, owner) && owner.playerNetServerHandler == connection
            && connection.netManager != null
            && connection.netManager.isChannelOpen();
    }

    boolean allowed() {
        return connected() && !owner.capabilities.isCreativeMode
            && !owner.isSneaking()
            && owner.theItemInWorldManager.getGameType() == GameType.SURVIVAL
            && owner.openContainer == owner.inventoryContainer
            && owner.inventory.getItemStack() == null
            && owner.inventory.currentItem >= 0
            && owner.inventory.currentItem < 9
            && owner.inventory.mainInventory.length >= 36
            && owner.getHeldItem() == owner.inventory.mainInventory[owner.inventory.currentItem]
            && ItemStack.areItemStacksEqual(hand, owner.getHeldItem())
            && team != null
            && team.equals(FlytrapTile.teamOf(owner))
            && ledger != null
            && ledger.available()
            && ledger == FlytrapLedger.get(world)
            && team.equals(ledger.resolve(team))
            && (!watching || hand == null && mount.current() && !mount.occupied(paired) && idleUnchanged());
    }

    /** An unselected side must not change in a GT callback while the other side is being committed. */
    private boolean idleUnchanged() {
        if (observed != null) {
            for (WaterLane lane : observed) if (lane.amount == 0 && !lane.unchanged()) return false;
        }
        return true;
    }

    private static ChatComponentTranslation text(String id, Object... args) {
        return new ChatComponentTranslation("biotech.water." + id, args);
    }

    private void notice(String id, Object... args) {
        if (connected()) owner.addChatMessage(text(id, args));
    }

    private boolean holding(Item sample) {
        return hand != null && new ItemStack(sample).isItemEqual(hand)
            && !hand.hasTagCompound()
            && hand.stackSize >= 1
            && hand.stackSize <= Math.min(WaterPlan.MAX_TARGET, hand.getMaxStackSize());
    }

    private WaterLane[] lanes(Water grade) {
        return paired
            ? new WaterLane[] { new WaterLane(this, -WaterLayout.PITCH, Water.THREE),
                new WaterLane(this, WaterLayout.PITCH, Water.FOUR) }
            : new WaterLane[] { new WaterLane(this, 0, grade) };
    }

    /** Commission against the original hatches. The torch count never enters the water plan. */
    public static AttendedJob prepare(String name, WorldServer world, int x, int y, int z, EntityPlayerMP owner,
        UUID team, FlytrapLedger ledger) {
        boolean paired = WaterParts.KIDNEY.equals(name);
        if (busy || !paired && !WaterParts.POOL.equals(name) || !InteractionAccess.online(world, owner)) return null;
        busy = true;
        try {
            WaterStation first = new WaterStation(paired, world, x, y, z, owner, team, ledger, null);
            if (!first.allowed() || !first.holding(Item.getItemFromBlock(Blocks.redstone_torch))) return null;
            WaterMount anchor = first.mount;
            if (!anchor.check()) {
                first.notice("layout", anchor.fault);
                return null;
            }
            if (anchor.occupied(paired)) {
                first.notice("watch.overlap");
                return null;
            }
            WaterLane[] initial = first.lanes(null);
            for (WaterLane lane : initial) {
                if (lane.issue != null) {
                    first.notice(lane.issue);
                    return null;
                }
            }
            if (!first.allowed() || !anchor.check()) return null;
            for (WaterLane lane : initial) if (!lane.unchanged()) return null;
            Water grade = initial[0].grade;
            return () -> {
                if (busy) return Step.STOP;
                busy = true;
                try {
                    return new WaterStation(paired, world, x, y, z, owner, team, ledger, anchor).topUp(grade);
                } finally {
                    busy = false;
                }
            };
        } finally {
            busy = false;
        }
    }

    private Step topUp(Water grade) {
        if (!allowed() || !mount.check()) return Step.STOP;
        observed = lanes(grade);
        for (WaterLane lane : observed) {
            if (lane.issue != null) {
                notice(lane.issue);
                return Step.STOP;
            }
        }
        if (!mount.check() || !allowed()) return Step.STOP;
        Step result = WaterWatch.store(observed);
        if (result == Step.STOP) notice("watch.changed");
        return result;
    }

    private void use() {
        if (!allowed()) {
            notice("denied");
            return;
        }
        boolean report = holding(Items.paper);
        boolean feed = holding(Items.stick);
        if (hand != null && !report && !feed && !(paired && holding(Items.redstone))) {
            notice(paired ? "paired" : "local");
            return;
        }
        if (!mount.check()) {
            notice("layout", mount.fault);
            return;
        }

        WaterLane[] lanes = lanes(null);
        if (!report) {
            int target = hand == null || feed ? WaterPlan.DEFAULT_TARGET : hand.stackSize;
            int[] amounts = amounts(lanes, feed, target);
            List<WaterLane> selected = new ArrayList<>();
            for (int i = 0; i < lanes.length; i++) {
                if (lanes[i].prepare(feed, amounts[i])) selected.add(lanes[i]);
            }
            if (!selected.isEmpty() && !WaterTransfer.commit(selected.toArray(new WaterLane[0]))) {
                notice("changed");
                return;
            }
        }
        if (!allowed() || !mount.check()) return;
        for (int i = 0; i < lanes.length; i++) {
            WaterLane lane = lanes[i];
            ChatComponentTranslation label = text(!paired ? "solo" : i == 0 ? "west" : "east");
            if (lane.issue != null) notice("issue", label, text(lane.issue));
            else if (!report) notice(feed ? "sent" : "stored", label, lane.recipe.grade, lane.amount);
            if (lane.pool != null) {
                int source = lane.sourceAmount(), buffer = lane.bufferAmount();
                int cuts = buffer / lane.recipe.unit;
                notice(
                    "stock",
                    lane.recipe.grade,
                    source,
                    source / lane.recipe.unit,
                    buffer,
                    cuts,
                    paired ? Math.max(0, cuts - WaterPlan.RESERVE) : cuts);
            }
        }
    }

    private int[] amounts(WaterLane[] lanes, boolean feed, int target) {
        if (paired && !feed) return WaterPlan.balance(target, lanes[0].pool, lanes[1].pool);
        int[] amounts = new int[lanes.length];
        for (int i = 0; i < amounts.length; i++) {
            if (lanes[i].pool != null) amounts[i] = feed ? lanes[i].pool.feed(paired) : lanes[i].pool.store();
        }
        return amounts;
    }
}
