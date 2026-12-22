package biotech.platform.gtnh.fabrication;

import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.NORTH;
import static net.minecraftforge.common.util.ForgeDirection.SOUTH;
import static net.minecraftforge.common.util.ForgeDirection.WEST;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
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

import biotech.content.gtnh.fabrication.FabricationKit;
import biotech.content.gtnh.fabrication.FabricationKit.Pattern;
import biotech.content.gtnh.fabrication.FabricationRecipes.Cell;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.construction.SitePorts;
import biotech.platform.gtnh.machine.AttendedJob;
import biotech.platform.gtnh.machine.AttendedJob.Step;
import biotech.platform.gtnh.machine.HatchAccess;
import biotech.platform.gtnh.machine.ShiftManager;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.platform.gtnh.platinum.BusPlan;
import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.ICleanroom;
import gregtech.api.interfaces.ICleanroomReceiver;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachineWithRecipe;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;

/** One synchronous delivery to real GT input slots. No virtual jobs, material escrow, output grants or power edits. */
public final class FabricationStation {

    private static boolean busy;
    private final Cell cell;
    private final WorldServer world;
    private final Chunk chunk;
    private final int x, y, z, hand;
    private final EntityPlayerMP owner;
    private final UUID team;
    private final FlytrapLedger ledger;
    private final ItemStack sample;
    private MTEHatchInputBus stock;
    private Lane[] lanes;
    private FabricationKit kit;
    private int batches;
    private Approval approval;

    private FabricationStation(Cell cell, WorldServer world, int x, int y, int z, EntityPlayerMP owner, UUID team,
        FlytrapLedger ledger) {
        this.cell = cell;
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.owner = owner;
        this.team = team;
        this.ledger = ledger;
        hand = owner.inventory.currentItem;
        sample = ItemStack.copyItemStack(owner.getHeldItem());
        chunk = loaded();
    }

    public static boolean activate(String name, World world, int x, int y, int z, EntityPlayer player, UUID team,
        FlytrapLedger ledger) {
        Cell cell = Cell.find(name);
        if (cell == null) return false;
        if (busy || !InteractionAccess.online(world, player)) return true;
        busy = true;
        try {
            FabricationStation station = new FabricationStation(
                cell,
                (WorldServer) world,
                x,
                y,
                z,
                (EntityPlayerMP) player,
                team,
                ledger);
            String error = station.feed();
            if (error == null) player.addChatMessage(
                new ChatComponentTranslation("biotech.fabrication.sent", station.lanes.length, station.batches));
            else player.addChatMessage(new ChatComponentTranslation("biotech.fabrication." + error));
        } catch (RuntimeException | LinkageError failure) {
            LogManager.getLogger("biotech")
                .error("Fabrication transfer interrupted at {},{},{}", x, y, z, failure);
            player.addChatMessage(new ChatComponentTranslation("biotech.fabrication.review"));
        } finally {
            busy = false;
        }
        return true;
    }

    /** Read-only commissioning while the torch is still selected. A fresh station view is used on every turn. */
    public static AttendedJob prepare(String name, WorldServer world, int x, int y, int z, EntityPlayerMP owner,
        UUID team, FlytrapLedger ledger) {
        Cell cell = Cell.find(name);
        if (cell == null || busy || !InteractionAccess.online(world, owner)) return null;
        busy = true;
        try {
            FabricationStation station = new FabricationStation(cell, world, x, y, z, owner, team, ledger);
            Approval approved = station.bind();
            if (approved == null) return null;
            return () -> {
                if (busy || !InteractionAccess.online(world, owner) || owner.getHeldItem() != null) return Step.STOP;
                busy = true;
                try {
                    return new FabricationStation(cell, world, x, y, z, owner, team, ledger).attempt(approved);
                } finally {
                    busy = false;
                }
            };
        } finally {
            busy = false;
        }
    }

