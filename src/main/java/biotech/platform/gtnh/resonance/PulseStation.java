package biotech.platform.gtnh.resonance;

import static biotech.content.gtnh.resonance.PulseRecipes.ARM;
import static biotech.content.gtnh.resonance.PulseRecipes.GARDEN;
import static biotech.content.gtnh.resonance.PulseRecipes.HEART;
import static biotech.content.gtnh.resonance.PulseRecipes.TICKS;

import java.lang.ref.WeakReference;
import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import biotech.content.gtnh.resonance.PulseRecipes;
import biotech.core.power.ResonanceBranch;
import biotech.core.structure.ResonanceShape;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.platform.gtnh.platinum.PlatinumGarden;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;

/** A short-lived permission shared by one or two local hubs. Each hub still owns its order and meter. */
public final class PulseStation {

    private static final ResonanceShape[] COLUMN = ResonanceShape.values();
    private static boolean handling;
    private final World world;
    private final int x, y, z;
    private final UUID team;
    private final WeakReference<EntityPlayerMP> operator;
    private final long start;
    private final Arm[] arms;
    final int speed;
    final long limit;

    private static final class Arm {

        final ResonanceTile hub;
        final ResonanceLink link;
        final MTEHatchEnergy hatch;

        Arm(ResonanceTile hub, ResonanceLink link, MTEHatchEnergy hatch) {
            this.hub = hub;
            this.link = link;
            this.hatch = hatch;
        }
    }

    private PulseStation(World world, int x, int y, int z, UUID team, EntityPlayerMP player, boolean pair) {
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.team = team;
        operator = new WeakReference<>(player);
        start = world.getTotalWorldTime();
        arms = new Arm[pair ? 2 : 1];
        speed = pair ? PulseRecipes.GARDEN_SPEED : PulseRecipes.HEART_SPEED;
        limit = pair ? PulseRecipes.GARDEN_LIMIT : PulseRecipes.HEART_LIMIT;
    }

    public static boolean activate(String name, World world, int x, int y, int z, EntityPlayer player, UUID team,
        FlytrapLedger ledger) {
        if (!HEART.equals(name) && !GARDEN.equals(name)) return false;
        if (handling || team == null || ledger == null) return true;
        handling = true;
        try {
            if (!InteractionAccess.online(world, player) || !team.equals(FlytrapTile.teamOf(player))
                || ledger != FlytrapLedger.get(world)
                || !ledger.available()
                || !InteractionAccess.editable(world, player, x, y, z)) return true;
            EntityPlayerMP actor = (EntityPlayerMP) player;
            new PulseStation(world, x, y, z, team, actor, GARDEN.equals(name)).use(actor);
        } finally {
            handling = false;
        }
        return true;
    }

    private void use(EntityPlayerMP actor) {
        ItemStack held = actor.getHeldItem();
        boolean stop = held != null && held.getItem() == Items.stick;
        if (held != null && !stop && held.getItem() != Items.paper) {
            say(actor, "help");
            return;
        }
        if (!connected(actor, false)) {
            say(actor, arms.length == 1 ? "heart" : "pair");
            return;
        }
        for (Arm arm : arms) {
            PulseStation live = arm.hub.pulse;
            if (live != null && (!live.live() || stop)) live.close();
        }
        if (held == null) {
            for (Arm arm : arms) {
                if (arm.hub.pulse != null) {
                    say(actor, "busy");
                    return;
                }
            }
            for (Arm arm : arms) arm.hub.pulse = this;
            say(actor, "start", speed, TICKS, limit);
        } else if (stop) {
            say(actor, "stop");
        } else {
            for (Arm arm : arms) {
                ResonanceBranch meter = arm.hub.meter();
                PulseStation active = arm.hub.pulse;
                say(
                    actor,
                    "meter",
                    arm.hub.xCoord,
                    active == null ? 0 : TICKS - (start - active.start),
                    active == null ? 2 : active.speed,
                    meter.steps,
                    meter.eu,
                    meter.vp);
            }
        }
    }

    private static void say(EntityPlayer player, String key, Object... args) {
        player.addChatMessage(new ChatComponentTranslation("biotech.pulse." + key, args));
    }

