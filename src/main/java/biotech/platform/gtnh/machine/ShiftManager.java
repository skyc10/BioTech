package biotech.platform.gtnh.machine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings.GameType;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.event.world.WorldEvent;

import org.apache.logging.log4j.LogManager;

import biotech.core.industry.AttendedShift;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.WorkshopShifts;
import biotech.platform.gtnh.construction.SitePorts;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent.PlayerChangedDimensionEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent.PlayerLoggedOutEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent.PlayerRespawnEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** Server-thread only. A ticket owns no inventory, future outputs, or authority beyond one live session. */
public final class ShiftManager {

    private static final int CAPACITY = 128;
    private static final Set<Ticket> ACTIVE = new LinkedHashSet<>();
    private static final Map<EntityPlayerMP, Press> PRESSES = new IdentityHashMap<>();
    private static boolean registered, handling, checking;
    private static Ticket running;
    // Keep old chat buttons distinct across integrated-server restarts. This is never a game clock or permission.
    private static long serial = System.currentTimeMillis();

    private ShiftManager() {}

    public static void register() {
        if (registered) return;
        ShiftManager handler = new ShiftManager();
        MinecraftForge.EVENT_BUS.register(handler);
        FMLCommonHandler.instance()
            .bus()
            .register(handler);
        registered = true;
    }

    public static void stop() {
        ACTIVE.clear();
        PRESSES.clear();
    }

    static boolean canWatch(EntityPlayerMP actor) {
        return !handling && actor != null
            && InteractionAccess.online(actor.worldObj, actor)
            && actor.playerNetServerHandler.netManager != null
            && actor.playerNetServerHandler.netManager.isChannelOpen();
    }

    /** Detached, read-only chat data. Do not retain the player, station or machine in a command. */
    static final class Watch {

        final String number, name, state;
        final int x, y, z, sent, limit, remaining;

        private Watch(Ticket ticket, int remaining) {
            number = ticket.number;
            name = ticket.name;
            x = ticket.site.x;
            y = ticket.site.y;
            z = ticket.site.z;
            sent = ticket.budget.sent();
            limit = ticket.budget.limit;
            this.remaining = remaining;
            state = !free(ticket.owner) || ticket.owner.getHeldItem() != null ? "paused"
                : ticket.waiting ? "waiting" : "ready";
        }
    }

    static List<Watch> watches(EntityPlayerMP actor) {
        if (!canWatch(actor)) return Collections.emptyList();
        handling = true;
        try {
            List<Watch> result = new ArrayList<>();
            for (Ticket ticket : ACTIVE.toArray(new Ticket[ACTIVE.size()])) {
                if (ticket.owner != actor || !ACTIVE.contains(ticket) || !ticket.permitted()) continue;
                int left = ticket.budget.remaining(ticket.site.world.getTotalWorldTime());
                if (left > 0) result.add(new Watch(ticket, left));
            }
            return result;
        } finally {
            handling = false;
        }
    }

    /** Revocation never needs a machine callback, a torch or access to anyone else's inventory. */
    static int cancel(EntityPlayerMP actor, String target) {
        if (!canWatch(actor)) return 0;
        handling = true;
        try {
            UUID identity = actor.getUniqueID();
            NetHandlerPlayServer connection = actor.playerNetServerHandler;
            int before = ACTIVE.size();
            ACTIVE.removeIf(
                ticket -> ticket.owner == actor && ticket.connection == connection
                    && ticket.identity.equals(identity)
                    && ticket.site.world == actor.worldObj
                    && ("all".equals(target) || ticket.number.equals(target)));
            return before - ACTIVE.size();
        } finally {
            handling = false;
        }
    }

    /** Final guard for station transactions, including after synchronous GT inventory callbacks. */
    public static boolean current(World world, int x, int y, int z, EntityPlayerMP owner) {
        Ticket ticket = running;
        if (ticket == null || checking
            || ticket.owner != owner
            || !ticket.site.at(world, x, y, z)
            || !ACTIVE.contains(ticket)) return false;
        checking = true;
        try {
            if (ticket.permitted() && free(owner)
                && owner.getHeldItem() == null
                && world.getTotalWorldTime() == ticket.attempt
                && ACTIVE.contains(ticket)) return true;
            ACTIVE.remove(ticket);
            return false;
        } finally {
            checking = false;
        }
    }

