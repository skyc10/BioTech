package biotech.platform.gtnh.street;

import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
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
import net.minecraft.world.WorldSettings.GameType;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.event.world.WorldEvent;

import org.apache.logging.log4j.LogManager;

import biotech.core.industry.street.WindowDeal;
import biotech.core.industry.street.WindowDeal.Offer;
import biotech.core.industry.street.WindowDeal.Review;
import biotech.core.industry.street.WindowDeal.Stock;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent.PlayerChangedDimensionEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent.PlayerLoggedOutEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent.PlayerRespawnEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** Voluntary, in-person window orders. A remembered price never reserves inventory or authorizes a later player. */
public final class WindowDesk {

    private static final String SIGN = "district_sign";
    private static final int CAPACITY = 128, REVIEWS = 4;
    private static final Set<WindowDesk> OPEN = new LinkedHashSet<>();
    private static boolean registered, busy;

    private final WeakReference<World> world;
    private final int x, y, z;
    private final WindowDeal order;
    private final Party buyer;
    private final Map<UUID, Visit> views = new LinkedHashMap<>();
    private Party seller;
    private int featherSlot;

    private WindowDesk(World world, int x, int y, int z, Party buyer, int windows, int payment) {
        this.world = new WeakReference<>(world);
        this.x = x;
        this.y = y;
        this.z = z;
        this.buyer = buyer;
        order = new WindowDeal(buyer.id, windows, payment, world.getTotalWorldTime());
    }

    private static final class Party {

        final UUID id, team;
        final String name;
        final WeakReference<EntityPlayerMP> actor;
        final WeakReference<NetHandlerPlayServer> connection;
        final WindowPorts.Binding ports;

        Party(EntityPlayerMP actor, UUID team, WindowPorts visit) {
            id = actor.getUniqueID();
            this.team = team;
            name = actor.getCommandSenderName();
            this.actor = new WeakReference<>(actor);
            connection = new WeakReference<>(actor.playerNetServerHandler);
            ports = visit.binding();
        }

        boolean is(EntityPlayerMP player) {
            return player != null && actor.get() == player
                && id.equals(player.getUniqueID())
                && player.playerNetServerHandler != null
                && player.playerNetServerHandler == connection.get();
        }

        boolean live(World world) {
            EntityPlayerMP player = actor.get();
            return is(player) && player.worldObj == world
                && player.isEntityAlive()
                && player.playerNetServerHandler.netManager != null
                && player.playerNetServerHandler.netManager.isChannelOpen()
                && player.theItemInWorldManager != null
                && player.theItemInWorldManager.getGameType() == GameType.SURVIVAL
                && !player.capabilities.isCreativeMode
                && team.equals(FlytrapTile.teamOf(player));
        }
    }

    private static final class Visit {

        final Party viewer;
        final Review review;

        Visit(Party viewer, Review review) {
            this.viewer = viewer;
            this.review = review;
        }
    }

    public static void register() {
        if (registered) return;
        Events events = new Events();
        MinecraftForge.EVENT_BUS.register(events);
        FMLCommonHandler.instance()
            .bus()
            .register(events);
        registered = true;
    }

    public static void stop() {
        OPEN.clear();
    }

    public static void removed(World world, int x, int y, int z) {
        if (!world.isRemote) OPEN.removeIf(desk -> desk.at(world, x, y, z));
    }

    public static final class Events {

        private Events() {}

        @SubscribeEvent
        public void close(WorldEvent.Unload event) {
            if (!event.world.isRemote) OPEN.removeIf(desk -> desk.world.get() == event.world);
        }

        @SubscribeEvent
        public void unload(ChunkEvent.Unload event) {
            if (event.world.isRemote) return;
            OPEN.removeIf(
                desk -> desk.world.get() == event.world && (desk.x >> 4) == event.getChunk().xPosition
                    && (desk.z >> 4) == event.getChunk().zPosition);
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
            EntityPlayerMP actor = (EntityPlayerMP) player;
            OPEN.removeIf(desk -> {
                desk.views.remove(actor.getUniqueID());
                return desk.buyer.is(actor) || desk.seller != null && desk.seller.is(actor);
            });
        }

        /** Watch live sessions and held consent. Never open a bus from a tick. */
        @SubscribeEvent
        public void tick(TickEvent.ServerTickEvent event) {
            if (busy || OPEN.isEmpty() || event.phase != TickEvent.Phase.END) return;
            OPEN.removeIf(desk -> !desk.live(null));
        }
    }

    private boolean at(World current, int px, int py, int pz) {
        return world.get() == current && x == px && y == py && z == pz;
    }

    private boolean holding(Offer offer) {
        EntityPlayerMP player = seller.actor.get();
        if (buyer.is(player)) return true;
        ItemStack held = player.getHeldItem();
        return player.inventory.currentItem == featherSlot && action(held) == Items.feather
            && held.stackSize == offer.windows;
    }