    private Approval bind() {
        if (!authorized() || !FabricationKit.plain(sample) || !new ItemStack(Blocks.redstone_torch).isItemEqual(sample))
            return null;
        ShiftSample held = ShiftSample.pin(owner.inventory.mainInventory, cell != Cell.ASSEMBLER);
        Pattern pattern = held == null ? null : Pattern.select(cell, held.sample());
        if (pattern == null || inspect() != null) return null;
        ItemStack[] contents = contents();
        if (contents == null) return null;
        Lane first = lanes[0];
        kit = FabricationKit.resolve(pattern, contents, first.fluid, first.dial, first.lens);
        if (kit == null) return null;
        for (ItemStack item : contents) if (!ingredient(item)) return null;
        int slots = 0;
        for (int i = 0; i < stock.getSizeInventory(); i++)
            if (stock.isValidSlot(i) && exposed(stock.getBaseMetaTileEntity(), i, WEST)) slots++;
        if (slots < kit.parts.length) return null;
        if (cell == Cell.MATRIX
            && FabricationTransfer.complete(new BusPlan(stock, stock::isValidSlot), kit.parts, lanes.length, 1) != 1)
            return null;
        for (Lane lane : lanes) {
            if (!lane.idle(false) || !lane.settings(cell != Cell.MATRIX)
                || cell == Cell.MATRIX && (!kit.unique(1, lane.fluid) || !kit.accepts(contents, lane.fluid)))
                return null;
        }
        Approval approved = new Approval(this, held);
        return authorized() && approved.matches(this) ? approved : null;
    }

    private Step attempt(Approval approved) {
        approval = approved;
        kit = approved.kit;
        if (!authorized() || !ShiftManager.current(world, x, y, z, owner)
            || inspect() != null
            || !approved.matches(this)) return Step.STOP;
        ItemStack[] contents = contents();
        if (contents == null) return Step.STOP;
        for (ItemStack item : contents) if (!ingredient(item)) return Step.STOP;
        for (Lane lane : lanes) if (!lane.settings(true)) return Step.STOP;
        for (Lane lane : lanes) {
            if (!lane.idle(false) || !lane.powered()
                || !lane.clean()
                || kit.fluid != null && (lane.fluid == null || lane.fluid.amount < kit.fluid.amount)) return Step.WAIT;
        }
        BusPlan source = new BusPlan(stock, stock::isValidSlot);
        if (FabricationTransfer.complete(source, kit.parts, lanes.length, 1) == 0) return Step.WAIT;
        for (Lane lane : lanes) if (!kit.accepts(contents, lane.fluid)) return Step.STOP;
        String result = deliver(source);
        if (result == null) return Step.SENT;
        return "short".equals(result) || "input".equals(result) || "clean".equals(result) ? Step.WAIT : Step.STOP;
    }

    /** Pin the approved recipe, sample and hardware. Re-read all stock and tank levels on every turn. */
    private static final class Approval {

        private final Chunk chunk;
        private final ShiftSample sample;
        private final FabricationKit kit;
        private final MTEHatchInputBus stock;
        private final MTEBasicMachineWithRecipe[] tools;
        private final List<BooleanSupplier> pins = new ArrayList<>();

        Approval(FabricationStation site, ShiftSample sample) {
            this.sample = sample;
            chunk = site.chunk;
            kit = site.kit;
            stock = site.stock;
            IGregTechTileEntity bus = stock.getBaseMetaTileEntity();
            boolean sort = stock.disableSort, filter = stock.disableFilter, limited = stock.disableLimited;
            pins.add(
                () -> stock.getBaseMetaTileEntity() == bus && stock.disableSort == sort
                    && stock.disableFilter == filter
                    && stock.disableLimited == limited);
            tools = new MTEBasicMachineWithRecipe[site.lanes.length];
            for (int i = 0; i < tools.length; i++) {
                MTEBasicMachineWithRecipe tool = site.lanes[i].machine;
                tools[i] = tool;
                IGregTechTileEntity base = tool.getBaseMetaTileEntity();
                boolean output = tool.doesAutoOutputFluids(), shared = tool.mAllowInputFromOutputSide;
                boolean filtering = tool.mDisableFilter, single = tool.mDisableMultiStack;
                pins.add(
                    () -> tool.getBaseMetaTileEntity() == base && tool.doesAutoOutputFluids() == output
                        && tool.mAllowInputFromOutputSide == shared
                        && tool.mDisableFilter == filtering
                        && tool.mDisableMultiStack == single);
            }
        }

        boolean matches(FabricationStation site) {
            if (site.chunk != chunk || site.stock != stock
                || site.lanes.length != tools.length
                || !sample.current(site.owner.inventory.mainInventory)) return false;
            for (int i = 0; i < tools.length; i++) if (tools[i] != site.lanes[i].machine) return false;
            for (BooleanSupplier pin : pins) if (!pin.getAsBoolean()) return false;
            return kit.current();
        }
    }

