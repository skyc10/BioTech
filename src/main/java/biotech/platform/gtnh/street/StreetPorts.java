package biotech.platform.gtnh.street;

import static net.minecraftforge.common.util.ForgeDirection.UP;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings.GameType;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.util.ForgeDirection;

import biotech.content.plan.ProjectCatalog;
import biotech.core.structure.FlytrapShape;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.construction.SitePorts;
import biotech.platform.gtnh.machine.HatchAccess;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;

/** A single server-side visit to a station and its own loaded, upward-facing GT buses. */
public final class StreetPorts {

    private static final FlytrapShape.Cell[] INPUTS = inputs();

    private static FlytrapShape.Cell[] inputs() {
        List<FlytrapShape.Cell> positions = new ArrayList<>();
        for (FlytrapShape.Facing front : FlytrapShape.Facing.values()) {
            for (FlytrapShape.Cell cell : FlytrapShape.cells(front)) {
                if (cell.role == FlytrapShape.Role.INPUT || cell.role == FlytrapShape.Role.LEAF) positions.add(cell);
            }
        }
        return positions.toArray(new FlytrapShape.Cell[0]);
    }

    static final class Transfer {

        final ForgeDirection from, to;
        final ItemStack sample;
        final int amount;

        Transfer(ForgeDirection from, ForgeDirection to, ItemStack sample, int amount) {
            this.from = from;
            this.to = to;
            this.sample = sample.copy();
            this.sample.stackSize = 1;
            this.amount = amount;
        }
    }

    private static final class Binding implements PortBatch.Rules {

        final BaseMetaTileEntity base;
        final MTEHatchInputBus bus;
        final int meta, slots;
        final boolean noLimit, noSort, noFilter;

        Binding(BaseMetaTileEntity base) {
            this.base = base;
            bus = (MTEHatchInputBus) base.getMetaTileEntity();
            meta = base.getMetaTileID();
            slots = bus.getCircuitSlot();
            noLimit = bus.disableLimited;
            noSort = bus.disableSort;
            noFilter = bus.disableFilter;
        }

        boolean matches(BaseMetaTileEntity current) {
            return current == base && base.getMetaTileEntity() == bus
                && meta == base.getMetaTileID()
                && slots == bus.getCircuitSlot()
                && noLimit == bus.disableLimited
                && noSort == bus.disableSort
                && noFilter == bus.disableFilter;
        }

        int modes() {
            return (noLimit ? 1 : 0) | (noSort ? 2 : 0) | (noFilter ? 4 : 0);
        }

        @Override
        public int limit(int slot, ItemStack stack) {
            return bus.getStackSizeLimit(slot, stack);
        }

        @Override
        public boolean extract(int slot, ItemStack stack) {
            return base.canExtractItem(slot, stack, UP.ordinal());
        }

        @Override
        public boolean insert(int slot, ItemStack stack) {
            return base.isItemValidForSlot(slot, stack) && base.canInsertItem(slot, stack, UP.ordinal());
        }

        @Override
        public boolean limited() {
            return !noLimit;
        }
    }

    final WorldServer world;
    final EntityPlayerMP actor;
    final String name;
    final int x, y, z;
    final UUID team;
    private final UUID owner;
    private final NetHandlerPlayServer session;
    private final FlytrapLedger ledger;
    private final Chunk chunk;
    private final long tick;
    private final int selected;
    private final ItemStack hand, held;
    private final EnumMap<ForgeDirection, Binding> bindings = new EnumMap<>(ForgeDirection.class);
    private final PortBatch batch = new PortBatch();

    private StreetPorts(String name, WorldServer world, int x, int y, int z, EntityPlayerMP actor, UUID team,
        FlytrapLedger ledger) {
        this.name = name.startsWith("biotech:") ? name.substring("biotech:".length()) : name;
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.actor = actor;
        this.team = team;
        this.ledger = ledger;
        owner = actor.getUniqueID();
        session = actor.playerNetServerHandler;
        tick = world.getTotalWorldTime();
        selected = actor.inventory.currentItem;
        hand = actor.getHeldItem();
        held = hand == null ? null : hand.copy();
        chunk = loaded();
    }

