package biotech.platform.gtnh.farm;

import static biotech.content.plan.DigesterPlan.BREW;
import static biotech.content.plan.DigesterPlan.MIX;
import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.NORTH;
import static net.minecraftforge.common.util.ForgeDirection.SOUTH;
import static net.minecraftforge.common.util.ForgeDirection.WEST;

import java.util.UUID;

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

import biotech.content.gtnh.garden.DigesterRecipes;
import biotech.content.plan.DigesterPlan;
import biotech.core.farm.FarmPlan.Status;
import biotech.core.farm.WorldTree.Kind;
import biotech.integrations.cropsnh.CropEvidence;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.machine.HatchAccess;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.platform.gtnh.platinum.BusPlan;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.Materials;
import gregtech.api.enums.MetaTileEntityIDs;
import gregtech.api.enums.TierEU;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTEBasicMachineWithRecipe;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;
import gregtech.api.util.OverclockCalculator;
import gregtech.common.tileentities.machines.basic.MTEPotionBrewer;

/** Transfer one explicitly selected surplus lot. Neither consumption nor production is performed by the console. */
public final class DigesterStation {

    private static boolean busy;

    private final WorldServer world;
    private final int x, y, z;
    private final Chunk chunk;
    private final EntityPlayerMP owner;
    private final UUID team;
    private final FlytrapLedger ledger;
    private DigesterRecipes recipes;
    private DigesterPlan stage;
    private ItemStack sample;
    private MetaTileEntity source;
    private MTEBasicMachine target;

    private DigesterStation(WorldServer world, int x, int y, int z, EntityPlayerMP owner, UUID team,
        FlytrapLedger ledger) {
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.owner = owner;
        this.team = team;
        this.ledger = ledger;
        chunk = loaded();
    }

    public static boolean activate(String name, World world, int x, int y, int z, EntityPlayer actor, UUID team,
        FlytrapLedger ledger) {
        if (!"digester".equals(name)) return false;
        if (busy || !InteractionAccess.online(world, actor)) return true;
        busy = true;
        try {
            DigesterStation station = new DigesterStation(
                (WorldServer) world,
                x,
                y,
                z,
                (EntityPlayerMP) actor,
                team,
                ledger);
            String message;
            try {
                message = station.use();
            } catch (RuntimeException failure) {
                LogManager.getLogger("biotech")
                    .error("Digester stopped at {},{},{}. Inspect both inventories.", x, y, z, failure);
                message = "review";
            }
            actor.addChatMessage(
                new ChatComponentTranslation(
                    "biotech.digester." + message,
                    station.sample == null ? 0 : station.sample.stackSize));
            return true;
        } finally {
            busy = false;
        }
    }

    private String use() {
        if (!allowed()) return "denied";
        if (owner.getHeldItem() == null) return "hint";
        if (!ledger.harvested(team, CropEvidence.WHEAT)) return "unlock";
        recipes = DigesterRecipes.discover();
        if (recipes == null) return "recipe";
        stage = recipes.select(owner.getHeldItem());
        if (stage == null) return "sample";
        sample = owner.getHeldItem()
            .copy();
        source = supply();
        target = receiver();
        if (source == null || target == null) return stage == MIX ? "line" : "brewery";
        BusPlan out = new BusPlan(source, this::eligible);
        long stock = out.count(sample);
        String error = check(stock, false);
        if (error != null) return error;
        BusPlan in = new BusPlan(target, slot -> slot == inlet());
        if (!out.move(in, sample, stage.batch, slot -> target.getStackSizeLimit(slot, sample))) return "blocked";
        if (!BusPlan
            .commitChecked(() -> check(stock, false) == null, () -> check(stock, true) == null, () -> true, out, in))
            return "changed";
        return stage == MIX ? "mix" : "brew";
    }

    private Chunk loaded() {
        long key = ChunkCoordIntPair.chunkXZ2Int(x >> 4, z >> 4);
        return (Chunk) world.theChunkProviderServer.loadedChunkHashMap.getValueByKey(key);
    }

