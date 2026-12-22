package biotech.platform.gtnh.bridge;

import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.SOUTH;
import static net.minecraftforge.common.util.ForgeDirection.WEST;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings.GameType;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.util.ForgeDirection;

import org.apache.logging.log4j.LogManager;

import biotech.content.gtnh.archipelago.PearlRecipes;
import biotech.content.gtnh.archipelago.ReefRecipes;
import biotech.content.gtnh.archipelago.RefitRecipes;
import biotech.content.gtnh.bridge.GraftBeamRecipe;
import biotech.core.industry.bridge.GraftWindow;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.machine.HatchAccess;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.platform.gtnh.platinum.BusPlan;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.MetaTileEntityIDs;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachineWithRecipe;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTUtility;

/** West assembler output to the Echo Conch's west input. The east outlet is inspected but never written. */
public final class GraftBeamStation {

    private static final Map<WorldServer, GraftWindow<ChunkPosition>> WINDOWS = new WeakHashMap<>();
    private static boolean busy;

    private final WorldServer world;
    private final int x, y, z;
    private final EntityPlayerMP owner;
    private final UUID team;
    private final FlytrapLedger ledger;
    private final Chunk chunk;
    private final ChunkPosition link;
    private final GraftWindow<ChunkPosition> window;
    private final int tick;
    private MTEBasicMachineWithRecipe maker;
    private MTEHatchInputBus feed;
    private MTEHatchOutputBus outlet;
    private ItemStack frame;
    private int destination = -1;

    private GraftBeamStation(WorldServer world, int x, int y, int z, EntityPlayerMP owner, UUID team,
        FlytrapLedger ledger) {
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.owner = owner;
        this.team = team;
        this.ledger = ledger;
        chunk = loaded();
        link = new ChunkPosition(x, y, z);
        window = WINDOWS.computeIfAbsent(world, ignored -> new GraftWindow<>());
        tick = MinecraftServer.getServer()
            .getTickCounter();
    }

    public static boolean activate(String name, World world, int x, int y, int z, EntityPlayer actor, UUID team,
        FlytrapLedger ledger) {
        if (!GraftBeamRecipe.STATION.equals(name)) return false;
        if (busy || !InteractionAccess.online(world, actor)) return true;
        busy = true;
        try {
            String result;
            try {
                result = new GraftBeamStation((WorldServer) world, x, y, z, (EntityPlayerMP) actor, team, ledger)
                    .send();
            } catch (RuntimeException failure) {
                LogManager.getLogger("biotech")
                    .error("Graft beam stopped at {},{},{}. Inspect both inventories.", x, y, z, failure);
                result = "review";
            }
            actor.addChatMessage(new ChatComponentTranslation("biotech.graft." + result));
            return true;
        } finally {
            busy = false;
        }
    }

    private String send() {
        if (!authorized()) return "denied";
        if (owner.getHeldItem() != null) return "hint";
        if ((x & 15) == 0 || (x & 15) > 12) return "chunk";
        if (!console(2, RefitRecipes.CONCH)) return "line";
        maker = device(-1, MTEBasicMachineWithRecipe.class);
        feed = device(1, MTEHatchInputBus.class);
        outlet = device(3, MTEHatchOutputBus.class);
        if (maker == null || feed == null || outlet == null || !layout()) return "line";
        if (!window.available(tick, link)) return "repeat";
        if (!idle()) return "setup";
        try {
            frame = ReefRecipes.support(maker.maxEUInput())
                .getOutput(0);
        } catch (IllegalArgumentException unavailable) {
            return "recipe";
        }
        if (frame == null || frame.stackSize != 1
            || frame.hasTagCompound()
            || !ItemStack.areItemStacksEqual(frame, PearlRecipes.frame())) return "recipe";
        if (!dedicated()) return "cargo";
        if (!canRelease()) return "blocked";
        int slot = maker.getOutputSlot();
        ItemStack stored = maker.getStackInSlot(slot);
        if (stored != null && !extractable(stored)) return "blocked";
        BusPlan stock = new BusPlan(maker, i -> i == slot);
        BusPlan target = new BusPlan(feed, feed::isValidSlot);
        return GraftTransfer.send(
            stock,
            target,
            frame,
            new BusPlan(outlet, outlet::isValidSlot).count(frame),
            PearlRecipes.KIT.braces,
            this::room,
            this::connected,
            this::connected,
            () -> window.record(tick, link));
    }

    private Chunk loaded() {
        long key = ChunkCoordIntPair.chunkXZ2Int(x >> 4, z >> 4);
        return (Chunk) world.theChunkProviderServer.loadedChunkHashMap.getValueByKey(key);
    }

    private boolean accessible(int dx) {
        double reach = Math.min(8, owner.theItemInWorldManager.getBlockReachDistance());
        int wx = x + dx;
        return chunk != null && chunk == loaded()
            && chunk.isChunkLoaded
            && chunk.worldObj == world
            && (wx >> 4) == chunk.xPosition
            && (z >> 4) == chunk.zPosition
            && y >= 0
            && y < world.getActualHeight()
            && reach > 0
            && owner.getDistanceSq(wx + 0.5, y + 0.5, z + 0.5) <= reach * reach
            && InteractionAccess.editable(world, owner, wx, y, z);
    }

    private boolean console(int dx, String name) {
        ItemStack item = Works.stack("biotech:" + name);
        int local = (x + dx) & 15;
        return item != null && accessible(dx)
            && chunk.getBlock(local, y, z & 15) == Block.getBlockFromItem(item.getItem())
            && chunk.getBlockMetadata(local, y, z & 15) == item.getItemDamage()
            && !chunk.chunkTileEntityMap.containsKey(new ChunkPosition(local, y, z & 15));
    }

