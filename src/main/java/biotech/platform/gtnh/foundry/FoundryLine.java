package biotech.platform.gtnh.foundry;

import static net.minecraftforge.common.util.ForgeDirection.SOUTH;
import static net.minecraftforge.common.util.ForgeDirection.WEST;

import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings.GameType;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.util.ForgeDirection;

import biotech.content.gtnh.foundry.FoundryMaterial;
import biotech.content.gtnh.foundry.FoundryRecipes;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.construction.FoundryDemand;
import biotech.platform.gtnh.construction.SiteBlock;
import biotech.platform.gtnh.construction.SiteTile;
import biotech.platform.gtnh.machine.HatchAccess;
import biotech.platform.gtnh.machine.ShiftManager;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.presentation.construction.NestingView;
import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachineWithRecipe;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTUtility;

/** One server-thread interaction. Coordinates are relative to the assembler, never to the player's facing. */
final class FoundryLine {

    private final String station;
    private final WorldServer world;
    private final int x, y, z, selected;
    private final EntityPlayerMP owner;
    private final UUID team;
    private final FlytrapLedger ledger;
    private final Chunk chunk;
    private final ItemStack hand;
    final ItemStack sample;
    MTEBasicMachineWithRecipe maker;
    MTEHatchInputBus stock, receiver;
    int circuit, reserve;
    private SiteTile site;
    private MTEHatchEnergy power;
    private Binding binding;
    private long revision;
    private ForgeDirection output;
    NestingView demand;

    /** Physical identities and settings only. Re-read all inventories and the terminal estimate on every attempt. */
    static final class Binding {

        private final MTEBasicMachineWithRecipe maker;
        private final MTEHatchInputBus stock, receiver;
        private final MTEHatchEnergy power;
        private final SiteTile site;
        private final int circuit, reserve;
        private final long revision;
        private final ForgeDirection output;
        private final boolean stockUnlimited, receiverUnlimited;
        private final IGregTechTileEntity stockTile, receiverTile, makerTile, powerTile;

        Binding(FoundryLine line) {
            maker = line.maker;
            stock = line.stock;
            receiver = line.receiver;
            power = line.power;
            site = line.site;
            circuit = line.circuit;
            reserve = line.reserve;
            revision = line.revision;
            output = line.output;
            stockUnlimited = stock.disableLimited;
            receiverUnlimited = receiver.disableLimited;
            stockTile = stock.getBaseMetaTileEntity();
            receiverTile = receiver.getBaseMetaTileEntity();
            makerTile = maker.getBaseMetaTileEntity();
            powerTile = power.getBaseMetaTileEntity();
        }

        boolean matches(FoundryLine line) {
            return maker == line.maker && stock == line.stock
                && receiver == line.receiver
                && power == line.power
                && site == line.site
                && circuit == line.circuit
                && reserve == line.reserve
                && revision == line.revision
                && output == line.output
                && stockUnlimited == stock.disableLimited
                && receiverUnlimited == receiver.disableLimited
                && stockTile == stock.getBaseMetaTileEntity()
                && receiverTile == receiver.getBaseMetaTileEntity()
                && makerTile == maker.getBaseMetaTileEntity()
                && powerTile == power.getBaseMetaTileEntity();
        }
    }

    FoundryLine(String name, WorldServer world, int x, int y, int z, EntityPlayerMP player, UUID team,
        FlytrapLedger ledger) {
        this.station = name;
        this.world = world;
        this.x = x - FoundryRecipes.offset(name);
        this.y = y;
        this.z = z + 1;
        this.owner = player;
        this.team = team;
        this.ledger = ledger;
        chunk = loaded();
        selected = player.inventory.currentItem;
        hand = selected >= 0 && selected < 9 && player.inventory.mainInventory.length >= 36
            ? player.inventory.mainInventory[selected]
            : null;
        sample = ItemStack.copyItemStack(hand);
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
            && InteractionAccess.editable(world, owner, wx, y, wz);
    }

