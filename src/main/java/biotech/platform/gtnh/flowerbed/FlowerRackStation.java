package biotech.platform.gtnh.flowerbed;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.network.NetHandlerPlayServer;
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

import biotech.content.gtnh.flowerbed.FlowerRackParts;
import biotech.core.industry.flowerbed.FlowerRackShape;
import biotech.core.industry.flowerbed.FlowerRackShape.Cell;
import biotech.core.industry.flowerbed.FlowerRackShape.Guard;
import biotech.core.industry.flowerbed.FlowerRackShape.Part;
import biotech.core.industry.flowerbed.FlowerSplit;
import biotech.platform.gtnh.BioTech;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.construction.SitePorts;
import biotech.platform.gtnh.flowerbed.FlowerRackTransfer.Port;
import biotech.platform.gtnh.machine.HatchAccess;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;

/** One attended handoff. No controller inventory, remote machine access, provenance inference or campaign credit. */
public final class FlowerRackStation {

    private static boolean busy;
    private final WorldServer world;
    private final EntityPlayerMP actor;
    private final NetHandlerPlayServer connection;
    private final UUID team;
    private final FlytrapLedger ledger;
    private final Chunk chunk;
    private final long tick;
    private final int x, y, z, slot;
    private final ItemStack hand, original;
    private final Map<Part, MTEHatch> ports = new EnumMap<>(Part.class);
    private final Map<Part, BaseMetaTileEntity> tiles = new EnumMap<>(Part.class);
    private ItemStack salt;
    private int wx, wy, wz;

    private FlowerRackStation(WorldServer world, int x, int y, int z, EntityPlayerMP actor, UUID team,
        FlytrapLedger ledger) {
        this.world = world;
        this.actor = actor;
        this.team = team;
        this.ledger = ledger;
        this.x = x;
        this.y = y;
        this.z = z;
        connection = actor.playerNetServerHandler;
        chunk = loaded();
        tick = world.getTotalWorldTime();
        slot = actor.inventory.currentItem;
        hand = actor.getHeldItem();
        original = ItemStack.copyItemStack(hand);
    }

    public static boolean activate(String name, World world, int x, int y, int z, EntityPlayer actor, UUID team,
        FlytrapLedger ledger) {
        if (!FlowerRackParts.KEY.equals(name)) return false;
        if (busy || !InteractionAccess.online(world, actor)) return true;
        busy = true;
        try {
            new FlowerRackStation((WorldServer) world, x, y, z, (EntityPlayerMP) actor, team, ledger).use();
        } catch (RuntimeException | LinkageError failure) {
            LogManager.getLogger(BioTech.ID)
                .error("Check all four flower rack buses at {},{},{}", x, y, z, failure);
            actor.addChatMessage(message("review"));
        } finally {
            busy = false;
        }
        return true;
    }

    private static ChatComponentTranslation message(String key, Object... args) {
        return new ChatComponentTranslation("biotech.flower_rack." + key, args);
    }

    private void use() {
        if (!FlowerRackShape.fits(x, y, z, Math.min(256, world.getActualHeight()))) {
            actor.addChatMessage(message("chunk"));
            return;
        }
        if (!allowed()) {
            actor.addChatMessage(message("denied"));
            return;
        }
        if (hand != null && (hand.getItem() != Items.paper || hand.getItemDamage() != 0
            || hand.hasTagCompound()
            || hand.stackSize < 1
            || hand.stackSize > hand.getMaxStackSize())) {
            actor.addChatMessage(new ChatComponentTranslation("biotech.project.flower_rack.hint"));
            return;
        }
        salt = FlowerRackParts.salt();
        if (salt == null) {
            actor.addChatMessage(message("recipe"));
            return;
        }
        String error = inspect(true);
        if (error != null) {
            actor.addChatMessage(message("fault", wx, wy, wz, message(error)));
            return;
        }
        FlowerRackTransfer plan = new FlowerRackTransfer(
            salt,
            port(Part.LEFT),
            port(Part.RIGHT),
            port(Part.SAMPLE),
            port(Part.RECOVERY));
        error = plan.prepare();
        if (error != null) {
            actor.addChatMessage(message(error));
            return;
        }
        FlowerSplit lot = plan.split;
        if (!room(Part.SAMPLE, lot.samples)) error = "samples";
        else if (!room(Part.RECOVERY, lot.recovery)) error = "recovery";
        else if (hand == null ? !connected() : !plan.commit(this::connected)) error = "changed";
        if (error != null) actor.addChatMessage(message(error));
        else actor
            .addChatMessage(message(hand == null ? "preview" : "sent", lot.left, lot.right, lot.samples, lot.recovery));
    }