    private boolean accessible(int wx, int wz) {
        double reach = Math.min(8, owner.theItemInWorldManager.getBlockReachDistance());
        return chunk != null && chunk == loaded()
            && chunk.isChunkLoaded
            && chunk.worldObj == world
            && (wx >> 4) == chunk.xPosition
            && (wz >> 4) == chunk.zPosition
            && y >= 0
            && y < world.getActualHeight()
            && reach > 0
            && owner.getDistanceSq(wx + 0.5, y + 0.5, wz + 0.5) <= reach * reach
            && InteractionAccess.editable(world, owner, wx, y, wz);
    }

    private boolean allowed() {
        ItemStack station = Works.stack(DigesterPlan.STATION);
        return InteractionAccess.online(world, owner) && !owner.isSneaking()
            && owner.theItemInWorldManager.getGameType() == GameType.SURVIVAL
            && !owner.capabilities.isCreativeMode
            && owner.openContainer == owner.inventoryContainer
            && owner.inventory.getItemStack() == null
            && owner.inventory.currentItem >= 0
            && owner.inventory.currentItem < 9
            && owner.inventory.mainInventory.length >= 36
            && owner.getHeldItem() == owner.inventory.mainInventory[owner.inventory.currentItem]
            && team != null
            && team.equals(FlytrapTile.teamOf(owner))
            && ledger != null
            && ledger.available()
            && ledger == FlytrapLedger.get(world)
            && team.equals(ledger.resolve(team))
            && station != null
            && accessible(x, z)
            && chunk.getBlock(x & 15, y, z & 15) == Block.getBlockFromItem(station.getItem())
            && chunk.getBlockMetadata(x & 15, y, z & 15) == station.getItemDamage()
            && !chunk.chunkTileEntityMap.containsKey(new ChunkPosition(x & 15, y, z & 15));
    }

