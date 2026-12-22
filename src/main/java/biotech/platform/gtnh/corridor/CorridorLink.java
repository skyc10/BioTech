package biotech.platform.gtnh.corridor;

import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.NORTH;
import static net.minecraftforge.common.util.ForgeDirection.WEST;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings.GameType;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.oredict.OreDictionary;

import org.apache.logging.log4j.LogManager;

import biotech.content.gtnh.corridor.CorridorParts;
import biotech.core.industry.IndustryLedger.Result;
import biotech.core.industry.corridor.BatchPath;
import biotech.core.industry.corridor.CorridorSession.Parcel;
import biotech.core.industry.corridor.CorridorSession.Window;
import biotech.core.industry.corridor.MoltingPolicy;
import biotech.platform.gtnh.BioTech;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.construction.SitePorts;
import biotech.platform.gtnh.machine.HatchAccess;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.platform.gtnh.platinum.BusPlan;
import biotech.platform.gtnh.platinum.PlatinumGarden;
import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;

/** Click-driven straight runs and walls. No material resides in a floor tile, a wall or a player cursor. */
public final class CorridorLink {

    private static final String ROOT = "root_tile", BUD = "bud_wall", HONEY = "honey_membrane", TOOLS = "tool_wall";
    private static final String SEASON = "season_valve", MOLT = "molting_wall";
    private static final Map<EntityPlayerMP, Integer> LAST_ROOT = new WeakHashMap<>();
    private static final Map<EntityPlayerMP, MoltingTicket> INSPECTIONS = new WeakHashMap<>();
    private static boolean busy;
    private final String name;
    private final WorldServer world;
    private final Chunk chunk;
    private final int x, y, z;
    private final EntityPlayerMP actor;
    private final UUID team;
    private final FlytrapLedger ledger;
    private final ItemStack sample;

    private CorridorLink(String name, WorldServer world, int x, int y, int z, EntityPlayerMP actor, UUID team,
        FlytrapLedger ledger) {
        this.name = name;
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.actor = actor;
        this.team = team;
        this.ledger = ledger;
        chunk = loaded();
        sample = ItemStack.copyItemStack(actor.getHeldItem());
    }

    public static boolean activate(String name, World world, int x, int y, int z, EntityPlayer player, UUID team,
        FlytrapLedger ledger) {
        if (!ROOT.equals(name) && !BUD.equals(name)
            && !HONEY.equals(name)
            && !TOOLS.equals(name)
            && !SEASON.equals(name)
            && !MOLT.equals(name)) return false;
        // Consume an inspection before any permission, inventory, location or state check can reject the click.
        MoltingTicket inspection = MOLT.equals(name) ? INSPECTIONS.remove(player) : null;
        if (busy || !InteractionAccess.online(world, player)) return true;
        busy = true;
        try {
            CorridorLink link = new CorridorLink(
                name,
                (WorldServer) world,
                x,
                y,
                z,
                (EntityPlayerMP) player,
                team,
                ledger);
            if (!link.permitted()) link.say("denied");
            else if (ROOT.equals(name)) link.route();
            else if (TOOLS.equals(name)) link.toolWall();
            else if (SEASON.equals(name)) link.season();
            else if (MOLT.equals(name)) link.molt(inspection);
            else link.wall(BUD.equals(name));
        } catch (RuntimeException failure) {
            LogManager.getLogger(BioTech.ID)
                .error("Corridor link failed at {},{},{}", x, y, z, failure);
            player.addChatMessage(new ChatComponentTranslation("biotech.link.review"));
        } finally {
            busy = false;
        }
        return true;
    }

    private void say(String key, Object... args) {
        actor.addChatMessage(new ChatComponentTranslation("biotech.link." + key, args));
    }

    private Chunk loaded() {
        long key = ChunkCoordIntPair.chunkXZ2Int(x >> 4, z >> 4);
        return (Chunk) world.theChunkProviderServer.loadedChunkHashMap.getValueByKey(key);
    }

    private boolean accessible(int px, int pz) {
        return chunk.xPosition == (px >> 4) && chunk.zPosition == (pz >> 4)
            && InteractionAccess.editable(world, actor, px, y, pz);
    }

