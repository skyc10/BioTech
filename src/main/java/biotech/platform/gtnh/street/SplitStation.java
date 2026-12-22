package biotech.platform.gtnh.street;

import static biotech.content.gtnh.street.SplitMaterials.BED;
import static biotech.content.gtnh.street.SplitMaterials.NEST;
import static biotech.content.gtnh.street.SplitMaterials.PRISM;
import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.NORTH;
import static net.minecraftforge.common.util.ForgeDirection.SOUTH;
import static net.minecraftforge.common.util.ForgeDirection.WEST;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.ForgeDirection;

import org.apache.logging.log4j.LogManager;

import biotech.content.gtnh.street.SplitMaterials;
import biotech.core.farm.Crop;
import biotech.core.industry.street.SplitPlan;
import biotech.core.industry.street.SplitTap;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.machine.AttendedJob;
import biotech.platform.gtnh.machine.AttendedJob.Step;
import biotech.platform.gtnh.machine.ShiftManager;
import biotech.platform.gtnh.persistence.FlytrapLedger;

/** No inventory or queued rewards. Every request starts with the observed contents of the local buses. */
public final class SplitStation {

    private static final Map<EntityPlayer, SplitTap> TAPS = new WeakHashMap<>();
    private static boolean busy;
    private final String name;
    private final StreetPorts ports;
    private final UUID team;
    private final FlytrapLedger ledger;
    private final boolean rush;
    private SplitPlan plan;
    private ItemStack sample;
    private Crop crop;
    private int remaining;
    private ChatComponentTranslation reply;

    private SplitStation(String name, StreetPorts ports, UUID team, FlytrapLedger ledger, boolean rush) {
        this.name = name;
        this.ports = ports;
        this.team = team;
        this.ledger = ledger;
        this.rush = rush;
    }

    static boolean supports(String name) {
        return NEST.equals(name) || PRISM.equals(name) || BED.equals(name);
    }

    public static boolean activate(String name, World world, int x, int y, int z, EntityPlayer actor, UUID team,
        FlytrapLedger ledger) {
        if (!supports(name)) return false;
        if (busy || !InteractionAccess.online(world, actor)) return true;
        if (!TAPS.computeIfAbsent(actor, ignored -> new SplitTap())
            .accept(x, y, z, world.getTotalWorldTime())) return true;
        busy = true;
        try {
            ItemStack hand = actor.getHeldItem();
            if (hand != null && (BED.equals(name) || !SplitMaterials.plain(hand)
                || hand.getItem() != Items.paper
                || hand.getItemDamage() != 0)) {
                actor.addChatMessage(tr("hand." + name));
                return true;
            }
            boolean south = NEST.equals(name) && hand != null;
            StreetPorts ports = StreetPorts.open(
                name,
                world,
                x,
                y,
                z,
                actor,
                team,
                ledger,
                south ? new ForgeDirection[] { WEST, SOUTH } : new ForgeDirection[] { WEST, NORTH, EAST });
            if (ports == null) actor.addChatMessage(tr(south ? "south" : "ports"));
            else {
                SplitStation station = new SplitStation(name, ports, team, ledger, hand != null);
                station.send(null);
                actor.addChatMessage(station.reply);
            }
        } catch (RuntimeException failure) {
            LogManager.getLogger("biotech")
                .error("Street transfer stopped at {},{},{}", x, y, z, failure);
            actor.addChatMessage(tr("review"));
        } finally {
            busy = false;
        }
        return true;
    }

    /** Only the ordinary empty-hand routes may be commissioned. Inspecting a torch never stages a transfer. */
    public static AttendedJob prepare(String name, WorldServer world, int x, int y, int z, EntityPlayerMP owner,
        UUID team, FlytrapLedger ledger) {
        if (busy || !supports(name) || !InteractionAccess.online(world, owner)) return null;
        busy = true;
        try {
            ItemStack torch = owner.getHeldItem();
            if (!SplitMaterials.plain(torch) || !new ItemStack(Blocks.redstone_torch).isItemEqual(torch)) return null;
            StreetPorts first = StreetPorts.open(name, world, x, y, z, owner, team, ledger, WEST, NORTH, EAST);
            if (first == null) return null;
            SplitWatch watch = new SplitWatch(first.anchor());
            SplitStation station = new SplitStation(name, first, team, ledger, false);
            Step check = station.inspect(watch);
            if (!first.valid()) return null;
            if (check == Step.STOP) {
                owner.addChatMessage(station.reply);
                return null;
            }
            return () -> {
                if (busy || !ShiftManager.current(world, x, y, z, owner)) return Step.STOP;
                busy = true;
                try {
                    StreetPorts now = StreetPorts.open(name, world, x, y, z, owner, team, ledger, WEST, NORTH, EAST);
                    if (!watch.current(now) || !now.valid()) return Step.STOP;
                    return new SplitStation(name, now, team, ledger, false).send(watch);
                } finally {
                    busy = false;
                }
            };
        } finally {
            busy = false;
        }
    }

