package biotech.platform.gtnh.corridor;

import static biotech.content.gtnh.corridor.CorridorParts.PLAN;

import java.util.Locale;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings.GameType;
import net.minecraftforge.common.util.FakePlayer;

import org.apache.logging.log4j.LogManager;

import biotech.content.gtnh.corridor.CorridorParts;
import biotech.core.construction.SiteBudget;
import biotech.core.industry.IndustryLedger.Result;
import biotech.core.industry.corridor.CorridorSession;
import biotech.core.industry.corridor.CorridorSession.Bin;
import biotech.core.industry.corridor.CorridorSession.Link;
import biotech.core.industry.corridor.CorridorSession.Parcel;
import biotech.core.industry.corridor.CorridorSession.Status;
import biotech.core.industry.corridor.CorridorSession.Window;
import biotech.core.industry.corridor.MoltingPolicy;
import biotech.integrations.serverutilities.StudyClaims;
import biotech.platform.gtnh.BioTech;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.order.ItemStackTag;
import biotech.presentation.corridor.RingWindowView;

/** Private local station. Only its owner near the machine can run orders or change physical custody. */
public final class CorridorTile extends TileEntity {

    static final String KEY = "biotech:corridor";
    // The dedicated port and the input bins can only feed these two lanes.
    private final SiteBudget budget = new SiteBudget();
    private UUID owner, tool;
    private ItemStack die;
    private CorridorSession session;
    private String site;
    private NBTBase pending;
    private Window quote;
    private long quotedAt;
    private boolean frozen, exchanging, removed;
    private Object serviceIdentity = new Object();
    private long servicedAt = -1;

    private String location() {
        return worldObj.provider.dimensionId + "@" + xCoord + "," + yCoord + "," + zCoord;
    }

    void placed(EntityPlayerMP actor) {
        if (actor instanceof FakePlayer || actor.worldObj != worldObj
            || !(worldObj instanceof WorldServer)
            || frozen
            || removed
            || pending != null
            || session != null) return;
        owner = actor.getUniqueID();
        site = location();
        session = new CorridorSession(UUID.randomUUID(), PLAN);
        markDirty();
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        budget.clear();
        owner = tool = null;
        site = null;
        session = null;
        quote = null;
        serviceIdentity = new Object();
        servicedAt = -1;
        die = null;
        removed = frozen = false;
        pending = tag.hasKey(KEY) ? tag.getTag(KEY)
            .copy() : null;
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        NBTBase data = contents();
        if (data != null) tag.setTag(KEY, data);
        else tag.removeTag(KEY);
    }

    private NBTBase contents() {
        if (pending != null) return pending.copy();
        return session == null ? null
            : CorridorArchive.write(PLAN, owner, site, session, tool, die == null ? null : ItemStackTag.save(die));
    }

    /** The world is not attached when Forge first deserializes a chunk. Bind once its real location is known. */
    private boolean ready() {
        if (!(worldObj instanceof WorldServer) || worldObj.isRemote || frozen || removed) return false;
        if (pending != null) {
            try {
                NBTTagCompound record = (NBTTagCompound) pending;
                UUID id = UUID.fromString(record.getString("owner"));
                UUID mounted = record.hasKey("tool") ? UUID.fromString(record.getString("tool")) : null;
                ItemStack stack = mounted == null ? null : ItemStackTag.load(record.getCompoundTag("item"));
                if (mounted != null && !CorridorParts.matches(stack))
                    throw new IllegalArgumentException("Unrecognized wall tool");
                site = location();
                session = CorridorArchive.read(PLAN, id, site, stack == null ? null : ItemStackTag.save(stack), record);
                owner = id;
                tool = mounted;
                die = stack;
                pending = null;
            } catch (RuntimeException bad) {
                frozen = true;
                LogManager.getLogger(BioTech.ID)
                    .error("Preserving unreadable corridor at " + location(), bad);
                return false;
            }
        }
        return session != null && site.equals(location());
    }

    private boolean permitted(EntityPlayer player) {
        return player instanceof EntityPlayerMP && !(player instanceof FakePlayer)
            && player.worldObj == worldObj
            && player.isEntityAlive()
            && owner.equals(player.getUniqueID())
            && player.getDistanceSq(xCoord + 0.5, yCoord + 0.5, zCoord + 0.5) <= 64
            && player.capabilities.allowEdit
            && !worldObj.captureBlockSnapshots
            && !worldObj.restoringBlockSnapshots
            && StudyClaims.allowed(owner, worldObj.provider.dimensionId, xCoord >> 4, zCoord >> 4)
            && !isInvalid()
            && worldObj.blockExists(xCoord, yCoord, zCoord)
            && worldObj.getBlock(xCoord, yCoord, zCoord) == CorridorStation.block
            && worldObj.getTileEntity(xCoord, yCoord, zCoord) == this
            && editable(player, yCoord);
    }