    private String inspect() {
        stock = supply();
        if (stock == null) return "stock";
        lanes = cell == Cell.MATRIX ? new Lane[] { new Lane(EAST), new Lane(NORTH) } : new Lane[] { new Lane(EAST) };
        for (Lane lane : lanes) if (lane.machine == null) return "device";
        return null;
    }

    private String feed() {
        if (!authorized()) return "access";
        Pattern pattern = Pattern.select(cell, sample);
        if (pattern == null) return "sample." + cell.key;
        String problem = inspect();
        if (problem != null) return problem;
        for (Lane lane : lanes) if (!lane.idle(false)) return "busy";
        ItemStack[] contents = contents();
        if (contents == null || contents.length == 0) return "stock";
        Lane first = lanes[0];
        kit = FabricationKit.resolve(pattern, contents, first.fluid, first.dial, first.lens);
        if (kit == null) return "recipe";
        for (ItemStack item : contents) if (!ingredient(item)) return "mixed";
        return deliver(new BusPlan(stock, stock::isValidSlot));
    }

    private String deliver(BusPlan source) {
        batches = FabricationTransfer.complete(source, kit.parts, lanes.length, cell.limit);
        for (Lane lane : lanes) {
            if (!lane.settings(false)) return "settings";
            if (!lane.clean()) return "clean";
            if (kit.fluid != null) batches = Math.min(batches, lane.fluid.amount / kit.fluid.amount);
        }
        if (batches < 1) return "short";
        BusPlan[] changes = new BusPlan[lanes.length + 1];
        changes[0] = source;
        for (int i = 0; i < lanes.length; i++) {
            Lane lane = lanes[i];
            if (!kit.unique(batches, lane.fluid)) return "recipe";
            changes[i + 1] = lane.pack(source);
            if (changes[i + 1] == null) return "input";
        }
        return BusPlan.commitChecked(() -> linked(false), () -> linked(true), () -> {
            chunk.setChunkModified();
            return approval == null || linked(true);
        }, changes) ? null : "changed";
    }

    private boolean linked(boolean filled) {
        if (!authorized() || supply() != stock || contents() == null) return false;
        for (Lane lane : lanes) if (!lane.connected(filled)) return false;
        return approval == null || approval.matches(this) && ShiftManager.current(world, x, y, z, owner)
            && approval.sample.current(owner.inventory.mainInventory);
    }

    private Chunk loaded() {
        long key = ChunkCoordIntPair.chunkXZ2Int(x >> 4, z >> 4);
        return (Chunk) world.theChunkProviderServer.loadedChunkHashMap.getValueByKey(key);
    }

    private boolean accessible(int wx, int wz) {
        double reach = Math.min(8, owner.theItemInWorldManager.getBlockReachDistance());
        double distance = owner.getDistanceSq(wx + 0.5, y + 0.5, wz + 0.5);
        return chunk != null && chunk == loaded()
            && chunk.isChunkLoaded
            && chunk.worldObj == world
            && (wx >> 4) == chunk.xPosition
            && (wz >> 4) == chunk.zPosition
            && y >= 0
            && y < world.getActualHeight()
            && reach > 0
            && distance <= reach * reach
            && distance < 64
            && InteractionAccess.editable(world, owner, wx, y, wz)
            && !SitePorts.locked(world, wx, y, wz);
    }

    private boolean authorized() {
        ItemStack block = Works.stack("biotech:" + cell.key);
        return block != null && InteractionAccess.online(world, owner)
            && owner.theItemInWorldManager.getGameType() == GameType.SURVIVAL
            && !owner.capabilities.isCreativeMode
            && !owner.isSneaking()
            && owner.openContainer == owner.inventoryContainer
            && owner.inventory.getItemStack() == null
            && hand >= 0
            && hand < 9
            && owner.inventory.currentItem == hand
            && owner.inventory.mainInventory.length >= 36
            && owner.inventory.mainInventory[hand] == owner.getHeldItem()
            && ItemStack.areItemStacksEqual(sample, owner.getHeldItem())
            && team != null
            && team.equals(FlytrapTile.teamOf(owner))
            && ledger != null
            && ledger == FlytrapLedger.get(world)
            && ledger.available()
            && team.equals(ledger.resolve(team))
            && accessible(x, z)
            && chunk.getBlock(x & 15, y, z & 15) == Block.getBlockFromItem(block.getItem())
            && chunk.getBlockMetadata(x & 15, y, z & 15) == block.getItemDamage()
            && !chunk.chunkTileEntityMap.containsKey(new ChunkPosition(x & 15, y, z & 15));
    }