    /** A null result means the plan is ready. Commissioning stops here, with every slot untouched. */
    private Step inspect(SplitWatch watch) {
        boolean combine = PRISM.equals(name), propagate = BED.equals(name);
        SplitStock west = SplitStock.read(ports.contents(WEST));
        SplitStock north = combine ? SplitStock.read(ports.contents(NORTH)) : null;
        if (west == null || combine && north == null) return result(Step.STOP, "mixed");
        sample = combine && west.total == 0 ? north.sample : west.sample;
        if (sample == null) return result(Step.WAIT, "empty." + name);
        if (!SplitMaterials.accepts(name, sample)) return result(Step.STOP, "material." + name);
        if (combine && !north.compatible(sample)) return result(Step.STOP, "mixed");
        if (ports.count(WEST, sample) != west.total || combine && ports.count(NORTH, sample) != north.total)
            return result(Step.STOP, "blocked");
        if (propagate) {
            crop = SplitMaterials.crop(sample);
            if (crop == null || !ledger.registered(team, crop)) return result(Step.STOP, "register");
            if (!ledger.harvested(team, crop.species)) return result(Step.STOP, "harvest");
        }
        if (watch != null && !watch.accepts(sample)) return result(Step.STOP, "changed");

        if (combine) plan = SplitPlan.combine(west.total, north.total, room(EAST, sample), rush);
        else if (rush) plan = SplitPlan.express(west.total, room(SOUTH, sample));
        else plan = SplitPlan.divide(west.total, room(NORTH, sample), room(EAST, sample), propagate);
        switch (plan.status) {
            case SHORT:
                return result(Step.WAIT, "short." + name, plan.missing);
            case BUSY:
                return result(Step.WAIT, combine ? "busy.east" : rush ? "busy.south" : "busy.branches");
            case INVALID:
                return result(Step.STOP, "mixed");
            case BLOCKED:
                return result(Step.WAIT, "blocked");
            case READY:
                remaining = west.total - plan.westTaken;
                return null;
            default:
                return result(Step.STOP, "changed");
        }
    }

    private Step send(SplitWatch watch) {
        Step blocked = inspect(watch);
        if (blocked != null) return blocked;
        if (watch != null) {
            if (rush || !watch.current(ports)) return Step.STOP;
            if (!SplitWatch.ready(ports, TAPS.get(ports.actor))) return Step.WAIT;
        }
        if (!stage(plan, sample, ports::move)) return result(Step.STOP, "blocked");
        // The same commit validates both sides of each write and records one plaque visit after settlement.
        if (!ports.commit(
            () -> (watch == null || watch.current(ports))
                && (crop == null || ledger.registered(team, crop) && ledger.harvested(team, crop.species))))
            return result(Step.STOP, "changed");
        if (watch != null) {
            TAPS.computeIfAbsent(ports.actor, ignored -> new SplitTap())
                .accept(ports.x, ports.y, ports.z, ports.world.getTotalWorldTime());
            return Step.SENT;
        }
        if (PRISM.equals(name)) return result(Step.SENT, "joined", plan.westTaken, plan.northTaken, plan.eastSent);
        if (rush) return result(Step.SENT, "express", plan.southSent, remaining);
        return result(Step.SENT, "divided", plan.northSent, plan.eastSent, remaining);
    }

    private Step result(Step step, String key, Object... args) {
        reply = tr(key, args);
        return step;
    }

    private int room(ForgeDirection side, ItemStack sample) {
        ItemStack[] slots = ports.contents(side);
        if (slots == null) return SplitPlan.INVALID_ROOM;
        if (BED.equals(name)) {
            SplitStock seeds = SplitStock.read(slots);
            if (seeds == null || !seeds.compatible(sample)) return SplitPlan.INVALID_ROOM;
        }
        for (ItemStack item : slots) if (item != null) return SplitPlan.OCCUPIED;
        return Math.max(0, ports.room(side, sample));
    }

    @FunctionalInterface
    interface Move {

        boolean stage(ForgeDirection from, ForgeDirection to, ItemStack sample, int amount);
    }

    /** A rejected second leg discards the whole proposal. All material taken from north goes east. */
    static boolean stage(SplitPlan plan, ItemStack sample, Move move) {
        int westToEast = plan.eastSent - plan.northTaken;
        return plan.status == SplitPlan.Status.READY
            && (plan.northSent == 0 || move.stage(WEST, NORTH, sample, plan.northSent))
            && (westToEast == 0 || move.stage(WEST, EAST, sample, westToEast))
            && (plan.northTaken == 0 || move.stage(NORTH, EAST, sample, plan.northTaken))
            && (plan.southSent == 0 || move.stage(WEST, SOUTH, sample, plan.southSent));
    }

    private static ChatComponentTranslation tr(String key, Object... args) {
        return new ChatComponentTranslation("biotech.split." + key, args);
    }
}