    /** Server-thread conflict check only. This includes the ticket being prepared and never grants access. */
    public static boolean active(World world, int x, int y, int z) {
        for (Ticket ticket : ACTIVE) if (ticket.site.at(world, x, y, z)) return true;
        return false;
    }

    /** A metadata-only console can be replaced by an identical block in one tick. Revoke synchronously. */
    public static void removed(World world, int x, int y, int z) {
        if (world.isRemote) return;
        ACTIVE.removeIf(
            ticket -> ticket.site.world == world
                && WorkshopShifts.dependsOn(ticket.name, x - ticket.site.x, y - ticket.site.y, z - ticket.site.z));
    }

    @SubscribeEvent
    public void unload(ChunkEvent.Unload event) {
        if (event.world.isRemote) return;
        Chunk chunk = event.getChunk();
        ACTIVE.removeIf(ticket -> ticket.chunk == chunk);
        PRESSES.values()
            .removeIf(
                site -> site.world == event.world && (site.x >> 4) == chunk.xPosition
                    && (site.z >> 4) == chunk.zPosition);
    }

    @SubscribeEvent
    public void close(WorldEvent.Unload event) {
        if (event.world.isRemote) return;
        ACTIVE.removeIf(ticket -> ticket.site.world == event.world);
        PRESSES.values()
            .removeIf(site -> site.world == event.world);
    }

    @SubscribeEvent
    public void logout(PlayerLoggedOutEvent event) {
        leave(event.player);
    }

    @SubscribeEvent
    public void travel(PlayerChangedDimensionEvent event) {
        leave(event.player);
    }

    @SubscribeEvent
    public void respawn(PlayerRespawnEvent event) {
        leave(event.player);
    }

    private static void leave(EntityPlayer player) {
        if (!(player instanceof EntityPlayerMP)) return;
        NetHandlerPlayServer connection = ((EntityPlayerMP) player).playerNetServerHandler;
        ACTIVE.removeIf(ticket -> ticket.owner == player || ticket.connection == connection);
        PRESSES.keySet()
            .removeIf(actor -> actor == player || actor.playerNetServerHandler == connection);
    }

    private static final class Press {

        final WorldServer world;
        final int x, y, z;
        final long tick;

        Press(WorldServer world, int x, int y, int z) {
            this.world = world;
            this.x = x;
            this.y = y;
            this.z = z;
            tick = world.getTotalWorldTime();
        }

        boolean at(World other, int px, int py, int pz) {
            return world == other && x == px && y == py && z == pz;
        }

        Chunk loaded() {
            long key = ChunkCoordIntPair.chunkXZ2Int(x >> 4, z >> 4);
            return (Chunk) world.theChunkProviderServer.loadedChunkHashMap.getValueByKey(key);
        }
    }

    private static int torches(ItemStack stack) {
        return stack != null && stack.getItem() == Item.getItemFromBlock(Blocks.redstone_torch)
            && stack.getItemDamage() == 0
            && !stack.hasTagCompound()
            && stack.stackSize > 0
            && stack.stackSize <= AttendedShift.MAX_REQUEST
            && stack.stackSize <= stack.getMaxStackSize() ? stack.stackSize : 0;
    }

    private static boolean free(EntityPlayerMP actor) {
        InventoryPlayer inventory = actor.inventory;
        return !actor.isSneaking() && !actor.isUsingItem()
            && actor.inventoryContainer != null
            && actor.openContainer == actor.inventoryContainer
            && inventory.getItemStack() == null
            && inventory.currentItem >= 0
            && inventory.currentItem < 9
            && inventory.mainInventory.length >= 36
            && inventory.mainInventory[inventory.currentItem] == actor.getHeldItem();
    }