    /** Inspect loaded tiles and existing ownership only. Opening a GT inventory could assign its owner. */
    private <T extends MetaTileEntity> T device(ForgeDirection side, Class<T> type) {
        int wx = x + side.offsetX, wz = z + side.offsetZ;
        if (!accessible(wx, wz) || chunk.getBlock(wx & 15, y, wz & 15) != GregTechAPI.sBlockMachines) return null;
        TileEntity tile = chunk.chunkTileEntityMap.get(new ChunkPosition(wx & 15, y, wz & 15));
        if (!(tile instanceof BaseMetaTileEntity) || tile.isInvalid()
            || tile.getWorldObj() != world
            || tile.xCoord != wx
            || tile.yCoord != y
            || tile.zCoord != wz) return null;
        BaseMetaTileEntity base = (BaseMetaTileEntity) tile;
        if (!HatchAccess.available(base) || base.getTimer() <= 1
            || base.privateAccess()
            || base.getFrontFacing() != side
            || !owner.getUniqueID()
                .equals(base.getOwnerUuid())
            || base.getMetaTileEntity() == null
            || base.getMetaTileEntity()
                .getClass() != type)
            return null;
        for (ForgeDirection face : ForgeDirection.VALID_DIRECTIONS) if (base.hasCoverAtSide(face)) return null;
        T part = type.cast(base.getMetaTileEntity());
        return part.isValid() && part.isAccessAllowed(owner)
            && part.getBaseMetaTileEntity() == base
            && part.getTileEntityBaseType() == chunk.getBlockMetadata(wx & 15, y, wz & 15) ? part : null;
    }

    private MTEHatchInputBus supply() {
        MTEHatchInputBus bus = device(WEST, MTEHatchInputBus.class);
        return bus != null && bus.mRecipeMap == null
            && bus.getMachineCraftingIcon() == null
            && bus.getStackInSlot(bus.getCircuitSlot()) == null ? bus : null;
    }

    private static boolean exposed(IGregTechTileEntity base, int slot, ForgeDirection face) {
        for (int visible : base.getAccessibleSlotsFromSide(face.ordinal())) if (slot == visible) return true;
        return false;
    }

    private ItemStack[] contents() {
        IGregTechTileEntity base = stock.getBaseMetaTileEntity();
        List<ItemStack> contents = new ArrayList<>();
        for (int i = 0; i < stock.getSizeInventory(); i++) {
            ItemStack item = stock.getStackInSlot(i);
            if (item == null) continue;
            if (!stock.isValidSlot(i) || !FabricationKit.plain(item)
                || item.stackSize > stock.getStackSizeLimit(i, item)
                || !exposed(base, i, WEST)
                || !base.canExtractItem(i, item, WEST.ordinal())) return null;
            contents.add(item.copy());
        }
        return contents.toArray(new ItemStack[0]);
    }

    private boolean ingredient(ItemStack stack) {
        for (ItemStack part : kit.parts) if (part.isItemEqual(stack)) return true;
        return false;
    }

    private MTEBasicMachineWithRecipe machine(ForgeDirection side) {
        MTEBasicMachineWithRecipe tool = device(side, MTEBasicMachineWithRecipe.class);
        ItemStack example = cell.device();
        return tool != null && example != null
            && example.getItemDamage() == tool.getBaseMetaTileEntity()
                .getMetaTileID()
            && tool.mTier == cell.tier
            && tool.maxEUInput() == cell.voltage()
            && tool.getRecipeMap() == cell.map()
            && tool.mInputSlotCount == cell.slots
            && tool.mOutputItems.length == 1
            && tool.mMainFacing == (side == EAST ? SOUTH : WEST)
            && tool.allowSelectCircuit()
            && !tool.doesAutoOutput() ? tool : null;
    }

    private final class Lane {

