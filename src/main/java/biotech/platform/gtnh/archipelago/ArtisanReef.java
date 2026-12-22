package biotech.platform.gtnh.archipelago;

import static biotech.content.gtnh.archipelago.ReefRecipes.RODS;
import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.NORTH;
import static net.minecraftforge.common.util.ForgeDirection.SOUTH;
import static net.minecraftforge.common.util.ForgeDirection.WEST;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.util.ForgeDirection;

import org.apache.logging.log4j.LogManager;

import biotech.content.gtnh.archipelago.ReefRecipes;
import biotech.core.industry.archipelago.ReefSplit;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.machine.HatchAccess;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.platform.gtnh.platinum.BusPlan;
import biotech.platform.gtnh.platinum.PlatinumGarden;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.MetaTileEntityIDs;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;
import gregtech.api.util.OverclockCalculator;

/** One click moves rods to two real GT machines. Only those machines can consume power or produce frames. */
public final class ArtisanReef {

    private static boolean busy;
    private final WorldServer world;
    private final int x, y, z;
    private final EntityPlayerMP owner;
    private final UUID team;
    private final FlytrapLedger ledger;
    private ReefSplit split;

    private ArtisanReef(WorldServer world, int x, int y, int z, EntityPlayerMP owner, UUID team, FlytrapLedger ledger) {
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.owner = owner;
        this.team = team;
        this.ledger = ledger;
    }

    public static boolean activate(String name, World world, int x, int y, int z, EntityPlayer player, UUID team,
        FlytrapLedger ledger) {
        if (!ReefRecipes.STATION.equals(name)) return false;
        if (busy || !(world instanceof WorldServer) || world.isRemote || !(player instanceof EntityPlayerMP))
            return true;
        busy = true;
        try {
            ArtisanReef reef = new ArtisanReef((WorldServer) world, x, y, z, (EntityPlayerMP) player, team, ledger);
            String result;
            try {
                result = reef.use();
            } catch (RuntimeException failure) {
                LogManager.getLogger("biotech")
                    .error("Reef transfer interrupted at {},{},{}", x, y, z, failure);
                result = "review";
            }
            String key = "biotech.reef." + result;
            player.addChatMessage(
                "sent".equals(result) ? new ChatComponentTranslation(key, reef.split.west, reef.split.east)
                    : new ChatComponentTranslation(key));
            return true;
        } finally {
            busy = false;
        }
    }

    private boolean accessible() {
        return TwinPearls.allowed("biotech:" + ReefRecipes.STATION, world, x, y, z, owner, team, ledger);
    }

    /** Look at an existing tile only. A damaged GT block must not instantiate a replacement during a click. */
    private static BaseMetaTileEntity device(WorldServer world, EntityPlayerMP owner, int x, int y, int z,
        ForgeDirection side) {
        int px = x + side.offsetX, pz = z + side.offsetZ;
        if (!InteractionAccess.editable(world, owner, px, y, pz)) return null;
        long key = ChunkCoordIntPair.chunkXZ2Int(x >> 4, z >> 4);
        Chunk chunk = (Chunk) world.theChunkProviderServer.loadedChunkHashMap.getValueByKey(key);
        if (chunk == null || !chunk.isChunkLoaded
            || chunk.worldObj != world
            || chunk.xPosition != (px >> 4)
            || chunk.zPosition != (pz >> 4)
            || chunk.getBlock(px & 15, y, pz & 15) != GregTechAPI.sBlockMachines) return null;
        TileEntity tile = chunk.chunkTileEntityMap.get(new ChunkPosition(px & 15, y, pz & 15));
        if (!(tile instanceof BaseMetaTileEntity) || tile.isInvalid()
            || tile.getWorldObj() != world
            || tile.xCoord != px
            || tile.yCoord != y
            || tile.zCoord != pz) return null;
        BaseMetaTileEntity base = (BaseMetaTileEntity) tile;
        if (!HatchAccess.available(base) || base.privateAccess()
            || !owner.getUniqueID()
                .equals(base.getOwnerUuid())
            || !base.isUseableByPlayer(owner)
            || base.getMetaTileEntity() == null
            || base.getMetaTileEntity()
                .getBaseMetaTileEntity() != base
            || base.getMetaTileEntity()
                .getTileEntityBaseType() != chunk.getBlockMetadata(px & 15, y, pz & 15))
            return null;
        for (ForgeDirection face : ForgeDirection.VALID_DIRECTIONS) if (base.hasCoverAtSide(face)) return null;
        return base;
    }