    private boolean live(EntityPlayerMP withdrawing) {
        World current = world.get();
        if (current == null || !buyer.live(current) || seller != null && !seller.live(current)) return false;
        long now = current.getTotalWorldTime();
        if (!order.active(now)) return false;
        views.values()
            .removeIf(view -> now - view.review.tick >= WindowDeal.CONSENT);
        if (seller != null && (order.offer() == null || !seller.is(withdrawing) && !holding(order.offer()))) reset();
        return true;
    }

    private void reset() {
        seller = null;
        views.clear();
        order.withdraw();
    }

    private static Item action(ItemStack hand) {
        if (hand == null || hand.getItem() == null
            || hand.getItemDamage() != 0
            || hand.hasTagCompound()
            || hand.stackSize < 1
            || hand.stackSize > Math.min(WindowDeal.MAX, hand.getMaxStackSize())) return null;
        Item item = hand.getItem();
        return item == Items.paper || item == Items.compass
            || item == Items.feather
            || item == Items.redstone
            || item == Items.stick ? item : null;
    }

    private static ChatComponentTranslation tr(String key, Object... args) {
        return new ChatComponentTranslation("biotech.deal." + key, args);
    }

    public static boolean activate(String name, World world, int x, int y, int z, EntityPlayer actor, UUID team,
        FlytrapLedger ledger) {
        if (!SIGN.equals(name) || actor == null) return false;
        Item item = action(actor.getHeldItem());
        if (item == null) return false;
        if (busy || !InteractionAccess.online(world, actor)) return true;
        busy = true;
        EntityPlayerMP player = (EntityPlayerMP) actor;
        try {
            StreetPorts plaque = StreetPorts.open(SIGN, world, x, y, z, actor, team, ledger);
            if (plaque == null || !plaque.valid() || item != action(actor.getHeldItem())) {
                player.addChatMessage(tr("access"));
                return true;
            }
            WindowDesk desk = null;
            for (WindowDesk candidate : OPEN) {
                if (candidate.at(world, x, y, z)) {
                    desk = candidate;
                    break;
                }
            }
            if (desk != null && !desk.live(item == Items.stick ? player : null)) {
                OPEN.remove(desk);
                player.addChatMessage(tr("expired"));
            } else if (desk != null) {
                desk.interact(player, team, ledger, item);
            } else if (item == Items.paper) {
                post(world, x, y, z, player, team, ledger);
            } else player.addChatMessage(tr("none", WindowDeal.MAX));
        } catch (RuntimeException | LinkageError error) {
            removed(world, x, y, z);
            LogManager.getLogger("biotech")
                .error("Check all four window buses at {},{},{}", x, y, z, error);
            player.addChatMessage(tr("review"));
        } finally {
            busy = false;
        }
        return true;
    }

    private static void post(World world, int x, int y, int z, EntityPlayerMP player, UUID team, FlytrapLedger ledger) {
        if (OPEN.size() >= CAPACITY || OPEN.stream()
            .anyMatch(d -> d.buyer.id.equals(player.getUniqueID()))) {
            player.addChatMessage(tr("limit"));
            return;
        }
        int demand = player.getHeldItem().stackSize;
        WindowPorts ports = WindowPorts.open(true, world, x, y, z, player, team, ledger);
        if (ports == null || ports.stock() < 1
            || ports.stock() > WindowDeal.MAX
            || ports.stock() % demand != 0
            || ports.room() < 1
            || world.getTotalWorldTime() < 0) {
            player.addChatMessage(tr("buyer", WindowDeal.MAX));
            return;
        }
        WindowDesk desk = new WindowDesk(world, x, y, z, new Party(player, team, ports), demand, ports.stock());
        OPEN.add(desk);
        if (!ports.valid() || !OPEN.contains(desk)) {
            OPEN.remove(desk);
            player.addChatMessage(tr("access"));
            return;
        }
        player.addChatMessage(desk.price());
    }

    private ChatComponentTranslation price() {
        return tr(
            "price",
            buyer.name,
            order.remaining(),
            order.unit,
            order.remaining() * order.unit,
            order.left(
                world.get()
                    .getTotalWorldTime()));
    }

    private WindowPorts open(Party party, FlytrapLedger ledger) {
        WindowPorts visit = WindowPorts
            .open(party == buyer, world.get(), x, y, z, party.actor.get(), party.team, ledger);
        return visit != null && visit.same(party.ports) && visit.valid() && OPEN.contains(this) ? visit : null;
    }

    private static Stock stock(WindowPorts buy, WindowPorts sell) {
        return new Stock(buy.stock(), buy.room(), sell.stock(), sell.room());
    }

    private void interact(EntityPlayerMP actor, UUID team, FlytrapLedger ledger, Item item) {
        if (item == Items.stick) {
            if (buyer.is(actor)) {
                OPEN.remove(this);
                both("cancel");
            } else if (seller != null && seller.is(actor)) {
                both("withdraw");
                reset();
            } else actor.addChatMessage(tr(seller == null ? "unsigned" : "denied"));
            return;
        }
        if (item == Items.compass || item == Items.paper) {
            actor.addChatMessage(price());
            if (seller != null) {
                if (seller.is(actor) || buyer.is(actor)) actor.addChatMessage(agreement());
                else actor.addChatMessage(tr("busy"));
            } else if (item == Items.compass) inspect(actor, team, ledger);
            return;
        }
        if (item == Items.feather) {
            if (seller != null) {
                actor.addChatMessage(seller.is(actor) ? agreement() : tr("busy"));
            } else sign(actor, ledger);
            return;
        }
        if (!buyer.is(actor)) actor.addChatMessage(tr("denied"));
        else if (seller == null) actor.addChatMessage(tr("wait"));
        else confirm(ledger);
    }