        private final ForgeDirection side;
        private final MTEBasicMachineWithRecipe machine;
        private final ItemStack dial, lens;
        private final FluidStack fluid;
        private final int start;

        private Lane(ForgeDirection side) {
            this.side = side;
            machine = machine(side);
            dial = machine == null ? null : ItemStack.copyItemStack(machine.getStackInSlot(machine.getCircuitSlot()));
            lens = machine == null || cell != Cell.ETCHER ? null
                : ItemStack.copyItemStack(machine.getStackInSlot(machine.getInputSlot()));
            fluid = machine == null || machine.getFillableStack() == null ? null
                : machine.getFillableStack()
                    .copy();
            start = machine == null ? -1 : machine.getInputSlot() + (lens == null ? 0 : 1);
        }

        private boolean powered() {
            return machine.getBaseMetaTileEntity()
                .getStoredEU() >= machine.getMinimumStoredEU() / 2;
        }

        private boolean settings(boolean allowEmpty) {
            if (!ItemStack.areItemStacksEqual(dial, kit.selector()) || !ItemStack.areItemStacksEqual(lens, kit.lens))
                return false;
            if (kit.fluid == null) return fluid == null;
            if (kit.fluid.amount > machine.getCapacity()) return false;
            if (fluid == null) return allowEmpty;
            return fluid.tag == null && fluid.amount >= (allowEmpty ? 0 : 1)
                && fluid.amount <= machine.getCapacity()
                && kit.fluid.isFluidEqual(fluid);
        }

        private boolean clean() {
            if (!kit.clean) return true;
            ICleanroomReceiver receiver = machine.getCapability(ICleanroomReceiver.class, ForgeDirection.UNKNOWN);
            ICleanroom room = receiver == null ? null : receiver.getCleanroom();
            return room != null && room.isValidCleanroom() && room.getCleanness() == 10000;
        }

        private boolean idle(boolean filled) {
            if (machine.mProgresstime != 0 || machine.mMaxProgresstime != 0
                || machine.mEUt != 0
                || machine.mStuttering
                || machine.mOutputBlocked != 0
                || machine.getBaseMetaTileEntity()
                    .isActive()
                || machine.mOutputItems[0] != null
                || machine.mOutputFluid != null
                || machine.getDrainableStack() != null
                || machine.getStackInSlot(machine.getOutputSlot()) != null
                || machine.getStackInSlot(machine.getSpecialSlotIndex()) != null
                || !ItemStack.areItemStacksEqual(dial, machine.getStackInSlot(machine.getCircuitSlot()))
                || (fluid == null ? machine.getFillableStack() != null
                    : !fluid.isFluidStackIdentical(machine.getFillableStack())))
                return false;
            for (int i = 0; i < machine.mInputSlotCount; i++) {
                int slot = machine.getInputSlot() + i;
                ItemStack expected = slot < start ? lens
                    : filled && slot - start < kit.parts.length
                        ? FabricationTransfer.load(kit.parts[slot - start], batches)
                        : null;
                if (!ItemStack.areItemStacksEqual(expected, machine.getStackInSlot(slot))) return false;
            }
            return true;
        }

        private int room(int slot, ItemStack item) {
            ForgeDirection intake = side.getOpposite();
            IGregTechTileEntity base = machine.getBaseMetaTileEntity();
            return machine.isValidSlot(slot) && exposed(base, slot, intake)
                && base.isItemValidForSlot(slot, item)
                && base.canInsertItem(slot, item, intake.ordinal())
                    ? Math.min(item.getMaxStackSize(), machine.getStackSizeLimit(slot, item))
                    : 0;
        }

        private BusPlan pack(BusPlan source) {
            BusPlan target = new BusPlan(machine, slot -> slot >= start && slot < start + kit.parts.length);
            return FabricationTransfer.stage(source, target, start, kit.parts, batches, this::room) ? target : null;
        }

        private boolean connected(boolean filled) {
            if (machine(side) != machine || !idle(filled) || !clean() || approval != null && !powered()) return false;
            if (!filled) {
                for (int i = 0; i < kit.parts.length; i++) {
                    ItemStack item = FabricationTransfer.load(kit.parts[i], batches);
                    if (room(start + i, item) < item.stackSize) return false;
                }
            }
            return true;
        }
    }
}