    static MTEHatchInputBus ownedInput(WorldServer world, EntityPlayerMP owner, int x, int y, int z,
        ForgeDirection side) {
        BaseMetaTileEntity base = device(world, owner, x, y, z, side);
        if (base == null) return null;
        MTEHatchInputBus bus = PlatinumGarden.port(world, x, y, z, owner, side, MTEHatchInputBus.class);
        return bus != null && bus.getBaseMetaTileEntity() == base ? bus : null;
    }

    private MTEHatchInputBus source() {
        return ownedInput(world, owner, x, y, z, NORTH);
    }

    private MTEBasicMachine assembler(ForgeDirection side) {
        BaseMetaTileEntity base = device(world, owner, x, y, z, side);
        if (base == null || base.getMetaTileID() < MetaTileEntityIDs.ASSEMBLER_LV.ID
            || base.getMetaTileID() > MetaTileEntityIDs.ASSEMBLER_IV.ID
            || !(base.getMetaTileEntity() instanceof MTEBasicMachine)) return null;
        MTEBasicMachine machine = (MTEBasicMachine) base.getMetaTileEntity();
        return machine.mMainFacing == SOUTH && machine.isValid()
            && machine.allowSelectCircuit()
            && machine.getRecipeMap() == RecipeMaps.assemblerRecipes ? machine : null;
    }

    private String use() {
        if (!accessible()) return "denied";
        if (owner.getHeldItem() != null) return "layout";
        if ((x & 15) == 0 || (x & 15) == 15 || (z & 15) == 0) return "chunk";
        MTEHatchInputBus supply = source();
        MTEBasicMachine first = assembler(WEST), second = assembler(EAST);
        if (supply == null || first == null || second == null || first == second) return "layout";
        if (MedusaTurns.INSTANCE.current(supply) == null) return "turn";
        if (!selected(first) || !selected(second)) return "selector";
        if (!idle(first, false) || !idle(second, false)) return "busy";
        ItemStack rod = ReefRecipes.rods(1);
        if (rod == null || rod.stackSize != 1 || rod.hasTagCompound()) return "recipe";
        if (!extractable(supply, rod)) return "blocked";
        Worker west, east;
        try {
            west = new Worker(first, WEST);
            east = new Worker(second, EAST);
            split = ReefSplit.choose(west.lane, east.lane);
            if (split == null) return "power";
            if (!west.unique(split.west) || !east.unique(split.east)) return "recipe";
        } catch (IllegalArgumentException invalid) {
            return "recipe";
        }
        return ReefTransfer.dispatch(
            new BusPlan(supply, supply::isValidSlot),
            west.input(),
            east.input(),
            rod,
            split,
            slot -> west.room(split.west),
            slot -> east.room(split.east),
            () -> connected(supply, rod, west, east, false),
            () -> connected(supply, rod, west, east, true),
            () -> MedusaTurns.INSTANCE.received(supply));
    }

    private boolean connected(MTEHatchInputBus supply, ItemStack rod, Worker west, Worker east, boolean loaded) {
        return accessible() && owner.getHeldItem() == null
            && source() == supply
            && extractable(supply, rod)
            && west.ready(split.west, loaded)
            && east.ready(split.east, loaded);
    }

    private static boolean extractable(MTEHatchInputBus bus, ItemStack rod) {
        return extractable(bus, rod, NORTH);
    }

