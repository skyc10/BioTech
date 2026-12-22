package biotech.platform.gtnh.swarm;

import static biotech.content.gtnh.swarm.SwarmRecipes.MAX_KITS;
import static biotech.content.gtnh.swarm.SwarmRecipes.RESERVATION_TICKS;
import static biotech.platform.gtnh.platinum.PlatinumGarden.port;
import static net.minecraftforge.common.util.ForgeDirection.DOWN;
import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.NORTH;
import static net.minecraftforge.common.util.ForgeDirection.SOUTH;
import static net.minecraftforge.common.util.ForgeDirection.WEST;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.event.world.WorldEvent;

import org.apache.logging.log4j.LogManager;

import biotech.content.gtnh.swarm.SwarmRecipes;
import biotech.content.gtnh.swarm.SwarmRecipes.Kit;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.construction.SitePorts;
import biotech.platform.gtnh.platinum.BusPlan;
import biotech.platform.gtnh.swarm.ShiftBook.Hold;
import biotech.platform.gtnh.swarm.SwarmDelivery.Outlet;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent.PlayerChangedDimensionEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent.PlayerLoggedOutEvent;
import gregtech.api.enums.TierEU;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;

/** Two real staging positions at the dispatch desk, one paid hand-off at the delivery desk two blocks south. */
public final class SwarmLine {

    private static final Map<World, ShiftBook> BOOKS = new IdentityHashMap<>();
    private static boolean serving;

    private SwarmLine() {}

    public static void register() {
        SwarmLine events = new SwarmLine();
        MinecraftForge.EVENT_BUS.register(events);
        FMLCommonHandler.instance()
            .bus()
            .register(events);
    }

    @SubscribeEvent
    public void logout(PlayerLoggedOutEvent event) {
        leave(event.player);
    }

    @SubscribeEvent
    public void travel(PlayerChangedDimensionEvent event) {
        leave(event.player);
    }

    private static void leave(EntityPlayer player) {
        if (!(player instanceof EntityPlayerMP)) return;
        Object connection = ((EntityPlayerMP) player).playerNetServerHandler;
        for (ShiftBook book : BOOKS.values()) book.disconnected(player.getUniqueID(), connection);
    }

    @SubscribeEvent
    public void unload(ChunkEvent.Unload event) {
        if (event.world.isRemote) return;
        ShiftBook book = BOOKS.get(event.world);
        if (book != null) book.unload(event.getChunk().xPosition, event.getChunk().zPosition);
    }

    @SubscribeEvent
    public void close(WorldEvent.Unload event) {
        if (!event.world.isRemote) BOOKS.remove(event.world);
    }

    /** Called even when a console is removed and replaced with an identical block at the same position. */
    public static void removed(World world, int x, int y, int z) {
        if (world.isRemote) return;
        ShiftBook book = BOOKS.get(world);
        if (book != null) book.removed(x, y, z);
    }

    public static UUID interact(World world, int x, int y, int z, EntityPlayer player, boolean deliver) {
        if (serving || !InteractionAccess.online(world, player)) return null;
        serving = true;
        try {
            EntityPlayerMP actor = (EntityPlayerMP) player;
            if (!using(world, x, y, z, actor, deliver)) return null;
            UUID team = FlytrapTile.teamOf(player);
            if (team == null) return null;
            int lineZ = deliver ? z - 2 : z;
            if ((x & 15) == 0 || (x & 15) == 15 || (lineZ & 15) == 0 || (lineZ & 15) > 12)
                return notice(player, "chunk");
            return handle(world, x, y, lineZ, actor, team, deliver);
        } catch (RuntimeException | LinkageError error) {
            LogManager.getLogger("biotech")
                .error("Swarm line error at {},{},{}", x, y, z, error);
            return notice(player, "failed");
        } finally {
            serving = false;
        }
    }

