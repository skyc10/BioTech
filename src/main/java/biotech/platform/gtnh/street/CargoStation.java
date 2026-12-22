package biotech.platform.gtnh.street;

import static biotech.content.gtnh.street.CargoItems.EYE;
import static biotech.content.gtnh.street.CargoItems.WHARF;
import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.WEST;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.event.world.WorldEvent;

import org.apache.logging.log4j.LogManager;

import biotech.content.gtnh.street.CargoItems;
import biotech.core.industry.street.CargoOrder;
import biotech.core.industry.street.CargoOrder.Goods;
import biotech.core.industry.street.CargoOrder.Quote;
import biotech.core.industry.street.CargoSurvey;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent.PlayerChangedDimensionEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent.PlayerLoggedOutEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent.PlayerRespawnEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** A wharf holds only a short-lived request. Its operator separately authorizes one local bus transaction. */
public final class CargoStation {

    private static final int CAPACITY = 128;
    private static final Set<CargoStation> ORDERS = new LinkedHashSet<>();
    private static final Map<EntityPlayerMP, CargoSurvey> EYES = new IdentityHashMap<>();
    private static boolean registered, busy;

    private final WorldServer world;
    private final int x, y, z;
    private final EntityPlayerMP owner;
    private final NetHandlerPlayServer connection;
    private final UUID identity, team;
    private final FlytrapLedger ledger;
    private final Object source, target;
    private final CargoOrder order;

    private CargoStation(WorldServer world, int x, int y, int z, EntityPlayerMP actor, UUID team, FlytrapLedger ledger,
        StreetPorts ports, CargoOrder order) {
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        owner = actor;
        connection = actor.playerNetServerHandler;
        identity = actor.getUniqueID();
        this.team = team;
        this.ledger = ledger;
        source = ports.identity(WEST);
        target = ports.identity(EAST);
        this.order = order;
    }

    public static void register() {
        if (registered) return;
        FMLCommonHandler.instance()
            .bus()
            .register(CargoStationEvents.INSTANCE);
        MinecraftForge.EVENT_BUS.register(CargoStationEvents.INSTANCE);
        registered = true;
    }

    public static void stop() {
        ORDERS.clear();
        EYES.clear();
    }

    public static void removed(World world, int x, int y, int z) {
        if (world.isRemote || ORDERS.isEmpty()) return;
        ORDERS.removeIf(b -> b.world == world && b.x == x && b.y == y && b.z == z);
    }

    public static final class CargoStationEvents {

        private static final CargoStationEvents INSTANCE = new CargoStationEvents();

        private CargoStationEvents() {}

        @SubscribeEvent
        public void unload(ChunkEvent.Unload event) {
            if (event.world.isRemote) return;
            ORDERS.removeIf(
                b -> b.world == event.world && (b.x >> 4) == event.getChunk().xPosition
                    && (b.z >> 4) == event.getChunk().zPosition);
        }

        @SubscribeEvent
        public void close(WorldEvent.Unload event) {
            if (event.world.isRemote) return;
            ORDERS.removeIf(b -> b.world == event.world);
            EYES.keySet()
                .removeIf(actor -> actor.worldObj == event.world);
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
            ORDERS.removeIf(b -> b.owner == player || b.connection == connection);
            EYES.keySet()
                .removeIf(actor -> actor == player || actor.playerNetServerHandler == connection);
        }

        /** Expiry has no machine side effects. An unloaded station is never read, paid or started. */
        @SubscribeEvent
        public void tick(TickEvent.ServerTickEvent event) {
            if (busy || event.phase != TickEvent.Phase.END || ORDERS.isEmpty()) return;
            ORDERS.removeIf(b -> !b.order.active(b.world.getTotalWorldTime()) || !b.connected());
        }
    }

