package biotech.platform.gtnh.construction;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.ForgeDirection;

import biotech.integrations.serverutilities.StudyClaims;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;

/**
 * One loaded, player-authorized pair of ordinary GT ports. All calls are synchronous on the server thread.
 * The terminal checks proximity for confirmation. A running job can outlive that proximity, never the authorization.
 */
public final class SitePorts {

    private static boolean registered;

    public static final class Snapshot {

        public final Map<String, Long> stock, items;
        public final long revision, storedEU, limitEU, sequence, eu;
        public final UUID store, network, plan;
        public final String action;
        public final int x, y, z;

        private Snapshot(SitePorts ports, SiteStock inventory, SiteStamp stamp) {
            stock = inventory.stock;
            revision = inventory.revision;
            store = ports.store;
            network = ports.network;
            storedEU = ports.power.getStoredEU();
            limitEU = ports.limit();
            plan = stamp.plan;
            sequence = stamp.sequence;
            action = stamp.action;
            items = stamp.items;
            eu = stamp.eu;
            x = stamp.x;
            y = stamp.y;
            z = stamp.z;
        }
    }

    private final Chunk chunk;
    private final EntityPlayerMP player;
    private final UUID team, owner, store, network;
    private final int x, y, z;
    private final ForgeDirection left, right;
    private final BaseMetaTileEntity input, power;
    private final int inputMetaId, powerMetaId;
    private final MTEHatchInputBus bus;
    private final MTEHatchEnergy hatch;
    private final Map<String, Item> catalog;
    private final NBTTagCompound site = new NBTTagCompound();

    public static void register() {
        if (registered) return;
        MinecraftForge.EVENT_BUS.register(new SiteClaims());
        registered = true;
    }

    public static boolean locked(World world, int x, int y, int z) {
        return SiteClaims.locked(world, x, y, z);
    }

    /** Keep the order's original team ID for the receipt. Permission follows recorded team merges at each use. */
    public static SitePorts open(World world, int x, int y, int z, ForgeDirection front, EntityPlayer player,
        UUID team) {
        SitePorts inspected = inspectPair(world, x, y, z, front, player, team);
        return inspected == null || inspected.read() == null ? null : inspected;
    }

    /** Retain online endpoints with conflicting receipts for read-only diagnosis at the terminal. */
    static SitePorts inspectPair(World world, int x, int y, int z, ForgeDirection front, EntityPlayer player,
        UUID team) {
        if (!(world instanceof WorldServer) || world.isRemote
            || world.provider == null
            || !(player instanceof EntityPlayerMP)
            || player instanceof FakePlayer
            || team == null
            || front == null
            || front == ForgeDirection.UNKNOWN
            || front.offsetY != 0
            || y < 0
            || y >= 256
            || x < -30000000
            || x >= 30000000
            || z < -30000000
            || z >= 30000000) return null;
        Chunk chunk = SiteClaims.loaded(world, x, z);
        ForgeDirection left = front.getRotation(ForgeDirection.UP);
        EntityPlayerMP actor = (EntityPlayerMP) player;
        if (!allowed(chunk, actor, team, x, y, z, left)) return null;
        BaseMetaTileEntity input = endpoint(chunk, x, y, z, left, actor, MTEHatchInputBus.class);
        BaseMetaTileEntity power = endpoint(chunk, x, y, z, left.getOpposite(), actor, MTEHatchEnergy.class);
        if (input == null || power == null
            || power.getInputAmperage() != 2
            || power.getInputVoltage() <= 0
            || power.getStoredEU() < 0
            || ((MTEHatchInputBus) input.getMetaTileEntity()).mRecipeMap != null) return null;
        Map<String, Item> catalog = new LinkedHashMap<>();
        for (String id : new String[] { SiteStock.FRAME, SiteStock.GLASS, SiteStock.STEM }) {
            String name = id.substring("biotech:".length());
            Block block = GameRegistry.findBlock("biotech", name);
            Item item = GameRegistry.findItem("biotech", name);
            if (block == null || item == null
                || !id.equals(Block.blockRegistry.getNameForObject(block))
                || !id.equals(Item.itemRegistry.getNameForObject(item))
                || Block.getBlockFromItem(item) != block
                || Item.getItemFromBlock(block) != item
                || catalog.containsValue(item)) return null;
            catalog.put(id, item);
        }
        return new SitePorts(chunk, x, y, z, front, actor, team, input, power, catalog);
    }

    boolean conflict() {
        return current() && read() == null;
    }

