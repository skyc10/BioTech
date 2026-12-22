package biotech.platform.gtnh.farm;

import static biotech.content.gtnh.EdenCrop.EU_PER_BED;
import static biotech.content.gtnh.EdenCrop.MATURE;
import static biotech.content.gtnh.EdenCrop.PLANTS;

import java.util.ArrayList;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings.GameType;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.world.BlockEvent.BreakEvent;

import biotech.content.gtnh.EdenCrop;
import biotech.content.plan.Era;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.machine.HatchAccess;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;

/**
 * One server-side click on the HV console. A dedicated, personally owned GT energy hatch sits directly below it.
 * The four plants are at dx=1..2, dz=0..1, at console height, on moist farmland with growth light.
 * Reserve four plain seeds in the player's pack and two free slots before asking Forge for any drops.
 * Replant all four at age zero and deliver the actual drops. Only positive net produce earns a receipt.
 */
public final class EdenStation {

    public enum Status {
        DELIVERED,
        PLAYER,
        STATION,
        CROP,
        IMMATURE,
        ENVIRONMENT,
        UNRECORDED,
        PROTECTED,
        ENERGY,
        SEEDS,
        FULL,
        CHANGED,
        EMPTY
    }

    public static final class Result {

        public final Status status;
        public final String species;
        public final int quantity;
        public final UUID receipt;

        private Result(Status status, EdenCrop crop, int quantity) {
            this.status = status;
            species = crop == null ? null : crop.species;
            this.quantity = quantity;
            receipt = status == Status.DELIVERED ? UUID.randomUUID() : null;
        }
    }

    // Break and harvest handlers run synchronously. A nested click could otherwise process the same four plants.
    private static boolean harvesting;

    private final World world;
    private final int x, y, z;
    private final EntityPlayer player;
    private final UUID team;
    private final FlytrapLedger ledger;
    private EdenCrop crop;
    private IGregTechTileEntity hatch;

    private EdenStation(World world, int x, int y, int z, EntityPlayer player, UUID team, FlytrapLedger ledger) {
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.player = player;
        this.team = team;
        this.ledger = ledger;
    }

    public static Result harvest(World world, int x, int y, int z, EntityPlayer player, UUID team,
        FlytrapLedger ledger) {
        return harvest(world, x, y, z, player, team, ledger, () -> true);
    }

    /** A terrace adds a live link to its coordinator. Both entrances share the same reentrancy guard. */
    static Result harvest(World world, int x, int y, int z, EntityPlayer player, UUID team, FlytrapLedger ledger,
        BooleanSupplier linked) {
        if (!(world instanceof WorldServer) || world.isRemote) return new Result(Status.PLAYER, null, 0);
        if (harvesting) return new Result(Status.CHANGED, null, 0);
        harvesting = true;
        try {
            return new EdenStation(world, x, y, z, player, team, ledger).collect(linked);
        } finally {
            harvesting = false;
        }
    }

    private Result stop(Status status) {
        return new Result(status, crop, 0);
    }

    /** The north console may observe an accessible bed. It never enters the harvest transaction. */
    static EdenStation survey(WorldServer world, int x, int y, int z, EntityPlayerMP player, UUID team,
        FlytrapLedger ledger) {
        if (harvesting) return null;
        EdenStation bed = new EdenStation(world, x, y, z, player, team, ledger);
        return bed.access() == null ? bed : null;
    }

    int px(int index) {
        return x + 1 + index % 2;
    }

    int pz(int index) {
        return z + index / 2;
    }

    boolean moist(int index) {
        return world.getBlock(px(index), y - 1, pz(index)) == Blocks.farmland
            && world.getBlockMetadata(px(index), y - 1, pz(index)) != 0;
    }

    int light(int index) {
        return world.getBlockLightValue(px(index), y + 1, pz(index));
    }