    private boolean connected() {
        return owner.worldObj == world && owner.isEntityAlive()
            && owner.playerNetServerHandler == connection
            && connection.netManager != null
            && connection.netManager.isChannelOpen()
            && identity.equals(owner.getUniqueID())
            && team.equals(FlytrapTile.teamOf(owner))
            && ledger.available()
            && team.equals(ledger.resolve(team));
    }

    private boolean same(StreetPorts ports) {
        return source != null && target != null
            && source != target
            && source == ports.identity(WEST)
            && target == ports.identity(EAST)
            && connected()
            && ledger == FlytrapLedger.get(world)
            && ORDERS.contains(this);
    }

    private static ChatComponentTranslation tr(String key, Object... args) {
        return new ChatComponentTranslation("biotech.cargo." + key, args);
    }

    private static boolean plain(ItemStack stack, Item item) {
        return stack != null && stack.getItem() == item
            && stack.getItemDamage() == 0
            && !stack.hasTagCompound()
            && stack.stackSize > 0
            && stack.stackSize <= stack.getMaxStackSize();
    }

    public static boolean activate(String name, World world, int x, int y, int z, EntityPlayer actor, UUID team,
        FlytrapLedger ledger) {
        if (!WHARF.equals(name) && !EYE.equals(name)) return false;
        if (busy || !InteractionAccess.online(world, actor) || team == null || ledger == null) return true;
        busy = true;
        EntityPlayerMP player = (EntityPlayerMP) actor;
        try {
            if (EYE.equals(name)) observe((WorldServer) world, x, y, z, player, team, ledger);
            else player.addChatMessage(dock((WorldServer) world, x, y, z, player, team, ledger));
        } catch (RuntimeException | LinkageError error) {
            LogManager.getLogger("biotech")
                .error("Check cargo buses at {},{},{}", x, y, z, error);
            player.addChatMessage(tr("review"));
        } finally {
            busy = false;
        }
        return true;
    }

    private static ChatComponentTranslation dock(WorldServer world, int x, int y, int z, EntityPlayerMP actor,
        UUID team, FlytrapLedger ledger) {
        boolean cancel = plain(actor.getHeldItem(), Items.stick);
        // The operator may revoke their own order even if a bus has already been removed.
        StreetPorts ports = cancel ? StreetPorts.open(WHARF, world, x, y, z, actor, team, ledger)
            : StreetPorts.open(WHARF, world, x, y, z, actor, team, ledger, WEST, EAST);
        if (ports == null) return tr("layout");
        long now = world.getTotalWorldTime();
        ItemStack held = actor.getHeldItem();
        int count = 0;
        for (CargoStation booking : ORDERS) {
            if (booking.world == world && booking.x == x && booking.y == y && booking.z == z) {
                if (booking.owner != actor) return tr("other");
                if (cancel && booking.connected() && ports.valid() && ORDERS.remove(booking)) return tr("cancel");
                if (cancel || !booking.order.active(now) || !booking.team.equals(team) || !booking.same(ports)) {
                    ORDERS.remove(booking);
                    return tr("void");
                }
                if (held != null && !plain(held, Items.paper)) return tr("pending");
                return booking.handle(ports, now, held == null);
            }
            if (booking.identity.equals(actor.getUniqueID())) count++;
        }
        if (held == null || cancel || plain(held, Items.paper)) return tr("help");
        Goods goods = CargoItems.select(held, Works.stack("biotech:ring_window"));
        if (goods == null || now < 0) return tr("help");
        if (count >= CargoOrder.MAX_ORDERS || ORDERS.size() >= CAPACITY) return tr("limit", CargoOrder.MAX_ORDERS);
        CargoOrder order = new CargoOrder(goods, held.stackSize, now);
        CargoStation booking = new CargoStation(world, x, y, z, actor, team, ledger, ports, order);
        ORDERS.add(booking);
        boolean accepted = false;
        try {
            if (!ports.valid() || !booking.same(ports)
                || world.getTotalWorldTime() != now
                || held != actor.getHeldItem()
                || !CargoItems.matches(held, booking.sample())
                || held.stackSize != order.target) return tr("void");
            accepted = true;
            return tr("placed", booking.label(), order.target, CargoOrder.DUE, CargoOrder.GRACE);
        } finally {
            if (!accepted) ORDERS.remove(booking);
        }
    }