    public static boolean toggle(String name, World world, int x, int y, int z, EntityPlayer player, UUID team,
        FlytrapLedger ledger, AttendedJob.Factory factory) {
        if (factory == null) return false;
        if (handling || !(world instanceof WorldServer) || world.isRemote || !(player instanceof EntityPlayerMP))
            return true;
        handling = true;
        try {
            EntityPlayerMP owner = (EntityPlayerMP) player;
            if (!InteractionAccess.online(world, owner) || !free(owner) || team == null || ledger == null) return true;
            ItemStack hand = owner.getHeldItem();
            int limit = torches(hand);
            if (limit == 0) return false;
            Press site = new Press((WorldServer) world, x, y, z);
            if (site.tick < 0) return true;
            Press previous = PRESSES.put(owner, site);
            if (previous != null && previous.at(world, x, y, z) && AttendedShift.repeat(previous.tick, site.tick))
                return true;

            int count = 0;
            for (Ticket ticket : ACTIVE) {
                if (ticket.site.at(world, x, y, z)) {
                    if (ticket.owner == owner && ticket.connection == owner.playerNetServerHandler) {
                        ticket.end("cancel");
                    } else if (InteractionAccess.editable(world, owner, x, y, z)) notice(owner, "busy");
                    return true;
                }
                if (ticket.identity.equals(owner.getUniqueID())) count++;
            }
            if (count >= AttendedShift.MAX_ACTIVE) notice(owner, "limit", AttendedShift.MAX_ACTIVE);
            else if (ACTIVE.size() >= CAPACITY) notice(owner, "full");
            else new Ticket(site, name, owner, team, ledger, limit).open(factory, hand);
        } catch (RuntimeException | LinkageError error) {
            failed(world, (EntityPlayerMP) player, x, y, z, error);
        } finally {
            handling = false;
        }
        return true;
    }

    private static void notice(EntityPlayerMP owner, String key, Object... args) {
        ChatComponentTranslation line = new ChatComponentTranslation("biotech.shift." + key, args);
        if ("start".equals(key) || "wait".equals(key)) line.appendText(" ")
            .appendSibling(WatchCommand.open());
        owner.addChatMessage(line);
    }