    private void inspect(EntityPlayerMP actor, UUID team, FlytrapLedger ledger) {
        views.remove(actor.getUniqueID());
        WindowPorts sell = WindowPorts.open(false, world.get(), x, y, z, actor, team, ledger);
        if (sell == null || !sell.valid()) {
            actor.addChatMessage(tr("supplier"));
            return;
        }
        WindowPorts buy = open(buyer, ledger);
        if (buy == null || !sell.valid()) {
            actor.addChatMessage(tr("changed"));
            return;
        }
        long now = world.get()
            .getTotalWorldTime();
        Review review = order.review(actor.getUniqueID(), stock(buy, sell), now);
        if (review == null || review.maximum == 0) {
            actor.addChatMessage(tr("capacity"));
            return;
        }
        if (views.size() >= REVIEWS) views.remove(
            views.keySet()
                .iterator()
                .next());
        views.put(actor.getUniqueID(), new Visit(new Party(actor, team, sell), review));
        actor.addChatMessage(tr("inspect", review.maximum, Math.min(WindowDeal.CONSENT, order.left(now))));
    }

    private void sign(EntityPlayerMP actor, FlytrapLedger ledger) {
        Visit visit = views.remove(actor.getUniqueID());
        if (visit == null || !visit.viewer.is(actor)) {
            actor.addChatMessage(tr("look"));
            return;
        }
        if (action(
            buyer.actor.get()
                .getHeldItem())
            == Items.redstone) {
            actor.addChatMessage(tr("release"));
            return;
        }
        if (OPEN.stream()
            .anyMatch(d -> d.seller != null && d.seller.id.equals(actor.getUniqueID()))) {
            actor.addChatMessage(tr("limit"));
            return;
        }
        int amount = actor.getHeldItem().stackSize;
        long now = world.get()
            .getTotalWorldTime();
        WindowPorts buy = open(buyer, ledger), sell = open(visit.viewer, ledger);
        if (buy == null || sell == null
            || !buy.valid()
            || !sell.valid()
            || !OPEN.contains(this)
            || order.sign(visit.review, actor.getUniqueID(), amount, stock(buy, sell), now) == null) {
            actor.addChatMessage(tr("changed"));
            return;
        }
        seller = visit.viewer;
        featherSlot = actor.inventory.currentItem;
        views.clear();
        buyer.actor.get()
            .addChatMessage(agreement());
        if (!buyer.is(actor)) actor.addChatMessage(agreement());
    }

    private ChatComponentTranslation agreement() {
        Offer offer = order.offer();
        long now = world.get()
            .getTotalWorldTime();
        long left = Math.min(order.left(now), WindowDeal.CONSENT - (now - offer.tick));
        return tr(
            "offer",
            buyer.name,
            seller.name,
            offer.windows,
            order.unit,
            offer.payment,
            order.remaining() - offer.windows,
            left);
    }

    private void both(String key, Object... args) {
        EntityPlayerMP owner = buyer.actor.get();
        if (buyer.is(owner)) owner.addChatMessage(tr(key, args));
        if (seller != null && seller.actor.get() != owner && seller.is(seller.actor.get())) seller.actor.get()
            .addChatMessage(tr(key, args));
    }

    private void confirm(FlytrapLedger ledger) {
        World current = world.get();
        long now = current.getTotalWorldTime();
        Offer offer = order.offer();
        if (now == offer.tick) {
            buyer.actor.get()
                .addChatMessage(tr("again"));
            return;
        }
        WindowPorts buy = open(buyer, ledger), sell = open(seller, ledger);
        if (buy == null || sell == null || !buy.valid() || !sell.valid() || !holding(offer)) {
            both("changed");
            reset();
            return;
        }
        boolean paid = order.confirm(
            offer,
            buyer.id,
            stock(buy, sell),
            now,
            () -> WindowPorts.settle(
                buy,
                sell,
                offer.windows,
                offer.payment,
                () -> OPEN.contains(this) && order.authorizes(offer)
                    && current.getTotalWorldTime() == now
                    && buyer.live(current)
                    && seller.live(current)
                    && holding(offer)
                    && action(
                        buyer.actor.get()
                            .getHeldItem())
                        == Items.redstone));
        if (order.left(now) == 0) OPEN.remove(this);
        if (paid) both(
            "sent",
            buyer.name,
            seller.name,
            offer.windows,
            offer.payment,
            order.remaining(),
            order.remaining() * order.unit);
        else both(OPEN.contains(this) ? "changed" : "review");
        seller = null;
    }
}