    private ItemStack sample() {
        return CargoItems.sample(order.goods, Works.stack("biotech:ring_window"));
    }

    private ChatComponentTranslation label() {
        return tr(
            "goods." + order.goods.name()
                .toLowerCase(Locale.ROOT));
    }

    private static boolean clean(ItemStack[] stacks, ItemStack sample) {
        for (ItemStack stack : stacks) if (stack != null && !CargoItems.matches(stack, sample)) return false;
        return true;
    }

    private ChatComponentTranslation handle(StreetPorts ports, long now, boolean ship) {
        ItemStack sample = sample();
        if (!same(ports) || !ports.valid()) return tr("void");
        if (sample == null || !clean(ports.contents(WEST), sample) || !clean(ports.contents(EAST), sample))
            return tr("mixed", x, y, z, label());
        Quote quote = order.quote(now, ports.count(WEST, sample), ports.room(EAST, sample));
        if (quote == null || !ports.valid() || !same(ports) || world.getTotalWorldTime() != now) return tr("void");
        if (!ship || quote.amount == 0) {
            return tr(
                "status",
                x,
                y,
                z,
                label(),
                quote.stock,
                order.target,
                quote.room,
                tr(quote.late ? "closing" : "due", quote.remaining),
                tr(
                    quote.status.name()
                        .toLowerCase(Locale.ROOT)));
        }
        if (!ports.move(WEST, EAST, sample, quote.amount)) return tr("blocked");
        if (!order.claim(quote, now)) return tr("void");
        // Consume this request before entering GT callbacks. Only the exact original order may authorize writes.
        try {
            if (!ports.commit(() -> same(ports) && owner.getHeldItem() == null && world.getTotalWorldTime() == now))
                return tr("review");
            return tr("sent", label(), quote.amount, order.target, order.target - quote.amount);
        } finally {
            ORDERS.remove(this);
        }
    }

    private static void observe(WorldServer world, int x, int y, int z, EntityPlayerMP actor, UUID team,
        FlytrapLedger ledger) {
        StreetPorts eye = StreetPorts.open(EYE, world, x, y, z, actor, team, ledger);
        if (eye == null || actor.getHeldItem() != null || !eye.valid()) {
            actor.addChatMessage(tr("eye"));
            return;
        }
        long now = world.getTotalWorldTime();
        List<CargoStation> local = new ArrayList<>();
        for (CargoStation b : ORDERS) {
            if (b.world == world && b.owner == actor
                && b.connected()
                && team.equals(b.team)
                && (b.x >> 4) == (x >> 4)
                && (b.z >> 4) == (z >> 4)
                && b.order.active(now)) local.add(b);
        }
        if (local.isEmpty()) {
            actor.addChatMessage(tr("none"));
            return;
        }
        int wait = EYES.computeIfAbsent(actor, ignored -> new CargoSurvey())
            .request(now);
        if (wait != 0) {
            actor.addChatMessage(tr("delay", wait));
            return;
        }
        local.sort(Comparator.comparingLong(b -> b.order.start));
        int shown = 0;
        for (CargoStation booking : local) {
            if (!eye.valid() || world.getTotalWorldTime() != now || actor.getHeldItem() != null) return;
            StreetPorts ports = StreetPorts
                .open(WHARF, world, booking.x, booking.y, booking.z, actor, team, ledger, WEST, EAST);
            if (ports == null || !booking.same(ports)) continue;
            ChatComponentTranslation result = booking.handle(ports, now, false);
            if (!eye.valid() || !booking.same(ports)) return;
            actor.addChatMessage(result);
            if (++shown == CargoSurvey.VISIBLE) break;
        }
        if (shown == 0) actor.addChatMessage(tr("none"));
    }
}