    private Status access() {
        if (!(player instanceof EntityPlayerMP) || player.worldObj != world
            || !player.isEntityAlive()
            || ((EntityPlayerMP) player).theItemInWorldManager.getGameType() != GameType.SURVIVAL
            || player.capabilities.isCreativeMode
            || !player.capabilities.allowEdit
            || player.inventory.currentItem < 0
            || player.inventory.currentItem >= 9
            || player.inventory.mainInventory.length < 36
            || player.inventory.mainInventory[player.inventory.currentItem] != null
            || player.isSneaking()
            || player.getHeldItem() != null
            || !(player.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) <= 64)
            || team == null
            || !team.equals(FlytrapTile.teamOf(player))
            || ledger == null
            || ledger != FlytrapLedger.get(world)
            || !ledger.available()) return Status.PLAYER;
        if (world.captureBlockSnapshots || world.restoringBlockSnapshots
            || !world.getGameRules()
                .getGameRuleBooleanValue("doTileDrops"))
            return Status.PROTECTED;
        if (!editable(x, y, z) || !editable(x, y - 1, z)) return Status.PROTECTED;
        ItemStack station = Works.stack(Era.HV.machine);
        if (station == null || !world.blockExists(x, y - 1, z)
            || !world.blockExists(x + 2, y + 1, z + 1)
            || !world.checkChunksExist(x, y - 1, z - 1, x + 3, y + 1, z + 2)
            || world.getBlock(x, y, z) != Block.getBlockFromItem(station.getItem())
            || world.getBlockMetadata(x, y, z) != station.getItemDamage()) return Status.STATION;
        for (int i = 0; i < PLANTS; i++) {
            if (!editable(px(i), y, pz(i)) || !editable(px(i), y - 1, pz(i))) return Status.PROTECTED;
        }
        return null;
    }

    private Status inspect(int expectedAge) {
        Status denied = access();
        if (denied != null) return denied;
        if (crop == null) crop = EdenCrop.of(world.getBlock(px(0), y, pz(0)));
        if (crop == null) return Status.CROP;
        for (int i = 0; i < PLANTS; i++) {
            int bx = px(i), bz = pz(i);
            if (world.getBlock(bx, y, bz) != crop.plant || world.getTileEntity(bx, y, bz) != null) return Status.CROP;
            if (world.getBlockMetadata(bx, y, bz) != expectedAge) return Status.IMMATURE;
            if (!moist(i) || light(i) < EdenCrop.LIGHT) return Status.ENVIRONMENT;
        }
        if (!ledger.harvested(team, crop.species)) return Status.UNRECORDED;
        Status port = powerPort();
        if (port != null) return port;
        return hatch.getStoredEU() < EU_PER_BED ? Status.ENERGY : null;
    }

    /** Never ask GT to bind an unowned hatch on inspection. An unsafe reading reveals no charge. */
    long harvestCharge() {
        EntityPlayerMP actor = (EntityPlayerMP) player;
        double reach = Math.min(8, actor.theItemInWorldManager.getBlockReachDistance());
        if (!(reach > 0 && actor.getDistanceSq(x + 0.5, y - 0.5, z + 0.5) <= reach * reach) || powerPort() != null
            || !(hatch instanceof BaseMetaTileEntity)) return -1;
        BaseMetaTileEntity base = (BaseMetaTileEntity) hatch;
        IMetaTileEntity meta = base.getMetaTileEntity();
        if (meta == null || base.privateAccess()
            || !meta.isAccessAllowed(actor)
            || meta.getTileEntityBaseType() != world.getBlockMetadata(x, y - 1, z)) return -1;
        return base.getStoredEU();
    }

    private Status powerPort() {
        // Never reconstruct a missing GT tile during a preflight.
        if (world.getBlock(x, y - 1, z) != GregTechAPI.sBlockMachines) return Status.ENERGY;
        TileEntity tile = world.getChunkFromBlockCoords(x, z).chunkTileEntityMap
            .get(new ChunkPosition(x & 15, y - 1, z & 15));
        if (!(tile instanceof IGregTechTileEntity) || tile.getWorldObj() != world
            || tile.xCoord != x
            || tile.yCoord != y - 1
            || tile.zCoord != z
            || tile.isInvalid()
            || (hatch != null && hatch != tile)) return Status.ENERGY;
        hatch = (IGregTechTileEntity) tile;
        if (!HatchAccess.available(hatch) || !player.getUniqueID()
            .equals(hatch.getOwnerUuid())) return Status.PROTECTED;
        IMetaTileEntity meta = hatch.getMetaTileEntity();
        if (meta == null || meta.getClass() != MTEHatchEnergy.class
            || meta.getBaseMetaTileEntity() != hatch
            || !((MTEHatchEnergy) meta).isValid()
            || ((MTEHatchEnergy) meta).getMachineCraftingIcon() != null
            || hatch.getInputVoltage() < Era.HV.voltage
            || hatch.getInputAmperage() < 1) return Status.ENERGY;
        return null;
    }

    private boolean editable(int bx, int by, int bz) {
        return InteractionAccess.editable(world, player, bx, by, bz);
    }

    private boolean ripe(int bx, int bz) {
        return world.blockExists(bx, y, bz) && world.getBlock(bx, y, bz) == crop.plant
            && world.getBlockMetadata(bx, y, bz) == MATURE;
    }

    private Result collect(BooleanSupplier linked) {
        if (!linked.getAsBoolean()) return stop(Status.CHANGED);
        Status error = inspect(MATURE);
        if (error != null) return stop(error);
        Pack pack = new Pack(player.inventory);
        if (pack.needed > 0) return stop(Status.SEEDS);
        if (pack.free < EdenCrop.FREE_SLOTS) return stop(Status.FULL);
        for (int i = 0; i < PLANTS; i++) {
            if (!ripe(px(i), pz(i))) return stop(Status.CHANGED);
            if (!ForgeHooks.canHarvestBlock(crop.plant, player, MATURE)
                || MinecraftForge.EVENT_BUS.post(new BreakEvent(px(i), y, pz(i), world, crop.plant, MATURE, player))) {
                return stop(Status.PROTECTED);
            }
        }
        if (!linked.getAsBoolean() || inspect(MATURE) != null || !pack.current()) return stop(Status.CHANGED);
        for (int i = 0; i < PLANTS; i++) {
            int bx = px(i), bz = pz(i);
            if (!ripe(bx, bz)) return stop(Status.CHANGED);
            ArrayList<ItemStack> drops = crop.plant.getDrops(world, bx, y, bz, MATURE, 0);
            float chance = ForgeEventFactory
                .fireBlockHarvesting(drops, world, crop.plant, bx, y, bz, MATURE, 0, 1.0F, false, player);
            for (ItemStack drop : drops) {
                if (drop == null || drop.stackSize <= 0 || drop.getItem() == null) continue;
                if (chance > 0 && world.rand.nextFloat() <= chance && !pack.add(drop)) return stop(Status.FULL);
            }
        }
        // A permission or harvest callback may have changed the field, owner, power or reserved slots.
        if (!linked.getAsBoolean() || inspect(MATURE) != null || !pack.current()) return stop(Status.CHANGED);
        int replanted = 0;
        while (replanted < PLANTS) {
            if (!world.setBlockMetadataWithNotify(px(replanted), y, pz(replanted), 0, 2)) {
                restore(replanted);
                return stop(Status.CHANGED);
            }
            replanted++;
        }
        if (!linked.getAsBoolean() || inspect(0) != null || !pack.current()) {
            restore(replanted);
            return stop(Status.CHANGED);
        }
        if (!hatch.decreaseStoredEnergyUnits(EU_PER_BED, false)) {
            restore(replanted);
            return stop(Status.ENERGY);
        }
        pack.apply();
        hatch.markDirty();
        return pack.net > 0 ? new Result(Status.DELIVERED, crop, pack.net) : stop(Status.EMPTY);
    }

    private void restore(int count) {
        for (int i = 0; i < count; i++) {
            if (world.blockExists(px(i), y, pz(i)) && world.getBlock(px(i), y, pz(i)) == crop.plant
                && world.getBlockMetadata(px(i), y, pz(i)) == 0) {
                world.setBlockMetadataWithNotify(px(i), y, pz(i), MATURE, 2);
            }
        }
    }

    /** Stage edits only in seed and empty slots. Other stacks, including tagged seeds, keep their exact identity. */
    private final class Pack {

        final InventoryPlayer inventory;
        final ItemStack[] slots, before, after;
        final boolean[] reserved;
        final int hand;
        int needed = PLANTS;
        int free, net;

        Pack(InventoryPlayer inventory) {
            this.inventory = inventory;
            hand = inventory.currentItem;
            slots = inventory.mainInventory;
            // Leave Backhand's extra slot and other inventory extensions alone.
            before = new ItemStack[36];
            after = new ItemStack[36];
            reserved = new boolean[36];
            for (int i = 0; i < reserved.length; i++) {
                ItemStack stack = slots[i];
                if (stack == null) {
                    free++;
                } else
                    if (needed > 0 && EdenCrop.plain(stack, crop.seed) && stack.stackSize <= stack.getMaxStackSize()) {
                        int take = Math.min(needed, stack.stackSize);
                        before[i] = stack.copy();
                        if (take < stack.stackSize) {
                            after[i] = stack.copy();
                            after[i].stackSize -= take;
                        }
                        needed -= take;
                        if (crop.seed == crop.produce) net -= take;
                    } else continue;
                reserved[i] = true;
            }
        }

        boolean add(ItemStack drop) {
            int remaining = drop.stackSize;
            int limit = Math.min(inventory.getInventoryStackLimit(), drop.getMaxStackSize());
            // Fill the empty hand last so the next click can inspect the regrowing field.
            for (int offset = 1; offset <= reserved.length && remaining > 0; offset++) {
                int i = (hand + offset) % reserved.length;
                if (!reserved[i]) continue;
                ItemStack stored = after[i];
                if (stored != null && (!stored.isItemEqual(drop) || !ItemStack.areItemStackTagsEqual(stored, drop))) {
                    continue;
                }
                int size = stored == null ? 0 : stored.stackSize;
                int insert = Math.min(remaining, limit - size);
                if (insert <= 0) continue;
                after[i] = drop.copy();
                after[i].stackSize = size + insert;
                remaining -= insert;
            }
            if (remaining > 0) return false;
            if (EdenCrop.plain(drop, crop.produce)) net += drop.stackSize;
            return true;
        }

        boolean current() {
            if (inventory != player.inventory || inventory.mainInventory != slots || inventory.currentItem != hand)
                return false;
            for (int i = 0; i < reserved.length; i++) {
                if (reserved[i] && !ItemStack.areItemStacksEqual(slots[i], before[i])) return false;
            }
            return true;
        }

        void apply() {
            for (int i = 0; i < reserved.length; i++) {
                if (reserved[i]) slots[i] = after[i];
            }
            inventory.markDirty();
        }
    }
}