    private boolean editable(EntityPlayer actor, int y) {
        return worldObj.canMineBlock(actor, xCoord, y, zCoord) && actor.canPlayerEdit(xCoord, y, zCoord, 1, null);
    }

    private boolean operator(EntityPlayerMP actor) {
        return permitted(actor) && actor.theItemInWorldManager.getGameType() == GameType.SURVIVAL
            && !actor.capabilities.isCreativeMode;
    }

    private boolean connected(EntityPlayerMP actor) {
        return !exchanging && ready() && operator(actor) && physicalTool() != null;
    }

    Parcel offer(EntityPlayerMP actor, boolean incoming) {
        return connected(actor) ? session.parcel(incoming) : null;
    }

    Parcel seasonOffer(EntityPlayerMP actor) {
        return connected(actor) ? session.seasonParcel() : null;
    }

    Window requestSeason(EntityPlayerMP actor, Window seen, boolean paired) {
        if (!connected(actor) || session.requestSeason(seen, paired, true) != Result.OK) return null;
        quote = null;
        return session.window(worldObj.getTotalWorldTime());
    }

    /** The wall rechecks the owner, return bus, displayed quantities and session revision before settling. */
    boolean finishSeason(EntityPlayerMP actor, Window seen) {
        if (!connected(actor) || session.finishSeason(seen, true) != Result.OK) return false;
        quote = null;
        return true;
    }

    /** Called last in the adjacent buses' synchronous exchange. Both tiles belong to the same chunk. */
    boolean settle(EntityPlayerMP actor, Parcel parcel) {
        if (!connected(actor) || session.exchange(parcel, true) != Result.OK) return false;
        quote = null;
        return true;
    }

    /** A wall inspection never binds an unread save or signs a production order. */
    Window toolStatus(EntityPlayerMP actor) {
        if (exchanging || pending != null || !ready() || !operator(actor)) return null;
        UUID physical = physicalTool();
        if (physical == null && (tool != null || die != null)) return null;
        Window view = session.window(worldObj.getTotalWorldTime());
        return view.status != Status.REVIEW && view.mounted == (physical != null) ? view : null;
    }

    /** A detached marker ties a preview to this placement and one load of its data. */
    Object serviceIdentity() {
        return serviceIdentity;
    }

    Window serviceStatus(EntityPlayerMP actor, boolean locked) {
        if (exchanging != locked || pending != null || !ready() || !operator(actor)) return null;
        long tick = worldObj.getTotalWorldTime();
        UUID physical = physicalTool();
        if (tick < 0 || tick <= servicedAt || (physical == null && (tool != null || die != null))) return null;
        Window view = session.preview(new Link(tick, true, true, 1, true, physical, 0, 0));
        return view.mounted == (physical != null) ? view : null;
    }

    boolean service(EntityPlayerMP actor, Object expected, long revision, BooleanSupplier replace) {
        Window view = serviceStatus(actor, false);
        if (expected != serviceIdentity || !MoltingPolicy.canReplace(view) || revision != view.revision) return false;
        exchanging = true;
        quote = null;
        try {
            if (!replace.getAsBoolean()) return false;
            servicedAt = worldObj.getTotalWorldTime();
            serviceIdentity = new Object();
            return true;
        } catch (RuntimeException | Error failure) {
            // An uncooperative mod may have interrupted a reversal. Stop local work and preserve the original save.
            frozen = true;
            LogManager.getLogger(BioTech.ID)
                .error("Sorter stopped during wall exchange at " + site, failure);
            throw failure;
        } finally {
            exchanging = false;
        }
    }

    /** Both station tiles and the wall were resolved in the same loaded chunk. No callbacks during the move. */
    Result passTool(EntityPlayerMP actor, CorridorTile target) {
        if (target == null || target.worldObj != worldObj
            || target.xCoord != xCoord
            || target.yCoord != yCoord
            || Math.abs(target.zCoord - zCoord) != 2
            || target.zCoord >> 4 != zCoord >> 4
            || toolStatus(actor) == null
            || target.toolStatus(actor) == null) return Result.DENIED;
        exchanging = target.exchanging = true;
        try {
            Result result = session.handoff(target.session, tool, worldObj.getTotalWorldTime(), true);
            if (result != Result.OK) return result;
            target.tool = tool;
            target.die = die;
            die = null;
            tool = null;
            quote = target.quote = null;
            return Result.OK;
        } finally {
            exchanging = target.exchanging = false;
        }
    }