    private static boolean using(World world, int x, int y, int z, EntityPlayerMP actor, boolean deliver) {
        double reach = Math.min(8, actor.theItemInWorldManager.getBlockReachDistance());
        return reach > 0 && actor.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) <= reach * reach
            && !actor.isSneaking()
            && actor.openContainer == actor.inventoryContainer
            && actor.inventory.getItemStack() == null
            && actor.inventory.currentItem >= 0
            && actor.inventory.currentItem < 9
            && actor.inventory.mainInventory.length >= 36
            && actor.inventory.mainInventory[actor.inventory.currentItem] == actor.getHeldItem()
            && InteractionAccess.editable(world, actor, x, y, z)
            && station(world, x, y, z, deliver);
    }

    private static int selected(ItemStack hand) {
        if (hand == null) return 1;
        return hand.getItem() == Items.paper && hand.getItemDamage() == 0
            && !hand.hasTagCompound()
            && hand.stackSize > 0
            && hand.stackSize <= MAX_KITS ? hand.stackSize : 0;
    }

    private static boolean station(World world, int x, int y, int z, boolean deliver) {
        ItemStack station = Works.stack(SwarmRecipes.station(deliver));
        return station != null && world.blockExists(x, y, z)
            && world.getBlock(x, y, z) == Block.getBlockFromItem(station.getItem())
            && world.getBlockMetadata(x, y, z) == station.getItemDamage();
    }

    private static UUID handle(World world, int x, int y, int z, EntityPlayerMP player, UUID team, boolean deliver) {
        ShiftBook book = BOOKS.computeIfAbsent(world, ignored -> new ShiftBook(RESERVATION_TICKS));
        ChunkCoordinates site = new ChunkCoordinates(x, y, z);
        long now = world.getTotalWorldTime();
        Hold hold = book.current(site, now);
        UUID operator = player.getUniqueID();
        if (hold != null && !hold.owned(team, operator)) return notice(player, "foreign");
        Object connection = player.playerNetServerHandler;
        if (hold != null && !hold.connected(connection)) {
            book.release(site, hold);
            return notice(player, "missing");
        }
        ItemStack held = player.getHeldItem();
        ItemStack hand = ItemStack.copyItemStack(held);
        if (hand != null && hand.getItem() == Items.redstone) {
            if (deliver || hand.hasTagCompound()
                || hand.getItemDamage() != 0
                || hand.stackSize < 1
                || hand.stackSize > MAX_KITS) return notice(player, "feed.selector", MAX_KITS);
            if (hold != null) return notice(player, "feed.pending");
            int slot = player.inventory.currentItem;
            BooleanSupplier free = () -> BOOKS.get(world) == book && world.getTotalWorldTime() == now
                && book.current(site, now) == null
                && InteractionAccess.online(world, player)
                && player.playerNetServerHandler == connection
                && team.equals(FlytrapTile.teamOf(player))
                && using(world, x, y, z, player, false)
                && player.inventory.currentItem == slot
                && player.getHeldItem() == held
                && ItemStack.areItemStacksEqual(hand, held);
            String result = new PlatinumFeed((WorldServer) world, x, y, z, player, team, free).run(hand.stackSize);
            return result == null ? notice(player, "feed.sent", 2 * hand.stackSize, hand.stackSize)
                : notice(player, "feed." + result);
        }
        if (!deliver && hand != null && hand.getItem() == Items.stick)
            return book.release(site, hold) ? notice(player, "cancelled", hold.kits) : notice(player, "missing");
        boolean split = hand != null && hand.getItem() == Items.shears;
        if (split && (!deliver || hand.hasTagCompound() || hand.getItemDamage() != 0 || hand.stackSize != 1))
            return notice(player, "split.selector");
        int slot = player.inventory.currentItem;
        int selection = selected(hand);
        if (!split && selection == 0) return notice(player, "selector", MAX_KITS);
        if (deliver && hold == null) return notice(player, "missing");
        MTEHatchInputBus press = port(world, x, y, z, player, WEST, MTEHatchInputBus.class);
        MTEHatchInputBus turn = port(world, x, y, z, player, EAST, MTEHatchInputBus.class);
        MTEHatchEnergy hub = port(world, x, y, z, player, NORTH, MTEHatchEnergy.class);
        if (!InteractionAccess.editable(world, player, x, y, z) || !station(world, x, y, z, false)
            || press == null
            || turn == null
            || hub == null
            || !rated(hub, TierEU.ZPM)
            || (hold != null && !hold.binds(press, turn, hub))) {
            book.release(site, hold);
            return notice(player, split ? "split.layout" : "layout");
        }
        if (hold != null && !deliver) return notice(
            player,
            "pending",
            hold.kits,
            hold.reservationEU,
            hold.deliveryEU,
            (RESERVATION_TICKS - (now - hold.start) + 19) / 20);
        int kits = hold == null ? selection : hold.kits;
        Kit kit = SwarmRecipes.inspect(deliver, kits);
        if (kit.error != null) return notice(player, "recipe", kit.error);
        BusPlan left = input(press, WEST);
        BusPlan right = input(turn, EAST);
        String shortage = SwarmDelivery.shortage(left, right, kit.plate, kit.rod, kit.trim);
        if (shortage != null) {
            if (split) return notice(player, shortage, kits);
            return notice(player, "goods", kits, kit.plate.stackSize, kit.rod.stackSize, kit.trim.stackSize);
        }
        BooleanSupplier connected = () -> BOOKS.get(world) == book && world.getTotalWorldTime() == now
            && InteractionAccess.online(world, player)
            && player.playerNetServerHandler == connection
            && team.equals(FlytrapTile.teamOf(player))
            && using(world, x, y, deliver ? z + 2 : z, player, deliver)
            && (!split || (hold.owned(team, player.getUniqueID()) && player.inventory.currentItem == slot
                && player.getHeldItem() == held))
            && ItemStack.areItemStacksEqual(hand, player.getHeldItem())
            && InteractionAccess.editable(world, player, x, y, z)
            && station(world, x, y, z, false)
            && port(world, x, y, z, player, WEST, MTEHatchInputBus.class) == press
            && port(world, x, y, z, player, EAST, MTEHatchInputBus.class) == turn
            && port(world, x, y, z, player, NORTH, MTEHatchEnergy.class) == hub
            && rated(hub, TierEU.ZPM)
            && book.current(site, now) == hold;
        if (!deliver) {
            Hold confirmed = book.book(
                site,
                team,
                operator,
                now,
                press,
                turn,
                hub,
                connection,
                kits,
                available(hub),
                cost -> connected.getAsBoolean() && left.matches(false) && right.matches(false) && pay(hub, cost));
            if (confirmed == null) return notice(player, "reserve_power", kits, SwarmRecipes.reservationEU(kits));
            notice(player, "reserved", kits, confirmed.reservationEU, confirmed.deliveryEU, RESERVATION_TICKS / 20);
            return confirmed.order;
        }

        Outlet south = outlet(world, x, y, z + 2, player, SOUTH);
        MTEHatchEnergy draw = port(world, x, y, z + 2, player, EAST, MTEHatchEnergy.class);
        if (draw == null || !rated(draw, TierEU.UV) || (!split && south == null))
            return notice(player, split ? "split.power" : "receiver");
        if (available(draw) < hold.deliveryEU) return notice(player, "delivery_power", kits, hold.deliveryEU);
        SwarmDelivery route = split
            ? new SwarmDelivery(
                outlet(world, x, y, z + 2, player, WEST),
                south,
                () -> clearGap((WorldServer) world, x, y, z + 1, player),
                () -> outlet(world, x, y, z + 2, player, NORTH),
                () -> outlet(world, x, y, z + 2, player, DOWN))
            : new SwarmDelivery(south);
        BooleanSupplier ready = () -> connected.getAsBoolean()
            && port(world, x, y, z + 2, player, EAST, MTEHatchEnergy.class) == draw
            && rated(draw, TierEU.UV)
            && available(draw) >= hold.deliveryEU;
        String failure;
        try {
            failure = route.transfer(
                left,
                right,
                kit.plate,
                kit.rod,
                kit.trim,
                ready,
                () -> book.settle(site, hold, now, connection, cost -> pay(draw, cost)));
        } catch (RuntimeException | LinkageError ambiguous) {
            book.release(site, hold);
            throw ambiguous;
        }
        if ("failed".equals(failure)) return notice(player, failure);
        if (failure != null) return notice(player, failure, kits);
        notice(
            player,
            route.receipt(),
            kits,
            hold.deliveryEU,
            kit.plate.stackSize,
            kit.rod.stackSize,
            kit.trim.stackSize);
        return UUID.randomUUID();
    }

    /** Require actual air in the gap between consoles, never a replaceable block or an inaccessible old port. */
    private static boolean clearGap(WorldServer world, int x, int y, int z, EntityPlayerMP player) {
        if (!InteractionAccess.editable(world, player, x, y, z) || SitePorts.locked(world, x, y, z)) return false;
        long key = ChunkCoordIntPair.chunkXZ2Int(x >> 4, z >> 4);
        Chunk chunk = (Chunk) world.theChunkProviderServer.loadedChunkHashMap.getValueByKey(key);
        return chunk != null && chunk.isChunkLoaded
            && chunk.worldObj == world
            && chunk.xPosition == (x >> 4)
            && chunk.zPosition == (z >> 4)
            && chunk.getBlock(x & 15, y, z & 15) == Blocks.air
            && chunk.getBlockMetadata(x & 15, y, z & 15) == 0
            && !chunk.chunkTileEntityMap.containsKey(new ChunkPosition(x & 15, y, z & 15));
    }

    private static Outlet outlet(World world, int x, int y, int z, EntityPlayerMP player, ForgeDirection side) {
        // PlatinumGarden.port applies horizontal offsets only. Supply the actual height of the output bus.
        int wy = y + side.offsetY;
        if (side == DOWN && (wy < 0 || wy >= world.getActualHeight())) return null;
        MTEHatchOutputBus bus = port(world, x, wy, z, player, side, MTEHatchOutputBus.class);
        if (bus == null) return null;
        IGregTechTileEntity base = bus.getBaseMetaTileEntity();
        return new Outlet(
            new BusPlan(bus, bus::isValidSlot),
            bus::getStackSizeLimit,
            () -> port(world, x, wy, z, player, side, MTEHatchOutputBus.class) == bus
                && bus.getBaseMetaTileEntity() == base
                && !bus.isLocked()
                && bus.getLockedItem() == null);
    }

    private static BusPlan input(MTEHatchInputBus bus, ForgeDirection side) {
        return new BusPlan(bus, i -> {
            ItemStack stack = bus.getStackInSlot(i);
            return stack != null && bus.isValidSlot(i)
                && bus.getBaseMetaTileEntity()
                    .canExtractItem(i, stack, side.ordinal());
        });
    }

    private static boolean rated(MTEHatchEnergy hatch, long voltage) {
        return hatch.getBaseMetaTileEntity()
            .getInputVoltage() >= voltage;
    }

    private static long available(MTEHatchEnergy hatch) {
        IGregTechTileEntity tile = hatch.getBaseMetaTileEntity();
        return Math.min(tile.getStoredEU(), tile.getInputVoltage() * tile.getInputAmperage());
    }

    private static boolean pay(MTEHatchEnergy hatch, long due) {
        IGregTechTileEntity tile = hatch.getBaseMetaTileEntity();
        long before = hatch.getEUVar();
        if (due < 1 || available(hatch) < due) return false;
        boolean paid = tile.decreaseStoredEnergyUnits(due, false);
        tile.markDirty();
        if (!paid && hatch.getEUVar() == before) return false;
        if (!paid || hatch.getEUVar() != before - due)
            throw new IllegalStateException("Swarm handling debit did not match the energy hatch");
        return true;
    }

    private static UUID notice(EntityPlayer player, String message, Object... args) {
        player.addChatMessage(new ChatComponentTranslation("biotech.swarm." + message, args));
        return null;
    }
}