    private SitePorts(Chunk chunk, int x, int y, int z, ForgeDirection front, EntityPlayerMP player, UUID team,
        BaseMetaTileEntity input, BaseMetaTileEntity power, Map<String, Item> catalog) {
        this.chunk = chunk;
        this.x = x;
        this.y = y;
        this.z = z;
        this.player = player;
        this.team = team;
        this.input = input;
        this.power = power;
        inputMetaId = input.getMetaTileID();
        powerMetaId = power.getMetaTileID();
        this.catalog = catalog;
        owner = player.getUniqueID();
        left = front.getRotation(ForgeDirection.UP);
        right = left.getOpposite();
        bus = (MTEHatchInputBus) input.getMetaTileEntity();
        hatch = (MTEHatchEnergy) power.getMetaTileEntity();
        int dim = chunk.worldObj.provider.dimensionId;
        store = address(dim, input);
        network = address(dim, power);
        site.setString("team", team.toString());
        site.setString("owner", owner.toString());
        site.setInteger("dimension", dim);
        site.setInteger("x", x);
        site.setInteger("y", y);
        site.setInteger("z", z);
        site.setString("front", front.name());
        site.setString("store", store.toString());
        site.setString("network", network.toString());
        site.setString("busType", "gregtech:" + bus.getMetaName());
        site.setString("energyType", "gregtech:" + hatch.getMetaName());
    }

    private static UUID address(int dimension, BaseMetaTileEntity tile) {
        String key = "biotech:construction/" + dimension + "/" + tile.xCoord + "/" + tile.yCoord + "/" + tile.zCoord;
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
    }

    private static boolean allowed(Chunk chunk, EntityPlayerMP actor, UUID team, int x, int y, int z,
        ForgeDirection left) {
        if (chunk == null) return false;
        World world = chunk.worldObj;
        if (!online(world, actor) || SiteClaims.loaded(world, x, z) != chunk) return false;
        return permitted(chunk, actor, team, x, y, z, left);
    }

    static boolean online(World world, EntityPlayerMP actor) {
        return InteractionAccess.online(world, actor);
    }

    private static boolean permitted(Chunk chunk, EntityPlayerMP actor, UUID team, int x, int y, int z,
        ForgeDirection left) {
        World world = chunk.worldObj;
        FlytrapLedger ledger = FlytrapLedger.get(world);
        if (!ledger.available() || !ledger.resolve(team)
            .equals(FlytrapTile.teamOf(actor))
            || !StudyClaims.allowed(actor.getUniqueID(), actor.dimension, chunk.xPosition, chunk.zPosition))
            return false;
        for (int side = -1; side <= 1; side++) {
            int wx = x + side * left.offsetX, wz = z + side * left.offsetZ;
            if ((wx >> 4) != chunk.xPosition || (wz >> 4) != chunk.zPosition
                || !actor.canPlayerEdit(wx, y, wz, 1, null)
                || !world.canMineBlock(actor, wx, y, wz)) return false;
        }
        return true;
    }

    private static BaseMetaTileEntity endpoint(Chunk chunk, int x, int y, int z, ForgeDirection side,
        EntityPlayerMP actor, Class<? extends MTEHatch> type) {
        x += side.offsetX;
        z += side.offsetZ;
        TileEntity tile = SiteClaims.tile(chunk, x, y, z);
        if (!(tile instanceof BaseMetaTileEntity) || tile.isInvalid()
            || chunk.getBlock(x & 15, y, z & 15) != GregTechAPI.sBlockMachines) return null;
        BaseMetaTileEntity base = (BaseMetaTileEntity) tile;
        // GT's isUseableByPlayer would check GUI reach and can assign an owner to an unowned hatch.
        if (!base.canAccessData() || base.getTimer() <= 1
            || base.getFrontFacing() != side
            || !base.isAllowedToWork()
            || !actor.getUniqueID()
                .equals(base.getOwnerUuid())
            || base.privateAccess()
            || base.getMetaTileEntity() == null
            || base.getMetaTileEntity()
                .getClass() != type)
            return null;
        for (ForgeDirection face : ForgeDirection.VALID_DIRECTIONS) if (base.hasCoverAtSide(face)) return null;
        MTEHatch hatch = type.cast(base.getMetaTileEntity());
        return hatch.isValid() && hatch.getBaseMetaTileEntity() == base
            && hatch.isAccessAllowed(actor)
            && hatch.getMachineCraftingIcon() == null ? base : null;
    }

    private boolean current() {
        return owner.equals(player.getUniqueID()) && allowed(chunk, player, team, x, y, z, left)
            && endpoint(chunk, x, y, z, left, player, MTEHatchInputBus.class) == input
            && endpoint(chunk, x, y, z, right, player, MTEHatchEnergy.class) == power
            && input.getMetaTileEntity() == bus
            && power.getMetaTileEntity() == hatch
            && bus.mRecipeMap == null
            && input.getMetaTileID() == inputMetaId
            && power.getMetaTileID() == powerMetaId
            && power.getInputAmperage() == 2
            && power.getInputVoltage() > 0
            && power.getStoredEU() >= 0;
    }

    private long limit() {
        return Math.multiplyExact(power.getInputVoltage(), power.getInputAmperage());
    }

    private SiteStamp read() {
        SiteStamp stamp = SiteStamp.read(site, SiteClaims.read(chunk, input), SiteClaims.read(chunk, power));
        if (stamp == null || stamp.eu > limit()) return null;
        long capacity = (long) (bus.getSizeInventory() - 1) * bus.getInventoryStackLimit();
        for (long amount : stamp.items.values()) {
            if (amount > capacity) return null;
            capacity -= amount;
        }
        return stamp;
    }

