package biotech.platform.gtnh.archipelago;

import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.WEST;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;

import org.apache.logging.log4j.LogManager;

import biotech.content.gtnh.archipelago.FreightRecipes;
import biotech.content.gtnh.archipelago.PearlRecipes;
import biotech.content.plan.Era;
import biotech.core.campaign.Progression.Proof;
import biotech.core.industry.archipelago.FreightWindow;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.construction.SitePorts;
import biotech.platform.gtnh.lunar.LunarStation;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.platform.gtnh.platinum.BusPlan;
import biotech.platform.gtnh.platinum.PlatinumGarden;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;

/** A local ferry carries sealed refit kits only. No vessel, off-world ticket or virtual material account. */
public final class FreightStation {

    private static final String ID = "biotech:" + FreightRecipes.GATE;
    private static final Map<NetHandlerPlayServer, Call> CALLS = new WeakHashMap<>();
    private static boolean busy;

    private final WorldServer world;
    private final ChunkCoordinates here;
    private final EntityPlayerMP owner;
    private final NetHandlerPlayServer connection;
    private final UUID team;
    private final FlytrapLedger ledger;

    private FreightStation(WorldServer world, int x, int y, int z, EntityPlayerMP owner, UUID team,
        FlytrapLedger ledger) {
        this.world = world;
        here = new ChunkCoordinates(x, y, z);
        this.owner = owner;
        connection = owner.playerNetServerHandler;
        this.team = team;
        this.ledger = ledger;
    }

    /** No pending call keeps an unloaded chunk or a logged-out player alive. */
    private static final class Call {

        final WeakReference<EntityPlayerMP> pilot;
        final UUID team;
        final WeakReference<Chunk> chunk;
        final ChunkCoordinates from;
        final WeakReference<MTEHatchInputBus> supply;
        final FreightLoad load;
        ChunkCoordinates to;
        WeakReference<MTEHatchOutputBus> receiver;

        Call(FreightStation origin, Chunk chunk, MTEHatchInputBus supply, FreightLoad load) {
            pilot = new WeakReference<>(origin.owner);
            team = origin.team;
            this.chunk = new WeakReference<>(chunk);
            from = origin.here;
            this.supply = new WeakReference<>(supply);
            this.load = load;
        }

        boolean removed(World world, ChunkCoordinates at) {
            Chunk current = chunk.get();
            return current == null || current.worldObj == world && (at.equals(from) || at.equals(to));
        }
    }

    private Chunk loaded() {
        long key = ChunkCoordIntPair.chunkXZ2Int(here.posX >> 4, here.posZ >> 4);
        Chunk chunk = (Chunk) world.theChunkProviderServer.loadedChunkHashMap.getValueByKey(key);
        return chunk != null && chunk.worldObj == world && chunk.isChunkLoaded ? chunk : null;
    }

    /** Works blocks have no tile identity, so a replacement at identical coordinates cancels both approvals. */
    public static void removed(World world, int x, int y, int z) {
        if (world.isRemote || CALLS.isEmpty()) return;
        ChunkCoordinates at = new ChunkCoordinates(x, y, z);
        CALLS.values()
            .removeIf(call -> call.removed(world, at));
    }

    public static boolean activate(String name, World world, int x, int y, int z, EntityPlayer player, UUID team,
        FlytrapLedger ledger) {
        if (!FreightRecipes.GATE.equals(name)) return false;
        if (busy || world.isRemote || !(world instanceof WorldServer) || !(player instanceof EntityPlayerMP))
            return true;
        busy = true;
        FreightStation station = new FreightStation(
            (WorldServer) world,
            x,
            y,
            z,
            (EntityPlayerMP) player,
            team,
            ledger);
        try {
            station.use();
        } catch (RuntimeException | LinkageError failure) {
            CALLS.remove(station.connection);
            LogManager.getLogger("biotech")
                .error("Local freight stopped at {},{},{}. Inspect both buses.", x, y, z, failure);
            station.notice("review");
        } finally {
            busy = false;
        }
        return true;
    }

    private boolean allowed() {
        return owner.playerNetServerHandler == connection
            && TwinPearls.allowed(ID, world, here.posX, here.posY, here.posZ, owner, team, ledger)
            && !SitePorts.locked(world, here.posX, here.posY, here.posZ);
    }

    private boolean home() {
        Proof local = ledger.projectEvidence(team, Era.UHV);
        Proof rebuilt = ledger.projectEvidence(team, Era.UEV);
        return local != null && Era.UHV.machine.equals(local.source)
            && rebuilt != null
            && Era.UEV.machine.equals(rebuilt.source)
            && LunarStation.homeKey(world, team) != null;
    }

