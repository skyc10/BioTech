package biotech.platform.gtnh.refinery;

import static net.minecraftforge.common.util.ForgeDirection.DOWN;
import static net.minecraftforge.common.util.ForgeDirection.NORTH;
import static net.minecraftforge.common.util.ForgeDirection.UP;

import java.util.EnumSet;
import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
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
import net.minecraftforge.fluids.FluidStack;

import org.apache.logging.log4j.LogManager;

import biotech.content.gtnh.refinery.RefineryRecipes;
import biotech.content.plan.RefineryPlan;
import biotech.content.plan.RefineryPlan.Cut;
import biotech.content.plan.RefineryPlan.Feed;
import biotech.content.plan.RefineryPlan.Lane;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.construction.SitePorts;
import biotech.platform.gtnh.machine.AttendedJob;
import biotech.platform.gtnh.machine.AttendedJob.Step;
import biotech.platform.gtnh.machine.HatchAccess;
import biotech.platform.gtnh.machine.ShiftManager;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachineWithRecipe;
import gregtech.api.metatileentity.implementations.MTEBasicTank;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;

/** Only moves crude into idle real machines. GT alone consumes EU, runs its recipe and ejects the selected cut. */
public final class RefineryStation {

    private static boolean busy;

    private final RefineryPlan plan;
    private final WorldServer world;
    private final int x, y, z;
    private final Chunk chunk;
    private final EntityPlayerMP owner;
    private final UUID team;
    private final FlytrapLedger ledger;
    private final ItemStack sample;
    private final Branch[] branches;
    private MTEHatchInput source;
    private FluidStack stock;
    private Feed feed;
    private int problem;

    private RefineryStation(RefineryPlan plan, WorldServer world, int x, int y, int z, EntityPlayerMP owner, UUID team,
        FlytrapLedger ledger) {
        this.plan = plan;
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.owner = owner;
        this.team = team;
        this.ledger = ledger;
        chunk = loaded();
        sample = ItemStack.copyItemStack(owner.getHeldItem());
        branches = new Branch[plan.lanes];
    }

    public static boolean activate(String name, World world, int x, int y, int z, EntityPlayer player, UUID team,
        FlytrapLedger ledger) {
        RefineryPlan plan = RefineryPlan.station(name);
        if (plan == null) return false;
        if (busy || !InteractionAccess.online(world, player)) return true;
        busy = true;
        try {
            RefineryStation station = new RefineryStation(
                plan,
                (WorldServer) world,
                x,
                y,
                z,
                (EntityPlayerMP) player,
                team,
                ledger);
            String result = station.load(null);
            if (result != null) {
                if (station.problem == 0) notice(player, result);
                else notice(player, result, station.problem);
            } else {
                Feed feed = station.feed;
                notice(player, "sent", feed.total, feed.batches, station.stock.amount - feed.total);
                if (feed.target > 0) notice(player, "goal", feed.target);
                for (int i = 0; i < plan.lanes; i++) {
                    if (feed.oil(i) == 0) continue;
                    Branch branch = station.branches[i];
                    int output = feed.oil(i) / branch.cut.oil * branch.cut.product;
                    notice(player, "line", branch.cut.circuit, feed.oil(i), output, branch.amount());
                }
            }
        } catch (RuntimeException | LinkageError failure) {
            logFailure(x, y, z, failure);
            notice(player, "review");
        } finally {
            busy = false;
        }
        return true;
    }

    private static void notice(EntityPlayer player, String id, Object... args) {
        player.addChatMessage(new ChatComponentTranslation("biotech.refinery." + id, args));
    }

    private static void logFailure(int x, int y, int z, Throwable failure) {
        LogManager.getLogger("biotech")
            .error("Distillery feed stopped at {},{},{}. Inspect tanks before retrying.", x, y, z, failure);
    }

