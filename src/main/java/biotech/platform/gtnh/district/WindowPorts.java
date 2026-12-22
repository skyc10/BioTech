package biotech.platform.gtnh.district;

import static biotech.content.gtnh.foundry.FoundryRecipes.WINDOW;
import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.NORTH;
import static net.minecraftforge.common.util.ForgeDirection.SOUTH;
import static net.minecraftforge.common.util.ForgeDirection.WEST;

import java.util.EnumMap;
import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings.GameType;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.util.ForgeDirection;

import biotech.content.gtnh.district.WindowBill;
import biotech.core.industry.district.WindowOrder;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.construction.SitePorts;
import biotech.platform.gtnh.machine.HatchAccess;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachineWithRecipe;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTUtility;

/** Only the existing five blocks in the operator's loaded chunk. Never open a UI or assign an owner. */
final class WindowPorts {

    private final WorldServer world;
    private final EntityPlayerMP owner;
    private final UUID team;
    private final FlytrapLedger ledger;
    private final int x, y, z, selected;
    private final Chunk chunk;
    private final ItemStack hand;
    private final EnumMap<ForgeDirection, BaseMetaTileEntity> bases = new EnumMap<>(ForgeDirection.class);
    MTEBasicMachineWithRecipe cutter, maker;
    MTEHatchInputBus stock, receiver;

    WindowPorts(WorldServer world, int x, int y, int z, EntityPlayerMP player, UUID team, FlytrapLedger ledger) {
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        owner = player;
        this.team = team;
        this.ledger = ledger;
        selected = player.inventory.currentItem;
        hand = player.getHeldItem();
        chunk = loaded();
    }

    private Chunk loaded() {
        long key = ChunkCoordIntPair.chunkXZ2Int(x >> 4, z >> 4);
        return (Chunk) world.theChunkProviderServer.loadedChunkHashMap.getValueByKey(key);
    }

    private boolean accessible(int wx, int wz) {
        double reach = Math.min(8, owner.theItemInWorldManager.getBlockReachDistance());
        return chunk != null && loaded() == chunk
            && chunk.isChunkLoaded
            && chunk.worldObj == world
            && chunk.xPosition == (wx >> 4)
            && chunk.zPosition == (wz >> 4)
            && y >= 0
            && y < Math.min(world.getActualHeight(), 256)
            && reach > 0
            && owner.getDistanceSq(wx + 0.5, y + 0.5, wz + 0.5) <= reach * reach
            && InteractionAccess.editable(world, owner, wx, y, wz)
            && !SitePorts.locked(world, wx, y, wz);
    }