    private boolean authorized() {
        if (!InteractionAccess.online(world, owner) || owner.isSneaking()
            || owner.theItemInWorldManager.getGameType() != GameType.SURVIVAL
            || owner.capabilities.isCreativeMode
            || owner.openContainer != owner.inventoryContainer
            || owner.inventory.getItemStack() != null
            || selected < 0
            || selected >= 9
            || owner.inventory.currentItem != selected
            || owner.inventory.mainInventory.length < 36
            || owner.inventory.mainInventory[selected] != hand
            || owner.getHeldItem() != hand
            || !ItemStack.areItemStacksEqual(sample, hand)
            || team == null
            || !team.equals(FlytrapTile.teamOf(owner))
            || ledger == null
            || !ledger.available()
            || ledger != FlytrapLedger.get(world)
            || !team.equals(ledger.resolve(team))) return false;
        int button = x + FoundryRecipes.offset(station);
        ItemStack console = Works.stack("biotech:" + station);
        return console != null && accessible(button, z - 1)
            && chunk.getBlock(button & 15, y, (z - 1) & 15) == Block.getBlockFromItem(console.getItem())
            && chunk.getBlockMetadata(button & 15, y, (z - 1) & 15) == console.getItemDamage()
            && !chunk.chunkTileEntityMap.containsKey(new ChunkPosition(button & 15, y, (z - 1) & 15));
    }

    private TileEntity tile(int wx) {
        TileEntity tile = chunk.chunkTileEntityMap.get(new ChunkPosition(wx & 15, y, z & 15));
        return tile != null && !tile.isInvalid()
            && tile.getWorldObj() == world
            && tile.xCoord == wx
            && tile.yCoord == y
            && tile.zCoord == z ? tile : null;
    }