    /** Keep only the authorized physical layout and settings. Each attempt takes fresh stock snapshots. */
    public static AttendedJob prepare(String name, WorldServer world, int x, int y, int z, EntityPlayerMP owner,
        UUID team, FlytrapLedger ledger) {
        RefineryPlan plan = RefineryPlan.station(name);
        if ((plan != RefineryPlan.REFINERY && plan != RefineryPlan.OCEAN) || busy
            || !InteractionAccess.online(world, owner)) return null;
        busy = true;
        try {
            RefineryStation station = new RefineryStation(plan, world, x, y, z, owner, team, ledger);
            ItemStack torch = station.sample;
            if (torch == null || !new ItemStack(Blocks.redstone_torch).isItemEqual(torch)
                || torch.hasTagCompound()
                || torch.stackSize < 1
                || torch.stackSize > Math.min(64, torch.getMaxStackSize())
                || !station.allowed()
                || station.inspect(null) != null) return null;
            Approval approved = new Approval(station);
            return () -> {
                if (busy || !InteractionAccess.online(world, owner) || owner.getHeldItem() != null) return Step.STOP;
                busy = true;
                try {
                    return new RefineryStation(plan, world, x, y, z, owner, team, ledger).attempt(approved);
                } catch (RuntimeException | LinkageError failure) {
                    logFailure(x, y, z, failure);
                    return Step.STOP;
                } finally {
                    busy = false;
                }
            };
        } catch (RuntimeException | LinkageError failure) {
            logFailure(x, y, z, failure);
            return null;
        } finally {
            busy = false;
        }
    }

    private Step attempt(Approval approved) {
        String result = load(approved);
        if (result == null) return Step.SENT;
        switch (result) {
            case "done":
                return Step.DONE;
            case "oil":
            case "busy":
            case "power":
            case "blocked":
            case "full":
                return Step.WAIT;
            default:
                return Step.STOP;
        }
    }

    /** A GT base tile can survive a meta tile change. Neither instance may be substituted. */
    private static final class Mount {

        private final MetaTileEntity device;
        private final IGregTechTileEntity base;

        private Mount(MetaTileEntity device) {
            this.device = device;
            base = device.getBaseMetaTileEntity();
        }

        private boolean matches(MetaTileEntity current) {
            return current == device && current.getBaseMetaTileEntity() == base;
        }
    }

    private static final class Approval {

        private final Chunk chunk;
        private final Mount source;
        private final Mount[] tools, receivers;
        private final ForgeDirection[] facings;
        private final Cut[] cuts;

        private Approval(RefineryStation station) {
            chunk = station.chunk;
            source = new Mount(station.source);
            int count = station.plan.lanes;
            tools = new Mount[count];
            receivers = new Mount[count];
            facings = new ForgeDirection[count];
            cuts = new Cut[count];
            for (int i = 0; i < count; i++) {
                Branch lane = station.branches[i];
                tools[i] = new Mount(lane.tool);
                receivers[i] = new Mount(lane.receiver);
                facings[i] = lane.facing;
                cuts[i] = lane.cut;
            }
        }
    }

    private String inspect(Approval approved) {
        if (approved != null && chunk != approved.chunk) return "changed";
        source = tank(0, 0, -1, NORTH);
        if (source == null || approved != null && !approved.source.matches(source)) return "source";
        EnumSet<Cut> seen = EnumSet.noneOf(Cut.class);
        for (int i = 0; i < plan.lanes; i++) {
            problem = i + 1;
            Branch branch = branches[i] = new Branch(i);
            if (!branch.installed()) return "layout";
            if (approved != null
                && (!approved.tools[i].matches(branch.tool) || !approved.receivers[i].matches(branch.receiver)
                    || approved.facings[i] != branch.facing))
                return "changed";
            branch.cut = RefineryRecipes.selected(branch.tool.getStackInSlot(branch.tool.getCircuitSlot()));
            if (branch.cut == null || !seen.add(branch.cut) || approved != null && branch.cut != approved.cuts[i])
                return "circuit";
            branch.recipe = RefineryRecipes.match(branch.cut, branch.tool.maxEUInput());
            if (branch.recipe == null) return "recipe";
        }
        problem = 0;
        return null;
    }