    /** Pass no sides to check the station alone. A visit must not be cached across ticks. */
    public static StreetPorts open(String name, World world, int x, int y, int z, EntityPlayer actor, UUID team,
        FlytrapLedger ledger, ForgeDirection... directions) {
        if (name == null || directions == null
            || directions.length > 4
            || ledger == null
            || team == null
            || !InteractionAccess.online(world, actor)
            || actor.inventory == null
            || actor.inventory.currentItem < 0
            || actor.inventory.currentItem >= 9
            || actor.inventory.mainInventory.length < 36
            || actor.getHeldItem() != null && !PortBatch.plain(actor.getHeldItem())) return null;
        StreetPorts ports = new StreetPorts(name, (WorldServer) world, x, y, z, (EntityPlayerMP) actor, team, ledger);
        if (!ports.authorized()) return null;
        for (ForgeDirection side : directions) {
            if (side == null || side.offsetX == 0 && side.offsetZ == 0 || ports.bindings.containsKey(side)) return null;
            BaseMetaTileEntity base = ports.device(side);
            if (base == null) return null;
            Binding binding = new Binding(base);
            if (!ports.batch.add(side, binding.bus, binding.slots, binding)) return null;
            ports.bindings.put(side, binding);
        }
        return ports;
    }

    private Chunk loaded() {
        long key = ChunkCoordIntPair.chunkXZ2Int(x >> 4, z >> 4);
        return (Chunk) world.theChunkProviderServer.loadedChunkHashMap.getValueByKey(key);
    }

    private boolean accessible(int wx, int wz) {
        double reach = Math.min(8, actor.theItemInWorldManager.getBlockReachDistance());
        return chunk != null && loaded() == chunk
            && chunk.isChunkLoaded
            && chunk.worldObj == world
            && chunk.xPosition == (wx >> 4)
            && chunk.zPosition == (wz >> 4)
            && y >= 0
            && y < Math.min(world.getActualHeight(), 256)
            && reach > 0
            && actor.getDistanceSq(wx + 0.5, y + 0.5, wz + 0.5) <= reach * reach
            && InteractionAccess.editable(world, actor, wx, y, wz)
            && !SitePorts.locked(world, wx, y, wz);
    }

    private boolean authorized() {
        ProjectCatalog.Part part = Works.catalog()
            .part("biotech:" + name);
        if (part == null || part.style != ProjectCatalog.Style.CONSOLE || part.marker()) return false;
        ItemStack station = Works.stack(part.id);
        return station != null && InteractionAccess.online(world, actor)
            && owner != null
            && owner.equals(actor.getUniqueID())
            && session == actor.playerNetServerHandler
            && session.netManager != null
            && session.netManager.isChannelOpen()
            && tick == world.getTotalWorldTime()
            && actor.theItemInWorldManager.getGameType() == GameType.SURVIVAL
            && !actor.capabilities.isCreativeMode
            && !actor.isSneaking()
            && !actor.isPlayerSleeping()
            && !actor.isUsingItem()
            && actor.openContainer == actor.inventoryContainer
            && actor.inventory.getItemStack() == null
            && actor.inventory.currentItem == selected
            && actor.inventory.mainInventory.length >= 36
            && actor.inventory.mainInventory[selected] == hand
            && actor.getHeldItem() == hand
            && ItemStack.areItemStacksEqual(held, hand)
            && team.equals(FlytrapTile.teamOf(actor))
            && ledger == FlytrapLedger.get(world)
            && ledger.available()
            && team.equals(ledger.resolve(team))
            && accessible(x, z)
            && chunk.getBlock(x & 15, y, z & 15) == Block.getBlockFromItem(station.getItem())
            && chunk.getBlockMetadata(x & 15, y, z & 15) == station.getItemDamage()
            && !chunk.chunkTileEntityMap.containsKey(new ChunkPosition(x & 15, y, z & 15));
    }