    private boolean authorized() {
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
            && console(0, GraftBeamRecipe.STATION);
    }

    /** Read the loaded tile map before asking GT for permission. Never instantiate missing tiles on inspection. */
    private <T extends MetaTileEntity> T device(int dx, Class<T> type) {
        int wx = x + dx;
        if (!accessible(dx) || chunk.getBlock(wx & 15, y, z & 15) != GregTechAPI.sBlockMachines) return null;
        TileEntity tile = chunk.chunkTileEntityMap.get(new ChunkPosition(wx & 15, y, z & 15));
        if (!(tile instanceof BaseMetaTileEntity) || tile.isInvalid()
            || tile.getWorldObj() != world
            || tile.xCoord != wx
            || tile.yCoord != y
            || tile.zCoord != z) return null;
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

    private boolean layout() {
        int type = maker.getBaseMetaTileEntity()
            .getMetaTileID();
        return type >= MetaTileEntityIDs.ASSEMBLER_LV.ID && type <= MetaTileEntityIDs.ASSEMBLER_IV.ID
            && maker.getRecipeMap() == RecipeMaps.assemblerRecipes
            && maker.mMainFacing == SOUTH
            && maker.mOutputItems.length == 1
            && maker.allowSelectCircuit()
            && feed.getBaseMetaTileEntity()
                .getFrontFacing() == WEST
            && outlet.getBaseMetaTileEntity()
                .getFrontFacing() == EAST
            && feed.getMachineCraftingIcon() == null
            && feed.mRecipeMap == null
            && outlet.getMachineCraftingIcon() == null;
    }

    private boolean idle() {
        if (maker.doesAutoOutput() || maker.mProgresstime != 0
            || maker.mMaxProgresstime != 0
            || maker.mEUt != 0
            || maker.mStuttering
            || maker.mOutputFluid != null
            || maker.mOutputItems[0] != null
            || maker.getFillableStack() != null
            || maker.getDrainableStack() != null
            || maker.getStackInSlot(maker.getSpecialSlotIndex()) != null
            || !ItemStack.areItemStacksEqual(
                GTUtility.getIntegratedCircuit(ReefRecipes.SELECTOR),
                maker.getStackInSlot(maker.getCircuitSlot())))
            return false;
        for (int i = 0; i < maker.mInputSlotCount; i++) {
            if (maker.getStackInSlot(maker.getInputSlot() + i) != null) return false;
        }
        return true;
    }

    private boolean plain(MetaTileEntity device, int slot) {
        ItemStack item = device.getStackInSlot(slot);
        return item == null || (frame.isItemEqual(item) && !item.hasTagCompound()
            && item.stackSize > 0
            && item.stackSize <= Math.min(frame.getMaxStackSize(), device.getStackSizeLimit(slot, item)));
    }

    private boolean dedicated() {
        if (!plain(maker, maker.getOutputSlot()) || feed.getStackInSlot(feed.getCircuitSlot()) != null) return false;
        for (int i = 0; i < feed.getSizeInventory(); i++) if (feed.isValidSlot(i) && !plain(feed, i)) return false;
        for (int i = 0; i < outlet.getSizeInventory(); i++) if (!plain(outlet, i)) return false;
        return true;
    }

    private boolean canRelease() {
        ItemStack lock = outlet.getLockedItem();
        if (lock != null && (lock.hasTagCompound() || !lock.isItemEqual(frame))) return false;
        ItemStack pair = frame.copy();
        pair.stackSize = Math.toIntExact(PearlRecipes.KIT.braces);
        return outlet.storePartial(pair, true);
    }

    private boolean extractable(ItemStack stored) {
        return maker.getBaseMetaTileEntity()
            .canExtractItem(maker.getOutputSlot(), stored, EAST.ordinal());
    }

    private long room(int slot) {
        if (!feed.getBaseMetaTileEntity()
            .canInsertItem(slot, frame, WEST.ordinal())) return 0;
        // One ordinary slot must be able to hold both sets. Revalidate that exact side before and after the edit.
        int limit = feed.getStackSizeLimit(slot, frame);
        if (limit < 2 * PearlRecipes.KIT.braces) return 0;
        destination = slot;
        return limit;
    }

    private boolean connected() {
        if (!authorized() || owner.getHeldItem() != null
            || !console(2, RefitRecipes.CONCH)
            || device(-1, MTEBasicMachineWithRecipe.class) != maker
            || device(1, MTEHatchInputBus.class) != feed
            || device(3, MTEHatchOutputBus.class) != outlet
            || !layout()
            || !idle()
            || !dedicated()
            || !extractable(maker.getStackInSlot(maker.getOutputSlot()))
            || destination < 0
            || !feed.getBaseMetaTileEntity()
                .canInsertItem(destination, frame, WEST.ordinal())
            || !canRelease()
            || MinecraftServer.getServer()
                .getTickCounter() != tick
            || !window.available(tick, link)) return false;
        for (int i = 0; i < outlet.getSizeInventory(); i++) if (outlet.getStackInSlot(i) != null) return false;
        for (int i = 0; i < feed.getSizeInventory(); i++) {
            ItemStack item = feed.getStackInSlot(i);
            if (item != null && !feed.getBaseMetaTileEntity()
                .canExtractItem(i, item, WEST.ordinal())) return false;
        }
        return true;
    }
}