    private TileEntity tile(int px, int pz) {
        return chunk.chunkTileEntityMap.get(new ChunkPosition(px & 15, y, pz & 15));
    }

    private boolean project(int px) {
        if (!accessible(px, z) || tile(px, z) != null) return false;
        ItemStack station = Works.stack("biotech:" + name);
        return station != null && chunk.getBlock(px & 15, y, z & 15) == Block.getBlockFromItem(station.getItem())
            && chunk.getBlockMetadata(px & 15, y, z & 15) == station.getItemDamage();
    }

    private boolean permitted() {
        InventoryPlayer inventory = actor.inventory;
        if (!InteractionAccess.online(world, actor) || actor.theItemInWorldManager.getGameType() != GameType.SURVIVAL
            || actor.capabilities.isCreativeMode
            || actor.isSneaking()
            || actor.openContainer != actor.inventoryContainer
            || inventory.getItemStack() != null
            || inventory.currentItem < 0
            || inventory.currentItem >= 9
            || inventory.mainInventory.length < 36
            || inventory.mainInventory[inventory.currentItem] != actor.getHeldItem()
            || !ItemStack.areItemStacksEqual(sample, actor.getHeldItem())) return false;
        double reach = Math.min(8, actor.theItemInWorldManager.getBlockReachDistance());
        return reach > 0 && actor.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) <= reach * reach
            && team != null
            && team.equals(FlytrapTile.teamOf(actor))
            && ledger != null
            && ledger == FlytrapLedger.get(world)
            && ledger.available()
            && team.equals(ledger.resolve(team))
            && y >= 0
            && y < 256
            && chunk != null
            && chunk == loaded()
            && chunk.isChunkLoaded
            && chunk.worldObj == world
            && project(x);
    }

    private <T extends MTEHatch> T port(int px, int pz, ForgeDirection face, Class<T> type) {
        if (!accessible(px, pz) || tile(px, pz) == null) return null;
        // The shared GT guard takes a point *behind* the requested face. It checks every cover and construction claim.
        return PlatinumGarden.port(world, px - face.offsetX, y, pz - face.offsetZ, actor, face, type);
    }

    private MTEHatch supply(int px) {
        MTEHatch bus = port(px, z, WEST, MTEHatchInputBus.class);
        return bus != null ? bus : port(px, z, EAST, MTEHatchOutputBus.class);
    }

    private static BusPlan extractable(MTEHatch bus) {
        return new BusPlan(bus, i -> {
            if (!bus.isValidSlot(i)) return false;
            ItemStack stack = bus.getStackInSlot(i);
            return stack != null && stack.getItem() != null
                && stack.stackSize > 0
                && stack.stackSize <= bus.getStackSizeLimit(i, stack)
                && bus.getBaseMetaTileEntity()
                    .canExtractItem(
                        i,
                        stack,
                        bus.getBaseMetaTileEntity()
                            .getFrontFacing()
                            .ordinal());
        });
    }

    private void route() {
        if (sample == null || sample.getItem() == null
            || sample.hasTagCompound()
            || !sample.isStackable()
            || sample.stackSize < 1
            || sample.stackSize > Math.min(64, sample.getMaxStackSize())
            || sample.getItemDamage() == OreDictionary.WILDCARD_VALUE) {
            say("sample");
            return;
        }
        if (Integer.valueOf(actor.ticksExisted)
            .equals(LAST_ROOT.get(actor))) return;
        int low = x - 1, high = x + 1;
        while (project(low)) low--;
        while (project(high)) high++;
        final int left = low, right = high;
        MTEHatch source = supply(left);
        MTEHatchInputBus target = port(right, z, WEST, MTEHatchInputBus.class);
        if (right - left - 1 > BatchPath.MAX_LENGTH || source == null || target == null || source == target) {
            say("path");
            return;
        }
        BusPlan in = extractable(source);
        BusPlan out = new BusPlan(
            target,
            i -> target.isValidSlot(i) && target.getBaseMetaTileEntity()
                .canInsertItem(i, sample, WEST.ordinal()));
        if (!in.move(out, sample, sample.stackSize, i -> limit(target, i, sample))) {
            say("batch", sample.stackSize);
            return;
        }
        boolean done = CorridorExchange.commit(() -> {
            if (!permitted() || supply(left) != source || port(right, z, WEST, MTEHatchInputBus.class) != target)
                return false;
            for (int i = left + 1; i < right; i++) if (!project(i)) return false;
            return true;
        }, () -> true, in, out);
        if (done) {
            LAST_ROOT.put(actor, actor.ticksExisted);
            say("moved", sample.stackSize, right - left - 1);
        } else say("changed");
    }

    private CorridorTile station(int px) {
        return station(px, z);
    }

    private CorridorTile station(int px, int pz) {
        if (!accessible(px, pz) || chunk.getBlock(px & 15, y, pz & 15) != CorridorStation.block) return null;
        TileEntity tile = tile(px, pz);
        return tile instanceof CorridorTile && tile.getWorldObj() == world
            && !tile.isInvalid()
            && tile.xCoord == px
            && tile.yCoord == y
            && tile.zCoord == pz ? (CorridorTile) tile : null;
    }

    private void molt(MoltingTicket ticket) {
        if (sample != null && (sample.getItem() != Items.paper || sample.getItemDamage() != 0
            || sample.hasTagCompound()
            || sample.stackSize < 1
            || sample.stackSize > sample.getMaxStackSize())) {
            say("molt.guide");
            return;
        }
        ItemStack bud = Works.stack("biotech:" + BUD), valve = Works.stack("biotech:" + SEASON);
        if (bud == null || valve == null
            || bud.getItem() == null
            || bud.getItem() != valve.getItem()
            || bud.getItemDamage() == valve.getItemDamage()
            || !(Block.getBlockFromItem(bud.getItem()) instanceof Works)
            || !accessible(x, z - 1)
            || tile(x, z - 1) != null
            || chunk.getBlock(x & 15, y, (z - 1) & 15) != Block.getBlockFromItem(bud.getItem())) {
            say("molt.layout");
            return;
        }
        if (chunk.getBlockMetadata(x & 15, y, (z - 1) & 15) == valve.getItemDamage()) {
            say("molt.installed");
            return;
        }
        Section section = new Section(bud, valve);
        say(section.inspect(ticket));
    }

    /** GT's GUI access check can assign an owner during a read. Use the existing tile and explicit checks only. */
    private <T extends MTEHatch> T servicePort(int px, int pz, ForgeDirection face, Class<T> type) {
        if (!accessible(px, pz) || chunk.getBlock(px & 15, y, pz & 15) != GregTechAPI.sBlockMachines) return null;
        TileEntity tile = tile(px, pz);
        if (!(tile instanceof BaseMetaTileEntity) || tile.isInvalid()
            || tile.getWorldObj() != world
            || tile.xCoord != px
            || tile.yCoord != y
            || tile.zCoord != pz) return null;
        BaseMetaTileEntity base = (BaseMetaTileEntity) tile;
        if (!HatchAccess.available(base) || base.getTimer() <= 1
            || base.privateAccess()
            || base.getFrontFacing() != face
            || !actor.getUniqueID()
                .equals(base.getOwnerUuid())
            || actor.getDistanceSq(px + 0.5, y + 0.5, pz + 0.5) >= 64
            || base.getMetaTileEntity() == null
            || base.getMetaTileEntity()
                .getClass() != type)
            return null;
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) if (base.hasCoverAtSide(side)) return null;
        T bus = type.cast(base.getMetaTileEntity());
        return bus.isValid() && bus.getBaseMetaTileEntity() == base
            && bus.isAccessAllowed(actor)
            && bus.getTileEntityBaseType() == chunk.getBlockMetadata(px & 15, y, pz & 15)
            && bus.getMachineCraftingIcon() == null
            && (!(bus instanceof MTEHatchInputBus) || ((MTEHatchInputBus) bus).mRecipeMap == null) ? bus : null;
    }

    /** One north wall, its east sorter and four distinct ordinary GT ports, all in this already loaded chunk. */
    private final class Section implements MoltingExchange.Segment {

        private final ItemStack bud, valve;
        private final CorridorTile sorter = station(x + 1, z - 1);
        private final MTEHatchInputBus stock = servicePort(x - 1, z, WEST, MTEHatchInputBus.class);
        private final MTEHatchOutputBus salvage = servicePort(x + 1, z, EAST, MTEHatchOutputBus.class);
        private final MTEHatchInputBus feed = servicePort(x - 1, z - 1, WEST, MTEHatchInputBus.class);
        private final MTEHatchOutputBus returns = servicePort(x, z - 2, NORTH, MTEHatchOutputBus.class);
        private final long tick = world.getTotalWorldTime();
        private final Object connection = actor.playerNetServerHandler;
        private Object identity;
        private long revision;
        private BusPlan untouchedFeed, untouchedReturns;

        Section(ItemStack bud, ItemStack valve) {
            this.bud = bud;
            this.valve = valve;
        }

        String inspect(MoltingTicket ticket) {
            if (sorter == null || stock == null
                || salvage == null
                || feed == null
                || returns == null
                || stock == feed
                || salvage == returns
                || !connected(false)) return "molt.layout";
            Window view = sorter.serviceStatus(actor, false);
            if (view == null) return "molt.layout";
            if (!MoltingPolicy.canReplace(view)) return "molt.busy";
            identity = sorter.serviceIdentity();
            revision = view.revision;
            BusPlan in = extractable(stock);
            if (!in.extract(valve, 1)) return "molt.short";
            BusPlan out = new BusPlan(salvage, salvage::isValidSlot);
            if (!accepts(salvage, bud) || !out.insert(bud, 1, slot -> limit(salvage, slot, bud))) return "molt.blocked";
            if (sample == null) {
                INSPECTIONS.put(
                    actor,
                    new MoltingTicket(
                        connection,
                        identity,
                        revision,
                        tick,
                        salvage.getLockedItem(),
                        returns.getLockedItem(),
                        stock,
                        salvage,
                        feed,
                        returns));
                return "molt.ready";
            }
            if (ticket == null || !ticket.current(
                connection,
                identity,
                revision,
                tick,
                salvage.getLockedItem(),
                returns.getLockedItem(),
                stock,
                salvage,
                feed,
                returns)) return "molt.preview";
            untouchedFeed = new BusPlan(feed, i -> true);
            untouchedReturns = new BusPlan(returns, i -> true);
            return sorter.service(actor, identity, revision, () -> MoltingExchange.replace(this, in, out)) ? "molt.done"
                : "changed";
        }

        private boolean connected(boolean installed) {
            return tick >= 0 && world.getTotalWorldTime() == tick
                && permitted()
                && actor.playerNetServerHandler == connection
                && accessible(x, z - 1)
                && shell(installed ? valve : bud)
                && !SitePorts.locked(world, x, y, z)
                && !SitePorts.locked(world, x, y, z - 1)
                && !SitePorts.locked(world, x + 1, y, z - 1)
                && station(x + 1, z - 1) == sorter
                && chunk.getBlockMetadata((x + 1) & 15, y, (z - 1) & 15) == 0
                && servicePort(x - 1, z, WEST, MTEHatchInputBus.class) == stock
                && servicePort(x + 1, z, EAST, MTEHatchOutputBus.class) == salvage
                && servicePort(x - 1, z - 1, WEST, MTEHatchInputBus.class) == feed
                && servicePort(x, z - 2, NORTH, MTEHatchOutputBus.class) == returns;
        }

        @Override
        public boolean valid(boolean installed) {
            if (!connected(installed) || !accepts(salvage, bud)
                || !untouchedFeed.matches(false)
                || !untouchedReturns.matches(false)
                || identity != sorter.serviceIdentity()) return false;
            Window live = sorter.serviceStatus(actor, true);
            return MoltingPolicy.canReplace(live) && live.revision == revision;
        }

        private boolean shell(ItemStack expected) {
            return chunk == loaded() && chunk.isChunkLoaded
                && chunk.worldObj == world
                && tile(x, z - 1) == null
                && chunk.getBlock(x & 15, y, (z - 1) & 15) == Block.getBlockFromItem(expected.getItem())
                && chunk.getBlockMetadata(x & 15, y, (z - 1) & 15) == expected.getItemDamage();
        }

        @Override
        public boolean original() {
            return shell(bud);
        }

        @Override
        public boolean write(boolean install) {
            if (!shell(install ? bud : valve)) return false;
            chunk.setChunkModified();
            // Same Works block. Send the metadata to clients without breaking the block or notifying neighbours.
            return world.setBlockMetadataWithNotify(x, y, z - 1, (install ? valve : bud).getItemDamage(), 2);
        }
    }

    private static ChatComponentTranslation toolLabel(Window view) {
        String state = !view.mounted ? "empty"
            : view.changing ? "changing"
                : view.pending > 0 ? "busy" : view.main > 0 || view.side > 0 || view.overflow > 0 ? "collect" : "ready";
        return new ChatComponentTranslation("biotech.link.tool." + state);
    }

    private void toolWall() {
        CorridorTile north = station(x, z - 1), south = station(x, z + 1);
        if (north == null || south == null) {
            say("tool.layout");
            return;
        }
        if (sample == null) {
            Window a = north.toolStatus(actor), b = south.toolStatus(actor);
            if (a == null || b == null) say("tool.layout");
            else say("tool.view", toolLabel(a), toolLabel(b));
            return;
        }
        // Distinct commands keep a repeated request from silently reversing a successful handoff.
        boolean lend = sample.getItem() == Items.paper;
        if ((!lend && sample.getItem() != Items.book) || sample.getItemDamage() != 0
            || sample.hasTagCompound()
            || sample.stackSize < 1
            || sample.stackSize > sample.getMaxStackSize()) {
            say("tool.guide");
            return;
        }
        if (!permitted() || station(x, z - 1) != north || station(x, z + 1) != south) {
            say("changed");
            return;
        }
        Result result = lend ? north.passTool(actor, south) : south.passTool(actor, north);
        switch (result) {
            case OK:
                chunk.setChunkModified();
                say(lend ? "tool.lent" : "tool.back");
                break;
            case OUTPUT_BLOCKED:
                say("tool.goods");
                break;
            case BUSY:
                Window a = north.toolStatus(actor), b = south.toolStatus(actor);
                say((a != null && a.changing) || (b != null && b.changing) ? "season.wait" : "tool.working");
                break;
            case MOLD_MISSING:
                say("tool.missing");
                break;
            case MOLD_BUSY:
                say("tool.occupied");
                break;
            case DUPLICATE:
                say("tool.wait");
                break;
            default:
                say("tool.layout");
        }
    }

    private static ChatComponentTranslation rule(boolean paired) {
        return new ChatComponentTranslation("biotech.link.season." + (paired ? "pair" : "single"));
    }

    /** Paper and book select explicit destinations. The stick alone stages feed and never places an order. */
    private void season() {
        CorridorTile station = station(x + 1);
        Window view = station == null ? null : station.toolStatus(actor);
        if (view == null || !view.mounted) {
            say("season.layout");
            return;
        }
        if (sample == null) {
            if (view.changing) say("season.pending", rule(view.paired), rule(!view.paired), view.feed, view.fines);
            else say("season.view", rule(view.paired));
            return;
        }
        boolean paired = sample.getItem() == Items.book;
        if ((!paired && sample.getItem() != Items.paper && sample.getItem() != Items.stick) || sample.hasTagCompound()
            || sample.getItemDamage() != 0
            || sample.stackSize < 1
            || sample.stackSize > sample.getMaxStackSize()) {
            say("season.guide");
            return;
        }
        if (sample.getItem() == Items.stick) {
            Parcel offer = station.seasonOffer(actor);
            if (offer == null) say(view.changing ? "season.wait" : "season.idle");
            else supply(station, offer);
            return;
        }
        if (view.paired == paired) {
            if (view.changing) say("season.wait");
            else say("season.same", rule(paired));
            return;
        }
        if (!view.changing) {
            if (!permitted() || station(x + 1) != station
                || (view = station.requestSeason(actor, view, paired)) == null) {
                say("changed");
                return;
            }
            chunk.setChunkModified();
        }
        if (view.port != null) {
            say("season.finishing", rule(paired));
            return;
        }
        refund(station, view);
    }

    private void refund(CorridorTile station, Window view) {
        boolean done;
        if (view.feed == 0 && view.fines == 0) {
            done = permitted() && station(x + 1) == station && station.finishSeason(actor, view);
        } else {
            MTEHatchOutputBus north = port(x, z - 1, NORTH, MTEHatchOutputBus.class);
            BusPlan returns = north == null ? null : new BusPlan(north, north::isValidSlot);
            // Both grades compete for the same slots. Discard the entire detached plan if either does not fit.
            if (north == null || !receive(returns, north, false, view.feed)
                || !receive(returns, north, true, view.fines)) {
                say("season.blocked", view.feed, view.fines);
                return;
            }
            done = CorridorExchange.commit(
                () -> permitted() && station(x + 1) == station
                    && port(x, z - 1, NORTH, MTEHatchOutputBus.class) == north
                    && (view.feed == 0 || accepts(north, CorridorParts.material(false, 1)))
                    && (view.fines == 0 || accepts(north, CorridorParts.material(true, 1))),
                () -> station.finishSeason(actor, view),
                returns);
        }
        if (done) {
            chunk.setChunkModified();
            say("season.changed", rule(!view.paired), view.feed, view.fines);
        } else say("changed");
    }

    private void wall(boolean loading) {
        int px = loading ? x + 1 : x - 1;
        CorridorTile station = station(px);
        if (sample != null || station == null) {
            say(loading ? "bud" : "honey");
            return;
        }
        Parcel offer = station.offer(actor, loading);
        if (offer == null) {
            say(loading ? "idle" : "empty");
            return;
        }
        if (loading) supply(station, offer);
        else dispatch(station, offer);
    }

    private void supply(CorridorTile station, Parcel offer) {
        MTEHatch bus = supply(x - 1);
        if (bus == null) {
            say(SEASON.equals(name) ? "season.layout" : "bud");
            return;
        }
        BusPlan in = extractable(bus);
        if (!in.extract(CorridorParts.material(false, 1), offer.main)
            || !in.extract(CorridorParts.material(true, 1), offer.small)) {
            say("short", offer.main, offer.small);
            return;
        }
        boolean done = CorridorExchange.commit(
            () -> permitted() && station(x + 1) == station && supply(x - 1) == bus,
            () -> settle(station, offer),
            in);
        if (done) say("staged", offer.main, offer.small);
        else say("changed");
    }

    private void dispatch(CorridorTile station, Parcel offer) {
        MTEHatchOutputBus east = port(x + 1, z, EAST, MTEHatchOutputBus.class);
        MTEHatchOutputBus north = port(x, z - 1, NORTH, MTEHatchOutputBus.class);
        if (east == null || north == null || east == north) {
            say("honey");
            return;
        }
        BusPlan main = new BusPlan(east, east::isValidSlot), side = new BusPlan(north, north::isValidSlot);
        if (!receive(main, east, false, offer.main) || !receive(side, north, true, offer.small)) {
            say("blocked", offer.main, offer.small);
            return;
        }
        boolean done = CorridorExchange.commit(
            () -> permitted() && station(x - 1) == station
                && port(x + 1, z, EAST, MTEHatchOutputBus.class) == east
                && port(x, z - 1, NORTH, MTEHatchOutputBus.class) == north,
            () -> settle(station, offer),
            main,
            side);
        if (done) say("dispatched", offer.main, offer.small);
        else say("changed");
    }

    private boolean settle(CorridorTile station, Parcel offer) {
        // Flag this chunk once for the sorter and its buses before the final bookkeeping step.
        chunk.setChunkModified();
        return station.settle(actor, offer);
    }

    private static int limit(MTEHatch bus, int slot, ItemStack sample) {
        return Math
            .min(bus.getStackSizeLimit(slot, sample), Math.min(bus.getInventoryStackLimit(), sample.getMaxStackSize()));
    }

    private static boolean receive(BusPlan plan, MTEHatchOutputBus bus, boolean small, int count) {
        if (count == 0) return true;
        ItemStack sample = CorridorParts.material(small, 1);
        return accepts(bus, sample) && plan.insert(sample, count, i -> limit(bus, i, sample));
    }

    private static boolean accepts(MTEHatchOutputBus bus, ItemStack sample) {
        ItemStack filter = bus.getLockedItem();
        return filter == null || (sample.isItemEqual(filter) && ItemStack.areItemStackTagsEqual(sample, filter));
    }
}