    private String load(Approval approved) {
        if (!allowed()) return "denied";
        int steps = plan.defaultSteps;
        if (sample != null) {
            if (approved != null) return "denied";
            if (plan != RefineryPlan.OCEAN) return "hand";
            if (!new ItemStack(Items.redstone).isItemEqual(sample) || sample.hasTagCompound()
                || sample.stackSize < 1
                || sample.stackSize > Math.min(RefineryPlan.MAX_STEPS, sample.getMaxStackSize())) return "target";
            steps = sample.stackSize;
        }
        String invalid = inspect(approved);
        if (invalid != null) return invalid;
        boolean complete = approved != null;
        for (Branch branch : branches) {
            branch.stored = snapshot(branch.receiver);
            if (complete && !branch.atTarget(steps)) complete = false;
        }
        // The last run may have drained the northern tank. Only delivered, matching stock counts.
        if (complete) return "done";
        stock = snapshot(source);
        if (stock == null || stock.amount < 1
            || stock.amount > source.getCapacity()
            || stock.tag != null
            || !stock.isFluidEqual(RefineryRecipes.oil(1))) return "oil";

        Lane[] lanes = new Lane[plan.lanes];
        String unavailable = "full";
        int stopped = 0;
        for (int i = 0; i < plan.lanes; i++) {
            problem = i + 1;
            Branch branch = branches[i];
            String error = branch.issue(steps);
            if (error == null) {
                lanes[i] = branch.lane();
                if (stock.amount < branch.cut.oil) unavailable = "oil";
            } else {
                if (!"full".equals(error) && !"oil".equals(unavailable)) {
                    unavailable = error;
                    stopped = i + 1;
                }
                lanes[i] = new Lane(branch.cut, 0, 0, 0, 0);
            }
        }
        feed = plan.allocate(stock.amount, steps, lanes);
        if (feed.total == 0) {
            problem = "oil".equals(unavailable) ? 0 : stopped;
            return unavailable;
        }
        for (int i = 0; i < plan.lanes; i++) {
            if (feed.oil(i) == 0) continue;
            problem = i + 1;
            Branch branch = branches[i];
            if (!RefineryRecipes.unique(branch.cut, branch.tool.maxEUInput(), branch.recipe, feed.oil(i)))
                return "recipe";
            if (!branch.accepts(feed.oil(i))) return "blocked";
        }
        problem = 0;
        FluidStack requested = RefineryRecipes.oil(feed.total);
        FluidStack preview = source.getBaseMetaTileEntity()
            .drain(NORTH, requested.copy(), false);
        if (preview == null || !requested.isFluidStackIdentical(preview)) return "oil";
        return transfer(requested, approved != null) ? null : "changed";
    }

    /** All touched inventories are ordinary single-input tanks in one loaded chunk, on the server thread. */
    private boolean transfer(FluidStack requested, boolean attended) {
        if (!connected(false, attended)) return false;
        int touched = 0;
        boolean committed = false;
        try {
            FluidStack moved = source.getBaseMetaTileEntity()
                .drain(NORTH, requested.copy(), true);
            if (moved == null || !requested.isFluidStackIdentical(moved)) return false;
            for (int i = 0; i < plan.lanes; i++) {
                int amount = feed.oil(i);
                if (amount == 0) continue;
                Branch branch = branches[i];
                if (!branch.ready(0)) return false;
                touched = i + 1;
                if (branch.tool.getBaseMetaTileEntity()
                    .fill(DOWN, new FluidStack(moved, amount), true) != amount) return false;
            }
            committed = connected(true, attended);
            return committed;
        } finally {
            if (!committed) {
                // Undo the receiving tanks first. Never reissue crude if a reversal was refused.
                for (int i = touched - 1; i >= 0; i--) {
                    if (feed.oil(i) > 0) restore(branches[i].tool, null);
                }
                restore(source, stock);
            }
        }
    }

    private boolean connected(boolean written, boolean attended) {
        if (!allowed() || tank(0, 0, -1, NORTH) != source) return false;
        int expected = stock.amount - (written ? feed.total : 0);
        if (!exact(source, expected == 0 ? null : new FluidStack(stock, expected))) return false;
        for (int i = 0; i < plan.lanes; i++) {
            Branch branch = branches[i];
            int amount = feed.oil(i);
            if (amount == 0) {
                if (!branch.attached()) return false;
            } else if (!branch.ready(written ? amount : 0)) return false;
        }
        return !attended || ShiftManager.current(world, x, y, z, owner);
    }

    private static FluidStack snapshot(MTEBasicTank tank) {
        FluidStack value = tank.getFillableStack();
        return value == null ? null : value.copy();
    }

    private static boolean exact(MTEBasicTank tank, FluidStack expected) {
        FluidStack current = tank.getFillableStack();
        return expected == null ? current == null : current != null && expected.isFluidStackIdentical(current);
    }