    private static void failed(World world, EntityPlayerMP owner, int x, int y, int z, Throwable error) {
        try {
            if (InteractionAccess.online(world, owner)) notice(owner, "fault", x, y, z);
        } catch (RuntimeException | LinkageError notification) {
            if (notification != error) error.addSuppressed(notification);
        }
        LogManager.getLogger("biotech")
            .error("Shift stopped at {},{},{}", x, y, z, error);
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || handling || (ACTIVE.isEmpty() && PRESSES.isEmpty())) return;
        handling = true;
        try {
            PRESSES.values()
                .removeIf(site -> !AttendedShift.repeat(site.tick, site.world.getTotalWorldTime()));
            // A station callback can unload a chunk, disconnect a player or break another queued console.
            for (Ticket ticket : ACTIVE.toArray(new Ticket[ACTIVE.size()])) {
                if (!ACTIVE.contains(ticket)) continue;
                try {
                    ticket.tick();
                } catch (RuntimeException | LinkageError error) {
                    ACTIVE.remove(ticket);
                    Press site = ticket.site;
                    failed(site.world, ticket.owner, site.x, site.y, site.z, error);
                }
            }
        } finally {
            handling = false;
        }
    }

    private static final class Ticket {

        final String number = Long.toString(++serial);
        final Press site;
        final String name;
        final EntityPlayerMP owner;
        final NetHandlerPlayServer connection;
        final UUID identity, team;
        final FlytrapLedger ledger;
        final Chunk chunk;
        final ChunkPosition local;
        final Block block;
        final int meta;
        final AttendedShift budget;
        AttendedJob job;
        long attempt;
        boolean warned, waiting;

        Ticket(Press site, String name, EntityPlayerMP owner, UUID team, FlytrapLedger ledger, int limit) {
            this.site = site;
            this.name = name;
            this.owner = owner;
            this.team = team;
            this.ledger = ledger;
            connection = owner.playerNetServerHandler;
            identity = owner.getUniqueID();
            chunk = site.loaded();
            local = new ChunkPosition(site.x & 15, site.y, site.z & 15);
            ItemStack expected = Works.stack("biotech:" + name);
            block = expected == null ? null : Block.getBlockFromItem(expected.getItem());
            meta = expected == null ? -1 : expected.getItemDamage();
            budget = new AttendedShift(site.tick, limit);
        }

        boolean connected() {
            return owner.playerNetServerHandler == connection && connection.netManager.isChannelOpen()
                && identity.equals(owner.getUniqueID())
                && InteractionAccess.online(site.world, owner);
        }

        boolean permitted() {
            if (!connected() || owner.theItemInWorldManager.getGameType() != GameType.SURVIVAL
                || owner.capabilities.isCreativeMode
                || owner.isPlayerSleeping()
                || block == null
                || chunk == null) return false;
            WorldServer world = site.world;
            int x = site.x, y = site.y, z = site.z;
            double reach = Math.min(8, owner.theItemInWorldManager.getBlockReachDistance());
            return reach > 0 && owner.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) <= reach * reach
                && team.equals(FlytrapTile.teamOf(owner))
                && ledger == FlytrapLedger.get(world)
                && ledger.available()
                && team.equals(ledger.resolve(team))
                && y >= 0
                && y < Math.min(256, world.getActualHeight())
                && site.loaded() == chunk
                && chunk.isChunkLoaded
                && chunk.worldObj == world
                && chunk.xPosition == (x >> 4)
                && chunk.zPosition == (z >> 4)
                && InteractionAccess.editable(world, owner, x, y, z)
                && !SitePorts.locked(world, x, y, z)
                && !chunk.chunkTileEntityMap.containsKey(local)
                && chunk.getBlock(x & 15, y, z & 15) == block
                && chunk.getBlockMetadata(x & 15, y, z & 15) == meta
                && ACTIVE.contains(this);
        }

        void open(AttendedJob.Factory factory, ItemStack hand) {
            int slot = owner.inventory.currentItem;
            // Reserve before validation so a break or logout during an inspection cannot revive the ticket.
            ACTIVE.add(this);
            boolean accepted = false;
            try {
                if (permitted()) job = factory.prepare(name, site.world, site.x, site.y, site.z, owner, team, ledger);
                if (job == null || !permitted()
                    || !free(owner)
                    || owner.inventory.currentItem != slot
                    || hand != owner.getHeldItem()
                    || torches(hand) != budget.limit
                    || site.world.getTotalWorldTime() != site.tick
                    || !ACTIVE.contains(this)) {
                    end("setup");
                    return;
                }
                report("start");
                accepted = true;
            } finally {
                if (!accepted) ACTIVE.remove(this);
            }
        }

        void tick() {
            if (!permitted()) {
                end("stop");
                return;
            }
            boolean ready = free(owner) && owner.getHeldItem() == null;
            attempt = site.world.getTotalWorldTime();
            AttendedShift.Turn turn = budget.poll(attempt, ready);
            if (turn == AttendedShift.Turn.EXPIRED) {
                end("expired");
                return;
            }
            if (turn != AttendedShift.Turn.DUE || !ACTIVE.contains(this)) return;
            AttendedJob.Step result;
            running = this;
            try {
                result = job.tryOnce();
            } finally {
                running = null;
            }
            boolean complete = budget.finish(result == AttendedJob.Step.SENT);
            if (!ACTIVE.contains(this)) return;
            waiting = result == AttendedJob.Step.WAIT;
            if (complete || result == AttendedJob.Step.DONE) end("done");
            else if (result == null || result == AttendedJob.Step.STOP) end("stop");
            else if (waiting && !warned) {
                warned = true;
                report("wait");
            }
        }

        void end(String key) {
            if (ACTIVE.remove(this)) report(key);
        }

        void report(String key) {
            if (!connected()) return;
            notice(
                owner,
                key,
                new ChatComponentTranslation("tile.biotech." + name + ".name"),
                site.x,
                site.y,
                site.z,
                budget.sent(),
                budget.limit);
        }
    }
}