    private boolean station(int east, String name) {
        ItemStack station = Works.stack("biotech:" + name);
        return station != null && world.getBlock(east, y, z) == Block.getBlockFromItem(station.getItem())
            && world.getBlockMetadata(east, y, z) == station.getItemDamage();
    }

    /** Recheck both fixed columns and bind only the exact, already enabled devices. No scans or chunk tickets. */
    private boolean connected(EntityPlayerMP actor, boolean bound) {
        if ((z >> 4) != ((z - 1) >> 4) || (z >> 4) != ((z + 1) >> 4)
            || !InteractionAccess.editable(world, actor, x, y, z)
            || (arms.length == 2 && !station(x, GARDEN))) return false;
        for (int i = 0; i < arms.length; i++) {
            int east = arms.length == 1 ? x : x + (i == 0 ? -ARM : ARM);
            if ((east >> 4) != (x >> 4) || !InteractionAccess.editable(world, actor, east, y, z)
                || !station(east, HEART)) return false;
            for (ResonanceShape part : COLUMN) {
                if (!InteractionAccess.editable(world, actor, east, y + part.dy, z - 1)) return false;
            }
            TileEntity tile = world.getTileEntity(east, y, z - 1);
            if (!(tile instanceof ResonanceTile)) return false;
            ResonanceTile hub = (ResonanceTile) tile;
            ResonanceLink link = hub.link(team);
            if (link == null
                || !link.processor.canInspect(actor, ForgeDirection.getOrientation(link.processor.getBlockMetadata())))
                return false;
            MTEHatchEnergy hatch = supply(actor, east);
            if (hatch == null) return false;
            if (bound) {
                Arm arm = arms[i];
                if (hub.pulse != this || hub != arm.hub || link != arm.link || hatch != arm.hatch) return false;
            } else arms[i] = new Arm(hub, link, hatch);
        }
        return arms.length == 1 || (arms[0].hatch != arms[1].hatch && arms[0].hub != arms[1].hub
            && !arms[0].link.processor.deviceId()
                .equals(arms[1].link.processor.deviceId()));
    }

    private MTEHatchEnergy supply(EntityPlayerMP actor, int east) {
        MTEHatchEnergy hatch = PlatinumGarden
            .port(world, east, y, z, actor, ForgeDirection.SOUTH, MTEHatchEnergy.class);
        if (hatch == null || hatch.getBaseMetaTileEntity()
            .getInputVoltage() != PulseRecipes.VOLTAGE
            || hatch.getBaseMetaTileEntity()
                .getInputAmperage() != 2)
            return null;
        return hatch;
    }

    boolean live() {
        long now = world.getTotalWorldTime();
        EntityPlayerMP actor = operator.get();
        return now >= start && now - start < TICKS
            && InteractionAccess.online(world, actor)
            && team.equals(FlytrapTile.teamOf(actor))
            && connected(actor, true);
    }

    /** The paying hub's receipt is unsettled until this final check, so do not ask it to open a new link. */
    boolean retains(ResonanceTile hub, MTEHatchEnergy source) {
        EntityPlayerMP actor = operator.get();
        return InteractionAccess.online(world, actor) && team.equals(FlytrapTile.teamOf(actor))
            && source == supply(actor, hub.xCoord);
    }

    MTEHatchEnergy source(ResonanceTile hub) {
        if (live()) {
            for (Arm arm : arms) if (arm.hub == hub) return arm.hatch;
        }
        close();
        return null;
    }

    void close() {
        for (Arm arm : arms) if (arm.hub.pulse == this) arm.hub.pulse = null;
    }

    /** Even same-tick replacement of a metadata-only heart or garden must revoke its old authorization. */
    public static void removed(World world, int x, int y, int z) {
        if (world.isRemote) return;
        for (int offset = -ARM; offset <= ARM; offset += ARM) {
            int east = x + offset;
            if (!world.blockExists(east, y, z - 1)) continue;
            TileEntity tile = world.getTileEntity(east, y, z - 1);
            if (tile instanceof ResonanceTile) {
                PulseStation active = ((ResonanceTile) tile).pulse;
                if (active != null && (active.x == x || east == x)) active.close();
            }
        }
    }
}