    private static void restore(MTEBasicTank tank, FluidStack before) {
        if (exact(tank, before)) return;
        tank.setFillableStack(before == null ? null : before.copy());
        tank.markDirty();
        if (!exact(tank, before)) throw new IllegalStateException("Distillery tank reversal rejected");
    }

    private Chunk loaded() {
        long key = ChunkCoordIntPair.chunkXZ2Int(x >> 4, z >> 4);
        return (Chunk) world.theChunkProviderServer.loadedChunkHashMap.getValueByKey(key);
    }

    private boolean accessible(int wx, int wy, int wz) {
        double reach = Math.min(8, owner.theItemInWorldManager.getBlockReachDistance());
        return chunk != null && chunk == loaded()
            && chunk.isChunkLoaded
            && chunk.worldObj == world
            && (wx >> 4) == chunk.xPosition
            && (wz >> 4) == chunk.zPosition
            && wy >= 0
            && wy < world.getActualHeight()
            && reach > 0
            && owner.getDistanceSq(wx + 0.5, wy + 0.5, wz + 0.5) <= reach * reach
            && InteractionAccess.editable(world, owner, wx, wy, wz);
    }

    private boolean allowed() {
        ItemStack station = Works.stack("biotech:" + plan.name);
        return InteractionAccess.online(world, owner) && !owner.isSneaking()
            && owner.theItemInWorldManager.getGameType() == GameType.SURVIVAL
            && !owner.capabilities.isCreativeMode
            && owner.openContainer == owner.inventoryContainer
            && owner.inventory.getItemStack() == null
            && owner.inventory.currentItem >= 0
            && owner.inventory.currentItem < 9
            && owner.inventory.mainInventory.length >= 36
            && owner.getHeldItem() == owner.inventory.mainInventory[owner.inventory.currentItem]
            && ItemStack.areItemStacksEqual(sample, owner.getHeldItem())
            && team != null
            && team.equals(FlytrapTile.teamOf(owner))
            && ledger != null
            && ledger.available()
            && ledger == FlytrapLedger.get(world)
            && team.equals(ledger.resolve(team))
            && station != null
            && accessible(x, y, z)
            && !SitePorts.locked(world, x, y, z)
            && chunk.getBlock(x & 15, y, z & 15) == Block.getBlockFromItem(station.getItem())
            && chunk.getBlockMetadata(x & 15, y, z & 15) == station.getItemDamage()
            && !chunk.chunkTileEntityMap.containsKey(new ChunkPosition(x & 15, y, z & 15));
    }