    private boolean authorized() {
        ItemStack station = Works.stack("biotech:" + WINDOW);
        return station != null && InteractionAccess.online(world, owner)
            && owner.theItemInWorldManager.getGameType() == GameType.SURVIVAL
            && !owner.capabilities.isCreativeMode
            && !owner.isSneaking()
            && owner.openContainer == owner.inventoryContainer
            && owner.inventory.getItemStack() == null
            && selected >= 0
            && selected < 9
            && owner.inventory.currentItem == selected
            && owner.inventory.mainInventory.length >= 36
            && owner.inventory.mainInventory[selected] == hand
            && owner.getHeldItem() == hand
            && ItemStack.areItemStacksEqual(hand, new ItemStack(Items.compass))
            && team != null
            && team.equals(FlytrapTile.teamOf(owner))
            && ledger != null
            && ledger == FlytrapLedger.get(world)
            && ledger.available()
            && team.equals(ledger.resolve(team))
            && accessible(x, z)
            && chunk.getBlock(x & 15, y, z & 15) == Block.getBlockFromItem(station.getItem())
            && chunk.getBlockMetadata(x & 15, y, z & 15) == station.getItemDamage()
            && !chunk.chunkTileEntityMap.containsKey(new ChunkPosition(x & 15, y, z & 15));
    }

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
        if (bases.getOrDefault(side, base) != base || !HatchAccess.available(base)
            || base.getTimer() <= 1
            || base.privateAccess()
            || !owner.getUniqueID()
                .equals(base.getOwnerUuid())
            || base.getMetaTileEntity() == null
            || base.getMetaTileEntity()
                .getClass() != type)
            return null;
        for (ForgeDirection face : ForgeDirection.VALID_DIRECTIONS) if (base.hasCoverAtSide(face)) return null;
        T part = type.cast(base.getMetaTileEntity());
        if (!part.isValid() || part.getBaseMetaTileEntity() != base
            || !part.isAccessAllowed(owner)
            || part.getTileEntityBaseType() != chunk.getBlockMetadata(wx & 15, y, wz & 15)) return null;
        bases.put(side, base);
        return part;
    }

    private static boolean bus(MTEHatchInputBus bus, ForgeDirection face) {
        return bus.mRecipeMap == null && bus.getMachineCraftingIcon() == null
            && bus.getBaseMetaTileEntity()
                .getFrontFacing() == face
            && bus.getStackInSlot(bus.getCircuitSlot()) == null
            && bus.getCircuitSlot() == bus.getSizeInventory() - 1;
    }

    private static boolean machine(MTEBasicMachineWithRecipe machine, boolean cutting) {
        int meta = machine.getBaseMetaTileEntity()
            .getMetaTileID();
        return WindowBill.supported(cutting, meta, machine.mTier, machine.maxEUInput())
            && machine.getRecipeMap() == (cutting ? RecipeMaps.cutterRecipes : RecipeMaps.assemblerRecipes)
            && machine.mMainFacing == (cutting ? NORTH : SOUTH)
            && machine.mInputSlotCount == (cutting ? 2 : 9)
            && machine.mOutputItems.length == (cutting ? (machine.mTier <= 2 ? 2 : 4) : 1)
            && !machine.doesAutoOutput()
            && machine.allowSelectCircuit()
            && ItemStack.areItemStacksEqual(
                machine.getStackInSlot(machine.getCircuitSlot()),
                cutting ? null : GTUtility.getIntegratedCircuit(WindowBill.DIAL));
    }

    private boolean settings() {
        return bus(stock, WEST) && bus(receiver, EAST) && machine(cutter, true) && machine(maker, false);
    }

    String open() {
        if (!authorized()) return "access";
        stock = device(WEST, MTEHatchInputBus.class);
        receiver = device(EAST, MTEHatchInputBus.class);
        cutter = device(NORTH, MTEBasicMachineWithRecipe.class);
        maker = device(SOUTH, MTEBasicMachineWithRecipe.class);
        if (stock == null || receiver == null || cutter == null || maker == null) return "ports";
        return settings() ? null : "setup";
    }

    boolean connected() {
        return authorized() && device(WEST, MTEHatchInputBus.class) == stock
            && device(EAST, MTEHatchInputBus.class) == receiver
            && device(NORTH, MTEBasicMachineWithRecipe.class) == cutter
            && device(SOUTH, MTEBasicMachineWithRecipe.class) == maker
            && settings();
    }

    void remember(WindowOrder step) {
        WindowJournal.transferred(world, x, y, z, owner, team, step);
    }

    private static boolean exposed(IGregTechTileEntity base, int slot, ForgeDirection face) {
        for (int i : base.getAccessibleSlotsFromSide(face.ordinal())) if (i == slot) return true;
        return false;
    }

    static boolean extractable(MetaTileEntity device, int slot, ItemStack stack, ForgeDirection face) {
        IGregTechTileEntity base = device.getBaseMetaTileEntity();
        return exposed(base, slot, face) && base.canExtractItem(slot, stack, face.ordinal());
    }

    static int capacity(MetaTileEntity device, int slot, ItemStack stack, ForgeDirection face) {
        IGregTechTileEntity base = device.getBaseMetaTileEntity();
        if (!exposed(base, slot, face) || !base.isItemValidForSlot(slot, stack)
            || !base.canInsertItem(slot, stack, face.ordinal())) return 0;
        return Math.min(stack.getMaxStackSize(), device.getStackSizeLimit(slot, stack));
    }
}