    private <T extends MetaTileEntity> T device(int dx, Class<T> type) {
        int wx = x + dx;
        if (!accessible(wx, z) || chunk.getBlock(wx & 15, y, z & 15) != GregTechAPI.sBlockMachines) return null;
        TileEntity tile = tile(wx);
        if (!(tile instanceof BaseMetaTileEntity)) return null;
        BaseMetaTileEntity base = (BaseMetaTileEntity) tile;
        if (!HatchAccess.available(base) || base.getTimer() <= 1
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
            && device.getTileEntityBaseType() == chunk.getBlockMetadata(wx & 15, y, z & 15) ? device : null;
    }

    private static int dial(ItemStack stack) {
        if (stack == null) return 0;
        int setting = stack.getItemDamage();
        return setting >= 1 && setting <= 24
            && ItemStack.areItemStacksEqual(stack, GTUtility.getIntegratedCircuit(setting)) ? setting : -1;
    }

    /** Read every physical bus slot. A disabled output or ineligible tag is never counted towards a floor. */
    private static boolean clear(MTEHatchInputBus bus) {
        if (bus.getMachineCraftingIcon() != null || bus.mRecipeMap != null
            || bus.getBaseMetaTileEntity()
                .getFrontFacing() != WEST)
            return false;
        for (int i = 0; i < bus.getSizeInventory(); ++i) {
            ItemStack item = bus.getStackInSlot(i);
            if (item == null || i == bus.getCircuitSlot()) continue;
            if (!plain(bus, i, item) || !extractable(bus, i, item, WEST)) return false;
        }
        return true;
    }

    static boolean plain(MetaTileEntity device, int slot, ItemStack stack) {
        return stack.getItem() != null && stack.stackSize > 0
            && !stack.hasTagCompound()
            && stack.stackSize <= Math.min(stack.getMaxStackSize(), device.getStackSizeLimit(slot, stack));
    }

    private static boolean exposed(IGregTechTileEntity base, int slot, ForgeDirection face) {
        for (int i : base.getAccessibleSlotsFromSide(face.ordinal())) if (i == slot) return true;
        return false;
    }

    static boolean extractable(MetaTileEntity device, int slot, ItemStack part, ForgeDirection face) {
        IGregTechTileEntity base = device.getBaseMetaTileEntity();
        return exposed(base, slot, face) && base.canExtractItem(slot, part, face.ordinal());
    }

    static int capacity(MetaTileEntity device, int slot, ItemStack part) {
        IGregTechTileEntity base = device.getBaseMetaTileEntity();
        if (!exposed(base, slot, WEST) || !base.isItemValidForSlot(slot, part)
            || !base.canInsertItem(slot, part, WEST.ordinal())) return 0;
        return Math.min(part.getMaxStackSize(), device.getStackSizeLimit(slot, part));
    }

    private boolean configured() {
        return reserve >= 0 && dial(stock.getStackInSlot(stock.getCircuitSlot())) == reserve
            && receiver.getStackInSlot(receiver.getCircuitSlot()) == null
            && clear(stock)
            && clear(receiver)
            && FoundryMaterial.supported(
                maker.getBaseMetaTileEntity()
                    .getMetaTileID(),
                maker.mTier,
                maker.maxEUInput())
            && maker.getRecipeMap() == RecipeMaps.assemblerRecipes
            && maker.mMainFacing == SOUTH
            && !maker.doesAutoOutput()
            && maker.mOutputItems.length == 1
            && maker.mInputSlotCount >= 4
            && maker.allowSelectCircuit()
            && dial(maker.getStackInSlot(maker.getCircuitSlot())) == circuit;
    }

    boolean idle() {
        return maker.mProgresstime == 0 && maker.mMaxProgresstime == 0
            && maker.mEUt == 0
            && !maker.mStuttering
            && !maker.getBaseMetaTileEntity()
                .isActive()
            && maker.mOutputFluid == null
            && maker.mOutputItems[0] == null
            && maker.getDrainableStack() == null
            && maker.getStackInSlot(maker.getSpecialSlotIndex()) == null;
    }

    boolean emptyInputs() {
        for (int i = 0; i < maker.mInputSlotCount; i++)
            if (maker.getStackInSlot(maker.getInputSlot() + i) != null) return false;
        return true;
    }

    String open(boolean attended) {
        if (!authorized()) return "access";
        stock = device(-1, MTEHatchInputBus.class);
        receiver = device(1, MTEHatchInputBus.class);
        maker = device(0, MTEBasicMachineWithRecipe.class);
        if (stock == null || receiver == null || maker == null) return "ports";
        circuit = dial(maker.getStackInSlot(maker.getCircuitSlot()));
        reserve = dial(stock.getStackInSlot(stock.getCircuitSlot()));
        if (!configured()) return "setup";
        if (!attended && (!idle() || !emptyInputs())) return "busy";
        if (!accessible(x + 2, z)) return "ports";
        if (!attended && sample != null) return hasTerminal() ? "separate" : null;
        if (!hasTerminal() || !(tile(x + 2) instanceof SiteTile)) return "site";
        site = (SiteTile) tile(x + 2);
        if (attended) {
            power = device(3, MTEHatchEnergy.class);
            output = maker.getBaseMetaTileEntity()
                .getFrontFacing();
            revision = FoundryDemand.revision(site, owner);
            if (power == null || revision < 0) return "site";
        }
        demand = FoundryDemand.preview(site, owner);
        return demand == null || attended && revision != FoundryDemand.revision(site, owner) ? "site" : null;
    }

    private boolean hasTerminal() {
        return chunk.getBlock((x + 2) & 15, y, z & 15) instanceof SiteBlock;
    }

    boolean resume(Binding expected) {
        binding = expected;
        return sample == null && open(true) == null && binding.matches(this);
    }

    boolean connected(String product, int received) {
        if (!authorized() || device(-1, MTEHatchInputBus.class) != stock
            || device(1, MTEHatchInputBus.class) != receiver
            || device(0, MTEBasicMachineWithRecipe.class) != maker
            || !configured()
            || !idle()
            || !accessible(x + 2, z)) return false;
        if (sample != null && power == null) return !hasTerminal();
        if (site == null || !hasTerminal() || tile(x + 2) != site) return false;
        if (power != null && (device(3, MTEHatchEnergy.class) != power || maker.getBaseMetaTileEntity()
            .getFrontFacing() != output || FoundryDemand.revision(site, owner) != revision)) return false;
        NestingView current = FoundryDemand.preview(site, owner);
        return current != null && current.drawing.equals(demand.drawing)
            && current.floor == demand.floor
            && current.estimate.outstanding.equals(demand.estimate.outstanding)
            && (power == null || FoundryDemand.revision(site, owner) == revision)
            && current.stock.getOrDefault(product, 0L) == demand.stock.getOrDefault(product, 0L) + received
            && (binding == null || binding.matches(this)
                && ShiftManager.current(world, x + FoundryRecipes.offset(station), y, z - 1, owner));
    }
}