    /** Look up existing loaded tiles directly. A permission probe must not assign an unowned GT device. */
    private <T extends MetaTileEntity> T device(int dx, int dy, int dz, Class<T> type) {
        int wx = x + dx, wy = y + dy, wz = z + dz;
        if (!accessible(wx, wy, wz) || chunk.getBlock(wx & 15, wy, wz & 15) != GregTechAPI.sBlockMachines) return null;
        TileEntity tile = chunk.chunkTileEntityMap.get(new ChunkPosition(wx & 15, wy, wz & 15));
        if (!(tile instanceof BaseMetaTileEntity) || tile.isInvalid()
            || tile.getWorldObj() != world
            || tile.xCoord != wx
            || tile.yCoord != wy
            || tile.zCoord != wz) return null;
        BaseMetaTileEntity base = (BaseMetaTileEntity) tile;
        if (!HatchAccess.available(base) || base.getTimer() <= 5
            || base.privateAccess()
            || !owner.getUniqueID()
                .equals(base.getOwnerUuid())
            || base.getMetaTileEntity() == null
            || base.getMetaTileEntity()
                .getClass() != type)
            return null;
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) if (base.hasCoverAtSide(side)) return null;
        T device = type.cast(base.getMetaTileEntity());
        return device.getBaseMetaTileEntity() == base && device.isValid()
            && device.isAccessAllowed(owner)
            && device.getTileEntityBaseType() == chunk.getBlockMetadata(wx & 15, wy, wz & 15) ? device : null;
    }

    private MTEHatchInput tank(int dx, int dy, int dz, ForgeDirection face) {
        MTEHatchInput tank = device(dx, dy, dz, MTEHatchInput.class);
        return tank != null && tank.mRecipeMap == null
            && tank.getMachineCraftingIcon() == null
            && tank.getBaseMetaTileEntity()
                .getFrontFacing() == face ? tank : null;
    }

    private final class Branch {

        private final int dx, dz;
        private final MTEBasicMachineWithRecipe tool;
        private final MTEHatchInput receiver;
        private final ForgeDirection facing;
        private FluidStack stored;
        private Cut cut;
        private GTRecipe recipe;

        private Branch(int index) {
            dx = plan.east(index);
            dz = plan.south(index);
            tool = device(dx, 0, dz, MTEBasicMachineWithRecipe.class);
            receiver = tank(dx, 1, dz, DOWN);
            facing = tool == null ? null : tool.mMainFacing;
        }

        private boolean installed() {
            return tool != null && receiver != null
                && tool.getRecipeMap() == RecipeMaps.distilleryRecipes
                && RefineryRecipes.supports(
                    tool.getBaseMetaTileEntity()
                        .getMetaTileID(),
                    tool.mTier,
                    tool.maxEUInput())
                && tool.getBaseMetaTileEntity()
                    .getFrontFacing() == UP
                && tool.mMainFacing == facing
                && facing != null
                && facing != ForgeDirection.UNKNOWN
                && facing.offsetY == 0
                && tool.mInputSlotCount == 1
                && tool.mOutputItems.length == 1
                && tool.allowSelectCircuit()
                && tool.doesAutoOutputFluids()
                && tool.isDrainableStackSeparate();
        }

        private boolean idle() {
            return tool.mProgresstime == 0 && tool.mMaxProgresstime == 0
                && tool.mEUt == 0
                && !tool.mStuttering
                && !tool.getBaseMetaTileEntity()
                    .isActive()
                && tool.getDrainableStack() == null
                && tool.mOutputFluid == null
                && tool.mOutputItems[0] == null
                && tool.getStackInSlot(tool.getInputSlot()) == null
                && tool.getStackInSlot(tool.getOutputSlot()) == null
                && tool.getStackInSlot(tool.getSpecialSlotIndex()) == null
                && !GTUtility.isDebugItem(tool.getStackInSlot(tool.dechargerSlotStartIndex()));
        }

        private int amount() {
            return stored == null ? 0 : stored.amount;
        }

        private boolean atTarget(int steps) {
            return stored != null && stored.amount >= steps * RefineryPlan.TARGET_STEP
                && stored.amount <= receiver.getCapacity()
                && stored.isFluidEqual(recipe.mFluidOutputs[0]);
        }

        private boolean powered() {
            return tool.getBaseMetaTileEntity()
                .getStoredEU() >= tool.getMinimumStoredEU() / 2;
        }

        private String issue(int steps) {
            if (!idle() || tool.getFillableStack() != null) return "busy";
            if (stored != null && (stored.amount <= 0 || stored.amount > receiver.getCapacity()
                || !stored.isFluidEqual(recipe.mFluidOutputs[0]))) return "blocked";
            if (steps > 0 && steps * RefineryPlan.TARGET_STEP - amount() < cut.product) return "full";
            if (receiver.getCapacity() - amount() < cut.product || !accepts(cut.oil)) return "blocked";
            return powered() ? null : "power";
        }

        private Lane lane() {
            return new Lane(cut, amount(), receiver.getCapacity() - amount(), tool.getCapacity(), tool.getCapacity());
        }

        private boolean accepts(int oil) {
            int volume = oil / cut.oil * cut.product;
            return tool.getBaseMetaTileEntity()
                .fill(DOWN, RefineryRecipes.oil(oil), false) == oil
                && receiver.getBaseMetaTileEntity()
                    .fill(DOWN, RefineryRecipes.product(cut, volume), false) == volume;
        }

        private boolean attached() {
            return tool == device(dx, 0, dz, MTEBasicMachineWithRecipe.class) && receiver == tank(dx, 1, dz, DOWN)
                && installed()
                && RefineryRecipes.selected(tool.getStackInSlot(tool.getCircuitSlot())) == cut;
        }

        private boolean ready(int amount) {
            return attached() && idle()
                && powered()
                && exact(receiver, stored)
                && exact(tool, amount == 0 ? null : RefineryRecipes.oil(amount));
        }
    }
}