    private Chunk loaded() {
        long key = ChunkCoordIntPair.chunkXZ2Int(x >> 4, z >> 4);
        return (Chunk) world.theChunkProviderServer.loadedChunkHashMap.getValueByKey(key);
    }

    private boolean allowed() {
        if (chunk == null || loaded() != chunk
            || chunk.worldObj != world
            || !chunk.isChunkLoaded
            || world.getTotalWorldTime() != tick
            || !InteractionAccess.online(world, actor)
            || actor.playerNetServerHandler != connection
            || connection.netManager == null
            || !connection.netManager.isChannelOpen()
            || actor.isSneaking()
            || actor.theItemInWorldManager.getGameType() != GameType.SURVIVAL
            || actor.capabilities.isCreativeMode
            || actor.openContainer != actor.inventoryContainer
            || actor.inventory.getItemStack() != null
            || slot < 0
            || slot >= 9
            || actor.inventory.currentItem != slot
            || actor.getHeldItem() != hand
            || !ItemStack.areItemStacksEqual(original, hand)
            || team == null
            || !team.equals(FlytrapTile.teamOf(actor))
            || ledger == null
            || !ledger.available()
            || ledger != FlytrapLedger.get(world)
            || !team.equals(ledger.resolve(team))) return false;
        double reach = Math.min(8, actor.theItemInWorldManager.getBlockReachDistance());
        return reach > 0 && actor.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) <= reach * reach
            && InteractionAccess.editable(world, actor, x, y, z);
    }

    private boolean accessible(int dx, int dy, int dz) {
        wx = x + dx;
        wy = y + dy;
        wz = z + dz;
        return loaded() == chunk && chunk.isChunkLoaded
            && chunk.xPosition == (wx >> 4)
            && chunk.zPosition == (wz >> 4)
            && InteractionAccess.editable(world, actor, wx, wy, wz);
    }

    private TileEntity tile() {
        return chunk.chunkTileEntityMap.get(new ChunkPosition(wx & 15, wy, wz & 15));
    }

    private Block block() {
        return chunk.getBlock(wx & 15, wy, wz & 15);
    }

    private int meta() {
        return chunk.getBlockMetadata(wx & 15, wy, wz & 15);
    }

    private String inspect(boolean initial) {
        Block controller = GameRegistry.findBlock(BioTech.ID, "platinum_flytrap");
        wx = x;
        wy = y;
        wz = z;
        if (controller == null) return "recipe";
        for (Guard guard : FlowerRackShape.CONTROLLERS) {
            if (!accessible(guard.x, 0, guard.z)) return "denied";
            if (block() == controller || tile() instanceof FlytrapTile) return "shared";
        }
        for (Cell cell : FlowerRackShape.CELLS) {
            if (!accessible(cell.x, cell.y, cell.z) || SitePorts.locked(world, wx, wy, wz)) return "denied";
            switch (cell.part) {
                case LEFT:
                case RIGHT:
                    if (!bus(cell.part, MTEHatchInputBus.class, ForgeDirection.NORTH, initial)) return "ports";
                    break;
                case SAMPLE:
                case RECOVERY:
                    ForgeDirection face = cell.part == Part.SAMPLE ? ForgeDirection.WEST : ForgeDirection.EAST;
                    if (!bus(cell.part, MTEHatchOutputBus.class, face, initial)) return "ports";
                    break;
                case AIR:
                    if (block() != Blocks.air || tile() != null) return "air";
                    break;
                default:
                    ItemStack expected = Works.stack(BioTech.ID + ":" + FlowerRackParts.material(cell.part));
                    if (expected == null || block() != Block.getBlockFromItem(expected.getItem())
                        || meta() != expected.getItemDamage()
                        || tile() != null) return "shape";
            }
        }
        return null;
    }

    private boolean bus(Part part, Class<? extends MTEHatch> type, ForgeDirection face, boolean initial) {
        TileEntity candidate = tile();
        if (block() != GregTechAPI.sBlockMachines || !(candidate instanceof BaseMetaTileEntity)) return false;
        BaseMetaTileEntity base = (BaseMetaTileEntity) candidate;
        if (base.isInvalid() || base.getWorldObj() != world
            || base.xCoord != wx
            || base.yCoord != wy
            || base.zCoord != wz
            || base.getTimer() <= 1
            || !HatchAccess.available(base)
            || base.privateAccess()
            || !actor.getUniqueID()
                .equals(base.getOwnerUuid())
            || base.getFrontFacing() != face
            || !(actor.getDistanceSq(wx + 0.5, wy + 0.5, wz + 0.5) <= 64)
            || base.getMetaTileEntity() == null
            || base.getMetaTileEntity()
                .getClass() != type)
            return false;
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) if (base.hasCoverAtSide(side)) return false;
        MTEHatch port = (MTEHatch) base.getMetaTileEntity();
        if (!port.isValid() || port.getBaseMetaTileEntity() != base
            || port.getTileEntityBaseType() != meta()
            || !port.isAccessAllowed(actor)
            || port.getMachineCraftingIcon() != null) return false;
        if (port instanceof MTEHatchInputBus) {
            MTEHatchInputBus input = (MTEHatchInputBus) port;
            if (input.mRecipeMap != null || input.getStackInSlot(input.getCircuitSlot()) != null) return false;
        } else {
            ItemStack lock = ((MTEHatchOutputBus) port).getLockedItem();
            if (lock != null && !ItemStack.areItemStacksEqual(salt, lock)) return false;
        }
        if (!initial) return ports.get(part) == port && tiles.get(part) == base;
        if (ports.containsValue(port) || tiles.containsValue(base)) return false;
        ports.put(part, port);
        tiles.put(part, base);
        return true;
    }

    private Port port(Part part) {
        MTEHatch bus = ports.get(part);
        IGregTechTileEntity base = tiles.get(part);
        int face = base.getFrontFacing()
            .ordinal();
        int[] exposed = base.getAccessibleSlotsFromSide(face);
        return new Port(bus, slot -> {
            if (!bus.isValidSlot(slot)) return 0;
            ItemStack live = bus.getStackInSlot(slot);
            // GT checks the requested item even for an empty output slot. Test ejection before any debit.
            if (!base.canExtractItem(slot, live == null ? salt : live, face)) return 0;
            for (int visible : exposed) {
                if (visible == slot) return Math.min(
                    salt.getMaxStackSize(),
                    Math.min(bus.getInventoryStackLimit(), bus.getStackSizeLimit(slot, salt)));
            }
            return 0;
        });
    }

    private boolean room(Part part, int amount) {
        if (amount == 0) return true;
        ItemStack probe = salt.copy();
        probe.stackSize = amount;
        return ((MTEHatchOutputBus) ports.get(part)).storePartial(probe, true);
    }

    private boolean connected() {
        if (!allowed() || inspect(false) != null || !ItemStack.areItemStacksEqual(salt, FlowerRackParts.salt()))
            return false;
        for (Part part : ports.keySet()) if (!port(part).accepts(salt)) return false;
        return allowed();
    }
}