    // T02 uses ordinary GT buses without setting a crafting icon. Inspect only potentially active
    // controllers in already-loaded chunks. No other inventory or machine state is accessed.
    private boolean reserved(int wx, int wz) {
        for (FlytrapShape.Cell cell : INPUTS) {
            int cx = wx - cell.dx, cy = y - cell.dy, cz = wz - cell.dz;
            long key = ChunkCoordIntPair.chunkXZ2Int(cx >> 4, cz >> 4);
            Chunk area = (Chunk) world.theChunkProviderServer.loadedChunkHashMap.getValueByKey(key);
            if (area == null || !area.isChunkLoaded) continue;
            if (area.worldObj != world || area.xPosition != (cx >> 4)
                || area.zPosition != (cz >> 4)
                || !InteractionAccess.editable(world, actor, cx, cy, cz)
                || area.chunkTileEntityMap.get(new ChunkPosition(cx & 15, cy, cz & 15)) instanceof FlytrapTile)
                return true;
        }
        return false;
    }

    private BaseMetaTileEntity device(ForgeDirection side) {
        int wx = x + side.offsetX, wz = z + side.offsetZ;
        if (!accessible(wx, wz) || reserved(wx, wz)
            || chunk.getBlock(wx & 15, y, wz & 15) != GregTechAPI.sBlockMachines) return null;
        TileEntity tile = chunk.chunkTileEntityMap.get(new ChunkPosition(wx & 15, y, wz & 15));
        if (!(tile instanceof BaseMetaTileEntity) || tile.isInvalid()
            || tile.getWorldObj() != world
            || tile.xCoord != wx
            || tile.yCoord != y
            || tile.zCoord != wz) return null;
        BaseMetaTileEntity base = (BaseMetaTileEntity) tile;
        if (!HatchAccess.available(base) || base.getTimer() <= 1
            || base.privateAccess()
            || !owner.equals(base.getOwnerUuid())
            || base.getFrontFacing() != UP
            || base.getMetaTileEntity() == null
            || base.getMetaTileEntity()
                .getClass() != MTEHatchInputBus.class)
            return null;
        for (ForgeDirection face : ForgeDirection.VALID_DIRECTIONS) if (base.hasCoverAtSide(face)) return null;
        MTEHatchInputBus bus = (MTEHatchInputBus) base.getMetaTileEntity();
        int slots = bus.getCircuitSlot();
        if (!bus.isValid() || bus.getBaseMetaTileEntity() != base
            || !bus.isAccessAllowed(actor)
            || bus.getTileEntityBaseType() != chunk.getBlockMetadata(wx & 15, y, wz & 15)
            || bus.mRecipeMap != null
            || bus.getMachineCraftingIcon() != null
            || slots <= 0
            || slots != bus.getSizeInventory() - 1
            || bus.getStackInSlot(slots) != null) return null;
        int[] exposed = base.getAccessibleSlotsFromSide(UP.ordinal());
        for (int i = 0; i < slots; i++) {
            boolean present = false;
            for (int slot : exposed) if (slot == i) present = true;
            if (!present || !bus.isValidSlot(i)) return null;
        }
        return base;
    }

    private boolean connected() {
        if (!authorized()) return false;
        for (Map.Entry<ForgeDirection, Binding> entry : bindings.entrySet()) if (!entry.getValue()
            .matches(device(entry.getKey()))) return false;
        return true;
    }

    /** Compare by reference only. The physical object may never be used to manipulate slots outside the batch. */
    public Object identity(ForgeDirection side) {
        Binding binding = bindings.get(side);
        return binding == null ? null : binding.bus;
    }

    public boolean valid() {
        return connected() && batch.valid();
    }

    public ItemStack[] contents(ForgeDirection side) {
        return batch.contents(side);
    }

    public int count(ForgeDirection source, ItemStack sample) {
        return batch.count(source, sample);
    }