    /** Inspect loaded tiles directly. GT's player access helper can assign previously unowned machines. */
    private <T extends MetaTileEntity> T port(ForgeDirection side, Class<T> type) {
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
            || !owner.getUniqueID()
                .equals(base.getOwnerUuid())
            || base.getMetaTileEntity() == null
            || base.getMetaTileEntity()
                .getClass() != type)
            return null;
        for (ForgeDirection face : ForgeDirection.VALID_DIRECTIONS) if (base.hasCoverAtSide(face)) return null;
        T device = type.cast(base.getMetaTileEntity());
        return device.getBaseMetaTileEntity() == base && device.isValid()
            && device.isAccessAllowed(owner)
            && device.getTileEntityBaseType() == chunk.getBlockMetadata(wx & 15, y, wz & 15) ? device : null;
    }

    private MTEBasicMachine mixer() {
        MTEBasicMachine machine = port(EAST, MTEBasicMachineWithRecipe.class);
        return machine != null && machine.getRecipeMap() == RecipeMaps.mixerRecipes
            && machine.getBaseMetaTileEntity()
                .getMetaTileID() == MetaTileEntityIDs.MIXER_HV.ID
            && !machine.doesAutoOutput() ? machine : null;
    }

    private MetaTileEntity supply() {
        if (stage == BREW) return mixer();
        MTEHatchInputBus bus = port(WEST, MTEHatchInputBus.class);
        return bus != null && bus.mRecipeMap == null
            && bus.getMachineCraftingIcon() == null
            && bus.getBaseMetaTileEntity()
                .getFrontFacing() == EAST ? bus : null;
    }

    private MTEBasicMachine receiver() {
        if (stage == MIX) return mixer();
        MTEBasicMachine machine = port(NORTH, MTEPotionBrewer.class);
        return machine != null && machine.getRecipeMap() == RecipeMaps.brewingRecipes
            && machine.getBaseMetaTileEntity()
                .getMetaTileID() == MetaTileEntityIDs.BREWERY_HV.ID ? machine : null;
    }

    private boolean eligible(int slot) {
        if (!source.isValidSlot(slot)) return false;
        if (stage == BREW) {
            MTEBasicMachine mixer = (MTEBasicMachine) source;
            if (slot < mixer.getOutputSlot() || slot >= mixer.getOutputSlot() + mixer.mOutputItems.length) return false;
        }
        ItemStack item = source.getStackInSlot(slot);
        return recipes.select(item) == stage && item.stackSize <= source.getStackSizeLimit(slot, item)
            && source.getBaseMetaTileEntity()
                .canExtractItem(slot, item, (stage == MIX ? EAST : WEST).ordinal());
    }

    private int inlet() {
        return target.getInputSlot() + (stage == MIX ? 1 : 0);
    }

    private static boolean idle(MTEBasicMachine machine) {
        if (machine.mMaxProgresstime != 0 || machine.mProgresstime != 0 || machine.mOutputFluid != null) return false;
        for (ItemStack pending : machine.mOutputItems) if (pending != null) return false;
        return true;
    }

    private String check(long stock, boolean written) {
        if (!allowed() || !ledger.harvested(team, CropEvidence.WHEAT)
            || !ItemStack.areItemStacksEqual(sample, owner.getHeldItem())
            || source != supply()
            || target != receiver()) return "changed";
        if (!idle(target) || (stage == BREW && !idle((MTEBasicMachine) source))) return "busy";
        long current = 0;
        for (int i = 0; i < source.getSizeInventory(); i++)
            if (eligible(i)) current += source.getStackInSlot(i).stackSize;
        if (current != stock - (written ? stage.batch : 0)) return "changed";
        ItemStack lot = sample.copy();
        lot.stackSize = stage.batch;
        if (!ItemStack.areItemStacksEqual(written ? lot : null, target.getStackInSlot(inlet()))) return "busy";
        if (!written && !target.getBaseMetaTileEntity()
            .canInsertItem(inlet(), lot, (stage == MIX ? WEST : SOUTH).ordinal())) return "side";
        if (target.getStackInSlot(target.getSpecialSlotIndex()) != null
            || GTUtility.isDebugItem(target.getStackInSlot(target.dechargerSlotStartIndex()))) return "busy";
        ItemStack dirt = null;
        for (int i = 0; i < target.mInputSlotCount; i++) {
            int slot = target.getInputSlot() + i;
            if (slot == inlet()) continue;
            ItemStack item = target.getStackInSlot(slot);
            if (i == 0 && stage == MIX) dirt = item;
            else if (item != null) return "busy";
        }
        if (stage == MIX && (dirt == null || !new ItemStack(Blocks.dirt).isItemEqual(dirt)
            || dirt.hasTagCompound()
            || dirt.stackSize < 1
            || dirt.stackSize > dirt.getMaxStackSize()
            || !ItemStack
                .areItemStacksEqual(GTUtility.getIntegratedCircuit(2), target.getStackInSlot(target.getCircuitSlot()))))
            return "setup";
        FluidStack water = target.getFillableStack();
        if (water == null || water.amount < stage.water
            || water.amount > target.getCapacity()
            || water.tag != null
            || !water.isFluidEqual(Materials.Water.getFluid(stage.water))) return "water";
        if (!recipes.unique(stage, dirt, water)) return "recipe";
        GTRecipe recipe = stage == MIX ? recipes.mixer : recipes.brewery;
        OverclockCalculator clock = target.getOverclockDescriber()
            .createCalculator(
                new OverclockCalculator().setRecipeEUt(recipe.mEUt)
                    .setDuration(recipe.mDuration),
                recipe);
        clock.calculate();
        long energy = target.getBaseMetaTileEntity()
            .getStoredEU();
        if (target.maxEUInput() != TierEU.HV || energy < target.getMinimumStoredEU() / 2) return "power";
        Status status = stage.check(
            stage.input,
            Kind.PLAIN,
            sample.stackSize,
            stock,
            room(),
            energy,
            clock.getDuration(),
            clock.getConsumption());
        if (status == Status.RESERVED) return "reserve";
        if (status == Status.NO_SPACE) return "blocked";
        if (status == Status.NO_POWER) return "power";
        return status == Status.READY ? null : "recipe";
    }

    private long room() {
        FluidStack tank = target.getDrainableStack();
        if (stage == BREW) {
            if (tank == null) return target.getCapacity();
            if (tank.amount <= 0 || tank.amount > target.getCapacity()
                || !tank.isFluidEqual(Materials.Biomass.getFluid(BREW.amount))) return 0;
            return target.getCapacity() - tank.amount;
        }
        if (tank != null) return 0;
        // GT checks its first output slot even when other slots are free.
        int slot = target.getOutputSlot();
        ItemStack product = recipes.mixer.getOutput(0);
        int capacity = Math.min(product.getMaxStackSize(), target.getStackSizeLimit(slot, product));
        ItemStack held = target.getStackInSlot(slot);
        if (held == null) return capacity;
        return recipes.select(held) == BREW ? Math.max(0, capacity - held.stackSize) : 0;
    }
}