    static boolean extractable(MTEHatchInputBus bus, ItemStack rod, ForgeDirection face) {
        for (int i = 0; i < bus.getSizeInventory(); i++) {
            if (!bus.isValidSlot(i)) continue;
            ItemStack stack = bus.getStackInSlot(i);
            if (stack == null || !rod.isItemEqual(stack) || stack.hasTagCompound()) continue;
            if (stack.stackSize < 1 || stack.stackSize > bus.getStackSizeLimit(i, stack)
                || !bus.getBaseMetaTileEntity()
                    .canExtractItem(i, stack, face.ordinal()))
                return false;
        }
        return true;
    }

    private static boolean selected(MTEBasicMachine machine) {
        ItemStack circuit = machine.getStackInSlot(machine.getCircuitSlot());
        return circuit != null && circuit.stackSize == 0
            && ItemStack.areItemStacksEqual(circuit, GTUtility.getIntegratedCircuit(ReefRecipes.SELECTOR));
    }

    /** Leave tools, foreign inputs, tank contents and undelivered output entirely under GT control. */
    private static boolean idle(MTEBasicMachine machine, boolean loaded) {
        if (machine.mProgresstime != 0 || machine.mMaxProgresstime != 0
            || machine.mEUt != 0
            || machine.mStuttering
            || machine.mOutputFluid != null
            || machine.getFillableStack() != null
            || machine.getDrainableStack() != null
            || machine.getStackInSlot(machine.dechargerSlotStartIndex()) != null
            || machine.getStackInSlot(machine.getSpecialSlotIndex()) != null
            || machine.mInputSlotCount == 0
            || machine.mOutputItems.length == 0) return false;
        for (int i = loaded ? 1 : 0; i < machine.mInputSlotCount; i++) {
            if (machine.getStackInSlot(machine.getInputSlot() + i) != null) return false;
        }
        for (int i = 0; i < machine.mOutputItems.length; i++) {
            if (machine.mOutputItems[i] != null || machine.getStackInSlot(machine.getOutputSlot() + i) != null)
                return false;
        }
        return true;
    }

    private final class Worker {

        private final MTEBasicMachine machine;
        private final ForgeDirection side;
        private final GTRecipe recipe;
        private final long stored;
        private final ReefSplit.Lane lane;

        Worker(MTEBasicMachine machine, ForgeDirection side) {
            this.machine = machine;
            this.side = side;
            recipe = ReefRecipes.support(machine.maxEUInput());
            // Same calculator and startup threshold as MTEBasicMachine, with no mutation of the running machine.
            OverclockCalculator calculator = machine.getOverclockDescriber()
                .createCalculator(
                    new OverclockCalculator().setRecipeEUt(recipe.mEUt)
                        .setDuration(recipe.mDuration),
                    recipe);
            calculator.calculate();
            stored = machine.getBaseMetaTileEntity()
                .getStoredEU();
            lane = new ReefSplit.Lane(
                calculator.getDuration(),
                Math.toIntExact(calculator.getConsumption()),
                machine.getMinimumStoredEU() / 2,
                stored);
        }

        boolean unique(int batches) {
            return ReefRecipes.unique(machine.maxEUInput(), recipe, batches);
        }

        BusPlan input() {
            return new BusPlan(machine, slot -> slot == machine.getInputSlot());
        }

        long room(int batches) {
            ItemStack rods = ReefRecipes.rods(batches * RODS);
            int slot = machine.getInputSlot();
            return machine.getBaseMetaTileEntity()
                .canInsertItem(
                    slot,
                    rods,
                    side.getOpposite()
                        .ordinal()) ? machine.getStackSizeLimit(slot, rods) : 0;
        }

        boolean ready(int batches, boolean loaded) {
            return assembler(side) == machine && selected(machine)
                && idle(machine, loaded)
                && machine.getBaseMetaTileEntity()
                    .getStoredEU() == stored
                && (loaded || room(batches) >= batches * RODS);
        }
    }
}