    /** Never resume a pending save or issue a paper confirmation ticket through the wall. */
    RingWindowView inspect(EntityPlayerMP actor) {
        if (exchanging || removed
            || frozen
            || pending != null
            || session == null
            || owner == null
            || !location().equals(site)
            || !operator(actor)) return null;
        UUID mounted = physicalTool();
        if (mounted == null && (tool != null || die != null)) return null;
        long tick = worldObj.getTotalWorldTime();
        if (tick < 0) return null;
        Window sample = session.preview(new Link(tick, true, true, 1, true, mounted, 0, 0));
        return RingWindowView.read(PLAN, sample);
    }

    @Override
    public void updateEntity() {
        if (!ready() || !session.busy() || isInvalid() || exchanging) return;
        EntityPlayer player = worldObj.func_152378_a(owner);
        EntityPlayerMP actor = player instanceof EntityPlayerMP ? (EntityPlayerMP) player : null;
        boolean online = InteractionAccess.online(worldObj, actor);
        advance(online ? actor : null, worldObj.getTotalWorldTime());
    }

    private UUID physicalTool() {
        return tool != null && CorridorParts.matches(die) ? tool : null;
    }

    /** One server observation only. The isolated smoke fixture can supply its disconnected server actor here. */
    void advance(EntityPlayerMP actor, long tick) {
        if (exchanging || !ready() || !session.busy() || session.window(tick).status == Status.REVIEW) return;
        exchanging = true;
        long before = session.revision();
        try {
            boolean allowed = actor == null || operator(actor);
            CorridorPower port = actor != null && allowed && yCoord > 0 && editable(actor, yCoord - 1)
                ? CorridorPower.find(worldObj, xCoord, yCoord - 1, zCoord, owner)
                : null;
            Link link = new Link(
                tick,
                allowed,
                actor != null,
                1,
                true,
                physicalTool(),
                port == null ? 0 : port.voltage(),
                port == null ? 0 : port.stored());
            session.advance(link, budget, cost -> port == null ? 0 : port.debit(cost));
        } catch (RuntimeException bad) {
            if (session.window(tick).status != Status.REVIEW) throw bad;
            LogManager.getLogger(BioTech.ID)
                .error("Ambiguous corridor transfer at " + site, bad);
        } finally {
            exchanging = false;
            if (before != session.revision()) markDirty();
        }
    }

    void use(EntityPlayerMP actor) {
        if (exchanging || actor instanceof FakePlayer || actor.playerNetServerHandler == null) return;
        if (!ready()) {
            say(actor, "frozen");
            return;
        }
        InventoryPlayer inventory = actor.inventory;
        if (!operator(actor) || actor.openContainer != actor.inventoryContainer
            || inventory.currentItem < 0
            || inventory.currentItem >= 9
            || inventory.mainInventory.length < 36
            || inventory.mainInventory[inventory.currentItem] != actor.getHeldItem()) {
            say(actor, "denied");
            return;
        }
        exchanging = true;
        long before = session.revision();
        try {
            interact(actor, worldObj.getTotalWorldTime());
        } finally {
            exchanging = false;
            if (session.revision() != before) {
                quote = null;
                markDirty();
            }
        }
    }

    private void interact(EntityPlayerMP actor, long tick) {
        ItemStack held = actor.getHeldItem();
        Window current = session.preview(new Link(tick, true, true, 1, true, physicalTool(), 0, 0));
        if (current.status == Status.REVIEW) {
            if (current.unresolved == 0) say(actor, "uncertain");
            else say(actor, "status.review", current.unresolved);
        } else if (held == null) {
            if (actor.isSneaking()) take(actor, current);
            else {
                quote = current;
                quotedAt = tick;
                show(actor, current);
            }
        } else if (current.changing) {
            if (held.getItem() == Items.shears && held.stackSize == 1
                && session.abortSeason(current, true) == Result.OK) say(actor, "resumed");
            else say(actor, "changing");
        } else if (held.getItem() == Items.paper && held.stackSize > 0) {
            Window shown = quote;
            quote = null;
            if (shown == null || tick < quotedAt
                || tick - quotedAt >= CorridorParts.CONFIRM_TICKS
                || physicalTool() == null
                || session.confirm(shown, true) != Result.OK) {
                say(actor, "preview");
            } else say(actor, "confirmed");
        } else if (held.getItem() == Items.shears && held.stackSize == 1) {
            say(actor, session.cancel(current, true) == Result.OK ? "cancelled" : "nothing");
        } else {
            deposit(actor, held);
        }
    }