    private void use() {
        Chunk chunk = loaded();
        if (chunk == null || !allowed()) {
            notice("denied");
            return;
        }
        ItemStack held = owner.getHeldItem();
        if (held != null && held.getItem() == Items.stick) {
            notice(CALLS.remove(connection) == null ? "hint" : "cancel");
            return;
        }
        if (!home()) {
            notice("home");
            return;
        }
        long now = world.getTotalWorldTime();
        Call call = CALLS.get(connection);
        if (call != null && (call.pilot.get() != owner || !call.team.equals(team)
            || call.chunk.get() == null
            || call.load.window.remaining(now) < 0)) {
            CALLS.remove(connection);
            call = null;
        }
        if (held != null) {
            if (held.getItem() != Items.paper || held.getItemDamage() != 0
                || held.hasTagCompound()
                || held.stackSize < 1
                || held.stackSize > FreightWindow.CAPACITY) {
                notice("selector", FreightWindow.CAPACITY);
            } else if (call != null) notice("pending", call.load.window.kits);
            else offer(chunk, held.stackSize, now);
        } else if (call == null) notice("hint");
        else receive(call, chunk, now);
    }

    private MTEHatchInputBus supply(ChunkCoordinates from) {
        return PlatinumGarden.port(world, from.posX, from.posY, from.posZ, owner, WEST, MTEHatchInputBus.class);
    }

    private MTEHatchOutputBus receiver() {
        return PlatinumGarden.port(world, here.posX, here.posY, here.posZ, owner, EAST, MTEHatchOutputBus.class);
    }

    private static boolean readable(MTEHatchInputBus supply, int slot) {
        ItemStack kit = supply.getStackInSlot(slot);
        return supply.isValidSlot(slot) && kit != null
            && kit.stackSize == 1
            && supply.getBaseMetaTileEntity()
                .canExtractItem(slot, kit, WEST.ordinal());
    }

    private void offer(Chunk chunk, int kits, long now) {
        if ((here.posX & 15) == 0) {
            notice("range", FreightWindow.RANGE);
            return;
        }
        MTEHatchInputBus source = supply(here);
        if (source == null || source.getStackInSlot(source.getCircuitSlot()) != null) {
            notice("source");
            return;
        }
        FreightWindow window = new FreightWindow(kits, now);
        FreightLoad load = FreightLoad.select(window, source, i -> readable(source, i), PearlRecipes.frame());
        if (load == null) {
            notice("stock", kits);
            return;
        }
        CALLS.put(connection, new Call(this, chunk, source, load));
        notice("booked", kits, FreightWindow.DELAY / 20, FreightWindow.EXPIRES / 20);
    }

    private void receive(Call call, Chunk chunk, long now) {
        ChunkCoordinates from = call.from;
        if (chunk != call.chunk.get() || here.posY != from.posY
            || (here.posX & 15) == 15
            || !FreightWindow.inRange(here.posX - from.posX, here.posZ - from.posZ)) {
            notice("range", FreightWindow.RANGE);
            return;
        }
        if (call.to != null && !here.equals(call.to)) {
            notice("bound", call.to.posX, call.to.posY, call.to.posZ);
            return;
        }
        MTEHatchOutputBus output = receiver();
        if (output == null || output.isLocked() || output.getLockedItem() != null) {
            notice("target");
            return;
        }
        if (call.to == null) {
            call.to = here;
            call.receiver = new WeakReference<>(output);
        }
        int remaining = call.load.window.remaining(now);
        if (remaining > 0) {
            notice("wait", (remaining + 19) / 20);
            return;
        }
        MTEHatchInputBus input = call.supply.get();
        if (input == null || !connected(call, chunk, input, output, now)) {
            notice("access");
            return;
        }
        FreightLoad.Status status = call.load.deliver(
            now,
            new BusPlan(input, i -> readable(input, i)),
            new BusPlan(output, output::isValidSlot),
            (i, piece) -> output.getStackSizeLimit(i, piece),
            () -> connected(call, chunk, input, output, now));
        switch (status) {
            case SENT:
                CALLS.remove(connection);
                notice("received", call.load.window.kits);
                break;
            case FULL:
                notice("full", call.load.window.kits);
                break;
            default:
                CALLS.remove(connection);
                notice("changed");
        }
    }

    private boolean connected(Call call, Chunk chunk, MTEHatchInputBus input, MTEHatchOutputBus output, long now) {
        if (loaded() != chunk || call.chunk.get() != chunk
            || CALLS.get(connection) != call
            || world.getTotalWorldTime() != now
            || owner.getHeldItem() != null
            || !allowed()
            || !home()) return false;
        ChunkCoordinates from = call.from;
        ItemStack gate = Works.stack(ID);
        return gate != null && InteractionAccess.editable(world, owner, from.posX, from.posY, from.posZ)
            && !SitePorts.locked(world, from.posX, from.posY, from.posZ)
            && chunk.getBlock(from.posX & 15, from.posY, from.posZ & 15) == Block.getBlockFromItem(gate.getItem())
            && chunk.getBlockMetadata(from.posX & 15, from.posY, from.posZ & 15) == gate.getItemDamage()
            && !chunk.chunkTileEntityMap.containsKey(new ChunkPosition(from.posX & 15, from.posY, from.posZ & 15))
            && supply(from) == input
            && input.getStackInSlot(input.getCircuitSlot()) == null
            && call.receiver.get() == output
            && receiver() == output
            && !output.isLocked()
            && output.getLockedItem() == null
            && CALLS.get(connection) == call;
    }

    private void notice(String key, Object... args) {
        owner.addChatMessage(new ChatComponentTranslation("biotech.freight." + key, args));
    }
}
