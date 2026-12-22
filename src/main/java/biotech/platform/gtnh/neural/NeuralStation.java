package biotech.platform.gtnh.neural;

import static biotech.content.gtnh.neural.NeuralLayout.CAD;
import static biotech.content.gtnh.neural.NeuralLayout.EYE;
import static biotech.content.gtnh.neural.NeuralLayout.HIVE;
import static biotech.content.gtnh.neural.NeuralLayout.NORTH;
import static biotech.content.gtnh.neural.NeuralLayout.SOUTH;

import java.lang.ref.WeakReference;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;

import org.apache.logging.log4j.LogManager;

import biotech.content.gtnh.corridor.CorridorParts;
import biotech.content.gtnh.neural.NeuralLayout;
import biotech.core.industry.corridor.CorridorSession.Window;
import biotech.core.industry.neural.NeuralPolicy;
import biotech.core.industry.neural.NeuralPolicy.Difference;
import biotech.platform.gtnh.BioTech;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.corridor.CorridorTile;
import biotech.platform.gtnh.corridor.NeuralAccess;
import biotech.platform.gtnh.machine.AttendedJob;
import biotech.platform.gtnh.machine.AttendedJob.Step;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.platform.gtnh.platinum.BusPlan;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;

/** Manual and attended dispatch into two real sorters. No background scan, simulated production or shared output. */
public final class NeuralStation {

    private static final Map<EntityPlayerMP, Preview> PREVIEWS = new WeakHashMap<>();
    private static boolean busy;
    private final NeuralSite site;

    private NeuralStation(NeuralSite site) {
        this.site = site;
    }

    /** A torch can delegate supply only. Never use the manual click path to sign, cancel or preview work. */
    public static AttendedJob prepare(String name, WorldServer world, int x, int y, int z, EntityPlayerMP owner,
        UUID team, FlytrapLedger ledger) {
        if (!HIVE.name.equals(name) || busy || !InteractionAccess.online(world, owner)) return null;
        busy = true;
        try {
            NeuralSite site = new NeuralSite(HIVE, world, x, y, z, owner, team, ledger);
            if (!site.permitted() || !plain(site.held, Item.getItemFromBlock(Blocks.redstone_torch))) return null;
            HiveShift shift = HiveShift.open(site);
            if (shift == null) return null;
            // Capture the physical endpoints, not the initial click with the player's held stack.
            return () -> {
                if (busy || !InteractionAccess.online(world, owner)) return Step.STOP;
                busy = true;
                try {
                    if (owner.getHeldItem() != null || owner.isSneaking()
                        || owner.openContainer != owner.inventoryContainer) return Step.WAIT;
                    return shift.attempt(new NeuralSite(HIVE, world, x, y, z, owner, team, ledger));
                } finally {
                    busy = false;
                }
            };
        } finally {
            busy = false;
        }
    }

    public static boolean activate(String name, World world, int x, int y, int z, EntityPlayer player, UUID team,
        FlytrapLedger ledger) {
        NeuralLayout station = NeuralLayout.find(name);
        if (station == null) return false;
        Preview prior = station == CAD ? PREVIEWS.remove(player) : null;
        if (busy || !InteractionAccess.online(world, player)) return true;
        busy = true;
        try {
            NeuralSite site = new NeuralSite(
                station,
                (WorldServer) world,
                x,
                y,
                z,
                (EntityPlayerMP) player,
                team,
                ledger);
            NeuralStation routing = new NeuralStation(site);
            if (!site.permitted()) routing.say("denied");
            else if (station == CAD) routing.compare(prior);
            else if (site.held == null) routing.inspect(station == EYE);
            else if (station == EYE || !plain(site.held, Items.paper) && !plain(site.held, Items.book)) routing.hint();
            else {
                int first = plain(site.held, Items.paper) ? NORTH : SOUTH;
                routing.dispatch(first);
                // Independent jobs: the second sees only the real remainder of the first committed load.
                if (station == HIVE && site.permitted()) routing.dispatch(-first);
            }
        } catch (RuntimeException failure) {
            LogManager.getLogger(BioTech.ID)
                .error("Neural station stopped at {},{},{}", x, y, z, failure);
            player.addChatMessage(message("review"));
        } finally {
            busy = false;
        }
        return true;
    }

    private static boolean plain(ItemStack held, Item item) {
        return held != null && held.getItem() == item
            && !held.hasTagCompound()
            && held.getItemDamage() == 0
            && held.stackSize > 0
            && held.stackSize <= held.getMaxStackSize();
    }

    private void hint() {
        site.actor.addChatMessage(new ChatComponentTranslation("biotech.project." + site.station.name + ".hint"));
    }

    private static ChatComponentTranslation message(String key, Object... args) {
        return new ChatComponentTranslation("biotech.neural." + key, args);
    }