    private void deposit(EntityPlayerMP actor, ItemStack held) {
        if (CorridorParts.matches(held)) {
            UUID id = UUID.randomUUID();
            if (session.mount(id, true) != Result.OK) {
                say(actor, "occupied");
                return;
            }
            die = held.copy();
            tool = id;
        } else {
            boolean small = CorridorParts.input(held, true);
            if (!small && !CorridorParts.input(held, false)) {
                say(actor, "guide");
                return;
            }
            if (session.load(small, held.stackSize, true) != Result.OK) {
                say(actor, "full");
                return;
            }
        }
        actor.inventory.mainInventory[actor.inventory.currentItem] = null;
        sync(actor);
        say(actor, "accepted", held.stackSize);
    }

    private void take(EntityPlayerMP actor, Window current) {
        Bin bin = current.next;
        if (bin == null) {
            say(actor, "nothing");
            return;
        }
        ItemStack stack = bin == Bin.TOOL ? die
            : CorridorParts.material(bin != Bin.MAIN && bin != Bin.FEED, current.amount);
        if (stack == null || (bin == Bin.TOOL && physicalTool() == null)) {
            say(actor, "frozen");
            return;
        }
        InventoryPlayer inventory = actor.inventory;
        for (int i = 0; i < 36; ++i) {
            if (i == inventory.currentItem || inventory.mainInventory[i] != null) continue;
            if (session.take(current, true) != Result.OK) break;
            if (bin == Bin.TOOL) {
                die = null;
                tool = null;
            }
            inventory.mainInventory[i] = stack;
            sync(actor);
            say(actor, "returned", stack.stackSize);
            return;
        }
        say(actor, "space");
    }

    private void sync(EntityPlayerMP actor) {
        actor.inventory.markDirty();
        if (actor.openContainer == actor.inventoryContainer && InteractionAccess.online(worldObj, actor))
            actor.inventoryContainer.detectAndSendChanges();
    }

    private static void show(EntityPlayerMP actor, Window view) {
        String branch = view.port == null ? "none"
            : PLAN.branches.get(0)
                .equals(view.port) ? "left" : "right";
        String block = view.lastBlocked == null ? "none" : PLAN.product.id.equals(view.lastBlocked) ? "main" : "side";
        String toolState = !view.mounted ? "empty"
            : view.waitingTool ? "waiting" : view.port == null ? "ready" : "busy";
        say(
            actor,
            "window",
            label(
                "status." + view.status.name()
                    .toLowerCase(Locale.ROOT)),
            view.pending,
            view.delivered,
            view.energy);
        say(
            actor,
            "flow",
            label("lane." + branch),
            view.progress,
            view.duration,
            label("tool." + toolState),
            label("block." + block));
        say(actor, "bins", view.feed, view.fines, view.reference, view.main, view.side, view.overflow);
        if (view.port != null) say(actor, "held", view.heldFeed, view.heldSmall);
        say(actor, view.changing ? "changing" : !view.mounted ? "guide" : view.pending == 0 ? "offer" : "controls");
    }

    private static ChatComponentTranslation label(String id) {
        return new ChatComponentTranslation("biotech.corridor." + id);
    }

    private static void say(EntityPlayerMP actor, String id, Object... args) {
        actor.addChatMessage(new ChatComponentTranslation("biotech.corridor." + id, args));
    }

    boolean emptyFor(EntityPlayer player) {
        if (exchanging || removed) return false;
        if (!ready()) return !frozen && session == null && pending == null;
        if (!permitted(player)) return false;
        if (!protectedContents()) return true;
        if (((EntityPlayerMP) player).playerNetServerHandler != null) say((EntityPlayerMP) player, "locked");
        return false;
    }

    /** Treat an unread or unsupported record as occupied. Never decode or create a station during an explosion. */
    boolean protectedContents() {
        if (pending != null || frozen || exchanging || die != null) return true;
        if (session == null) return false;
        Window view = session.window(worldObj.getTotalWorldTime());
        return session.busy() || view.next != null || view.status == Status.REVIEW;
    }

    @Override
    public boolean shouldRefresh(Block oldBlock, Block newBlock, int oldMeta, int newMeta, World world, int x, int y,
        int z) {
        return oldBlock != newBlock;
    }

    /**
     * Normal removal requires an empty station. A forced removal could be an NBT-preserving move or a placement
     * that Forge will roll back. Never mint an additional stack or resume an uncertain debit from this copy.
     */
    void removed() {
        if (removed || worldObj.isRemote || worldObj.restoringBlockSnapshots) return;
        removed = true;
        if (!protectedContents()) return;
        String key = CorridorRecovery.retain(worldObj.mapStorage, location(), contents());
        LogManager.getLogger(BioTech.ID)
            .warn(
                "Forced removal of occupied corridor at {}. Check for an existing station or moved copy before "
                    + "reconciling world/data/{}.dat. No inventory was dropped.",
                location(),
                key);
    }
}