    public int room(ForgeDirection target, ItemStack sample) {
        return batch.room(target, sample);
    }

    public boolean move(ForgeDirection from, ForgeDirection to, ItemStack sample, int amount) {
        return batch.move(from, to, sample, amount);
    }

    public boolean commit() {
        return commit(() -> true);
    }

    public boolean commit(BooleanSupplier allowed) {
        if (!batch.commit(() -> allowed != null && allowed.getAsBoolean() && connected())) return false;
        chunk.setChunkModified();
        StreetMark.record(this);
        return true;
    }

    /** A cross-tick identity check only. Always open and validate the current visit independently. */
    Predicate<StreetPorts> anchor() {
        return new Anchor(name, owner, team, x, y, z, settings(), endpoints());
    }

    private int[] settings() {
        // EnumMap keeps direction order independent of the order in which the caller requested the buses.
        int[] result = new int[4 * bindings.size()];
        int i = 0;
        for (Map.Entry<ForgeDirection, Binding> entry : bindings.entrySet()) {
            Binding binding = entry.getValue();
            result[i++] = entry.getKey()
                .ordinal();
            result[i++] = binding.meta;
            result[i++] = binding.slots;
            result[i++] = binding.modes();
        }
        return result;
    }

    private Object[] endpoints() {
        Object[] result = new Object[5 + 2 * bindings.size()];
        result[0] = world;
        result[1] = chunk;
        result[2] = ledger;
        result[3] = actor;
        result[4] = session;
        int i = 5;
        for (Binding binding : bindings.values()) {
            result[i++] = binding.base;
            result[i++] = binding.bus;
        }
        return result;
    }

    /** Static so neither a scheduled shift nor a quote keeps the live visit, player, chunk or inventory alive. */
    static final class Anchor implements Predicate<StreetPorts> {

        private final String name;
        private final UUID owner, team;
        private final int x, y, z;
        private final int[] settings;
        private final WeakReference<?>[] identities;

        Anchor(String name, UUID owner, UUID team, int x, int y, int z, int[] settings, Object[] identities) {
            this.name = name;
            this.owner = owner;
            this.team = team;
            this.x = x;
            this.y = y;
            this.z = z;
            this.settings = settings.clone();
            this.identities = new WeakReference<?>[identities.length];
            for (int i = 0; i < identities.length; i++) this.identities[i] = new WeakReference<>(identities[i]);
        }

        @Override
        public boolean test(StreetPorts current) {
            return current != null && matches(
                current.name,
                current.owner,
                current.team,
                current.x,
                current.y,
                current.z,
                current.settings(),
                current.endpoints());
        }

        boolean matches(String name, UUID owner, UUID team, int x, int y, int z, int[] settings, Object[] identities) {
            if (!this.name.equals(name) || this.x != x
                || this.y != y
                || this.z != z
                || !this.owner.equals(owner)
                || !this.team.equals(team)
                || !Arrays.equals(this.settings, settings)
                || this.identities.length != identities.length) return false;
            for (int i = 0; i < identities.length; i++)
                if (identities[i] == null || identities[i] != this.identities[i].get()) return false;
            return true;
        }
    }

    /** Check each participant against only their own two buses. This is not a personal street hand-off. */
    boolean exchange(StreetPorts seller, int windows, int gold, BooleanSupplier authorized) {
        if (seller == null || seller == this
            || authorized == null
            || !"district_sign".equals(name)
            || !name.equals(seller.name)
            || world != seller.world
            || chunk != seller.chunk
            || ledger != seller.ledger
            || x != seller.x
            || y != seller.y
            || z != seller.z
            || !connected()
            || !seller.connected()) return false;
        if (!WindowPorts.exchange(
            batch,
            seller.batch,
            WindowPorts.window(),
            WindowPorts.ingot(),
            windows,
            gold,
            () -> authorized.getAsBoolean() && connected() && seller.connected())) return false;
        chunk.setChunkModified();
        return true;
    }

    List<Transfer> transfers() {
        return batch.transfers();
    }
}