    private SiteStock inventory() {
        return new SiteStock(
            bus,
            catalog,
            bus::isValidSlot,
            (i, stack) -> input.canExtractItem(i, stack, left.ordinal()),
            (i, stack) -> input.canInsertItem(i, stack, left.ordinal()),
            !bus.disableLimited);
    }

    /** Read-only. No claim is created and ordinary inventory changes do not replace the last receipt. */
    public Snapshot snapshot() {
        SiteStamp stamp = current() ? read() : null;
        if (stamp == null) return null;
        SiteStock stock = inventory();
        return stock.revision < 0 ? null : new Snapshot(this, stock, stamp);
    }

    boolean claimed() {
        return locked(chunk.worldObj, input.xCoord, input.yCoord, input.zCoord)
            || locked(chunk.worldObj, power.xCoord, power.yCoord, power.zCoord);
    }

    public boolean bind(UUID plan, long revision) {
        SiteStamp stamp = current() ? read() : null;
        if (plan == null || stamp == null
            || stamp.plan != null
            || revision < 0
            || inventory().revision != revision
            || claimed()) return false;
        SiteStamp start = new SiteStamp(plan, 0, "bind", x, y, z, 0, Collections.emptyMap());
        SiteClaims.update(chunk, input, power, start.encode(site));
        return true;
    }

    /** Only the terminal may release a reconciled, retired plan, including all pending returns. */
    public boolean release(UUID plan, long sequence) {
        SiteStamp stamp = current() ? read() : null;
        if (plan == null || stamp == null || !plan.equals(stamp.plan) || sequence != stamp.sequence) return false;
        SiteClaims.update(chunk, input, power, null);
        return true;
    }

    public boolean take(UUID plan, long sequence, Map<String, Long> items, long revision) {
        return move(plan, sequence, items, revision, false);
    }

    public boolean refund(UUID plan, long sequence, Map<String, Long> items) {
        return move(plan, sequence, items, 0, true);
    }

    private boolean move(UUID plan, long sequence, Map<String, Long> items, long revision, boolean returning) {
        SiteStamp stamp = current() ? read() : null;
        if (stamp == null || !stamp.next(plan, sequence) || !SiteStock.valid(items)) return false;
        SiteStock stock = inventory();
        if (stock.revision < 0 || (!returning && stock.revision != revision)) return false;
        SiteStamp next = new SiteStamp(plan, sequence, returning ? "refund" : "take", x, y, z, 0, items);
        return exchange(next, () -> stock.transfer(next.items, returning));
    }

    public boolean pay(UUID plan, long sequence, long eu, BooleanSupplier action) {
        return pay(plan, sequence, eu, x, y, z, action);
    }

    /** The caller must restore its own world change before returning false. A thrown exception requires review. */
    public boolean pay(UUID plan, long sequence, long eu, int wx, int wy, int wz, BooleanSupplier action) {
        SiteStamp stamp = current() ? read() : null;
        if (stamp == null || !stamp.next(plan, sequence)
            || action == null
            || eu <= 0
            || eu > limit()
            || power.getStoredEU() < eu
            || wy < 0
            || wy >= 256
            || (wx >> 4) != chunk.xPosition
            || (wz >> 4) != chunk.zPosition) return false;
        SiteStamp next = new SiteStamp(plan, sequence, "pay", wx, wy, wz, eu, Collections.emptyMap());
        return exchange(next, () -> debit(eu, action));
    }

    private boolean debit(long eu, BooleanSupplier action) {
        // GT's public reading is clamped. Compare the debit and any rollback against the raw long counter.
        long before = hatch.getEUVar();
        boolean accepted = false;
        try {
            if (!power.decreaseStoredEnergyUnits(eu, false)) return false;
            power.markDirty();
            if (hatch.getEUVar() != before - eu) throw new IllegalStateException("Unexpected construction debit");
            accepted = action.getAsBoolean();
            return accepted;
        } finally {
            if (!accepted && hatch.getEUVar() != before) {
                if (power.getMetaTileEntity() != hatch || hatch.getEUVar() != before - eu
                    || !power.increaseStoredEnergyUnits(eu, true)
                    || hatch.getEUVar() != before) throw new IllegalStateException("Unreconciled construction charge");
                power.markDirty();
            }
        }
    }

    private boolean exchange(SiteStamp next, BooleanSupplier operation) {
        NBTBase previous = SiteClaims.read(chunk, input);
        NBTTagCompound pending = next.encode(site);
        pending.setBoolean("pending", true);
        // Reject reentry. A save taken inside a callback or an ambiguous exception cannot authorize a retry.
        SiteClaims.update(chunk, input, power, pending);
        boolean success = operation.getAsBoolean();
        if (!current() || SiteClaims.read(chunk, input) != pending || SiteClaims.read(chunk, power) != pending)
            throw new IllegalStateException("Construction endpoints changed in flight");
        SiteClaims.update(chunk, input, power, success ? next.encode(site) : previous);
        return success;
    }
}