    private void say(String key, Object... args) {
        site.actor.addChatMessage(message(key, args));
    }

    private static ChatComponentTranslation rule(boolean paired) {
        return new ChatComponentTranslation("biotech.link.season." + (paired ? "pair" : "single"));
    }

    private static ChatComponentTranslation side(int lane) {
        return message(lane == NORTH ? "north" : "south");
    }

    private static ChatComponentTranslation status(Window view) {
        return new ChatComponentTranslation(
            "biotech.corridor.status." + view.status.name()
                .toLowerCase(Locale.ROOT));
    }

    private NeuralAccess read(CorridorTile sorter) {
        return sorter == null ? null : NeuralAccess.read(sorter, site.actor);
    }

    private void inspect(boolean details) {
        MTEHatchInputBus bus = site.stock();
        if (bus != null) {
            BusPlan available = NeuralAccess.extractable(bus);
            if (site.permitted() && site.stock() == bus && available.matches(false)) say(
                "stock",
                available.count(CorridorParts.material(false, 1)),
                available.count(CorridorParts.material(true, 1)));
        } else say("bus");
        inspect(NORTH, details);
        inspect(SOUTH, details);
        if (!details) hint();
    }

    private void inspect(int lane, boolean details) {
        NeuralAccess bench = site.permitted() ? read(site.sorter(lane)) : null;
        if (bench == null) {
            say("unavailable", side(lane));
            return;
        }
        Window view = bench.view;
        say("state", side(lane), rule(view.paired), status(view), view.pending, view.progress, view.duration);
        if (bench.request != null) say("demand", side(lane), bench.request.main, bench.request.small);
        if (details) {
            say("flow", side(lane), view.feed, view.fines, view.heldFeed, view.heldSmall, view.reference);
            say("output", side(lane), view.main, view.side, view.overflow, view.delivered, view.energy);
        }
    }

    private void dispatch(int lane) {
        CorridorTile sorter = site.sorter(lane);
        NeuralAccess bench = read(sorter);
        if (bench == null) {
            say("unavailable", side(lane));
            return;
        }
        if (bench.request == null) {
            say("idle", side(lane), status(bench.view), bench.view.pending);
            return;
        }
        MTEHatchInputBus bus = site.stock();
        if (bus == null) {
            say("bus");
            return;
        }
        MTEHatchEnergy power = site.supply(lane);
        if (power == null) {
            say("power", side(lane));
            return;
        }
        NeuralAccess.Result result = bench.send(
            bus,
            () -> site.permitted() && site.sorter(lane) == sorter && site.stock() == bus && site.supply(lane) == power);
        if (result == NeuralAccess.Result.CHANGED) say("changed", side(lane));
        else say(
            result == NeuralAccess.Result.SENT ? "sent" : "short",
            side(lane),
            bench.request.main,
            bench.request.small);
    }

    private void compare(Preview prior) {
        if (site.held != null && !plain(site.held, Items.paper)) {
            hint();
            return;
        }
        CorridorTile a = site.sorter(NORTH), b = site.sorter(SOUTH);
        NeuralAccess north = read(a), south = read(b);
        if (north == null || south == null || !site.permitted() || site.sorter(NORTH) != a || site.sorter(SOUTH) != b) {
            say("pair");
            return;
        }
        if (!NeuralPolicy.configurable(north.view) || !NeuralPolicy.configurable(south.view)) {
            say("occupied");
            return;
        }
        if (north.view.paired == south.view.paired) {
            say("same", rule(north.view.paired));
            return;
        }
        if (site.held == null) {
            Difference difference = north.compare(south, site.tick);
            if (difference == null) {
                say("pair");
                return;
            }
            PREVIEWS.put(site.actor, new Preview(site, difference));
            say("preview", rule(difference.before), rule(difference.after), CorridorParts.CONFIRM_TICKS);
        } else {
            NeuralAccess.Copy outcome = prior == null || !prior.current(site) ? NeuralAccess.Copy.STALE
                : north.copyTo(south, prior.difference, site.tick);
            if (outcome == NeuralAccess.Copy.APPLIED) say("applied", rule(north.view.paired));
            else say(outcome == NeuralAccess.Copy.STALE ? "stale" : "waiting");
        }
    }

    /** The detached comparison stores only a connection witness, team, placement markers and scalar settings. */
    private static final class Preview {

        private final WeakReference<Object> connection;
        private final UUID team;
        private final Difference difference;

        Preview(NeuralSite site, Difference difference) {
            connection = new WeakReference<>(site.actor.playerNetServerHandler);
            team = site.team;
            this.difference = difference;
        }

        boolean current(NeuralSite site) {
            return connection.get() == site.actor.playerNetServerHandler && team.equals(site.team);
        }
    }
}
