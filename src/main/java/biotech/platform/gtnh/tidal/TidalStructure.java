package biotech.platform.gtnh.tidal;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtnewhorizon.gtnhlib.teams.Team;
import com.gtnewhorizon.gtnhlib.teams.TeamManager;

import biotech.content.gtnh.tidal.TidalParts;
import biotech.core.structure.FlytrapShape.Facing;
import biotech.core.structure.TidalShape;
import biotech.core.structure.TidalShape.Cell;
import biotech.core.structure.TidalShape.Role;
import biotech.integrations.serverutilities.StudyClaims;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.machine.HatchAccess;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchDynamo;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;

/** Server-thread inspection. No world reference, orientation or hatch identity survives a new check. */
public final class TidalStructure {

    private static final ItemStack FRAME = Works.stack("biotech:frame_tidal");
    private static final ItemStack GLASS = Works.stack("biotech:glass_tidal");
    final TidalShape shape;
    final World world;
    final TidalTile tile;
    TidalShape branch;
    Cell problem;
    private final ForgeDirection front;
    private final UUID team, operator;
    private final Set<Long> permitted = new HashSet<>();
    private Chunk lastChunk;
    MTEHatch input, output;
    String issue = "structure";

    TidalStructure(TidalTile tile, UUID team, int sections, UUID operator) {
        this.tile = tile;
        this.team = team;
        this.operator = operator;
        world = tile.getWorldObj();
        front = ForgeDirection.getOrientation(world.getBlockMetadata(tile.xCoord, tile.yCoord, tile.zCoord));
        if (front == ForgeDirection.UNKNOWN || front.offsetY != 0) throw new IllegalStateException("Invalid front");
        shape = TidalShape.of(Facing.valueOf(front.name()), sections < 0 ? discover(false) : sections);
        problem = shape.firstMismatch(this::matches);
    }

    /** Only explicit selection, initial registration, recovery and release require the second wired path. */
    boolean inspectBranch(int sections) {
        if (shape.backup() || problem != null) return false;
        branch = TidalShape.of(shape.facing, sections == 0 ? discover(true) : sections);
        for (Cell cell : branch.branchCells) {
            if (!matches(cell)) {
                problem = cell;
                return false;
            }
        }
        return true;
    }

    /** No chunk requests or tile creation. A detached chunk cannot authorize either reads or claim writes. */
    static Chunk loaded(World world, int x, int z) {
        if (!(world instanceof WorldServer) || world.isRemote) return null;
        long key = ChunkCoordIntPair.chunkXZ2Int(x >> 4, z >> 4);
        Chunk chunk = (Chunk) ((WorldServer) world).theChunkProviderServer.loadedChunkHashMap.getValueByKey(key);
        return chunk != null && chunk.isChunkLoaded
            && chunk.worldObj == world
            && chunk.xPosition == (x >> 4)
            && chunk.zPosition == (z >> 4) ? chunk : null;
    }

    private Chunk visible(int x, int y, int z) {
        if (y < 0 || y >= 256) {
            issue = "unloaded";
            return null;
        }
        // Most shapes live in one chunk. Retain the reference for this single inspection only.
        if (lastChunk != null && lastChunk.isChunkLoaded
            && lastChunk.xPosition == (x >> 4)
            && lastChunk.zPosition == (z >> 4)) return lastChunk;
        long key = ChunkCoordIntPair.chunkXZ2Int(x >> 4, z >> 4);
        if (!permitted.contains(key)) {
            if (!StudyClaims.allowed(operator, world.provider.dimensionId, x >> 4, z >> 4)) {
                issue = "denied";
                return null;
            }
            permitted.add(key);
        }
        lastChunk = loaded(world, x, z);
        if (lastChunk == null) issue = "unloaded";
        return lastChunk;
    }

    private static TileEntity at(Chunk chunk, int x, int y, int z) {
        TileEntity tile = chunk.chunkTileEntityMap.get(new ChunkPosition(x & 15, y, z & 15));
        return tile != null && tile.xCoord == x && tile.yCoord == y && tile.zCoord == z ? tile : null;
    }

    /** Determine which complete form to test. No capacity is inferred from this probe. */
    private int discover(boolean extension) {
        int offset = extension ? TidalShape.BRANCH_OFFSET : 0;
        int x = tile.xCoord - 2 * front.offsetX + offset * front.offsetZ;
        int z = tile.zCoord - 2 * front.offsetZ - offset * front.offsetX;
        if (!extension) {
            Chunk probe = visible(x, tile.yCoord - 1, z);
            if (probe != null && at(probe, x, tile.yCoord - 1, z) instanceof IGregTechTileEntity) return 0;
        }
        x -= front.offsetX;
        z -= front.offsetZ;
        for (int sections = 1; sections < 8; ++sections) {
            int y = tile.yCoord + 4 * sections - 1;
            Chunk chunk = visible(x, y, z);
            if (chunk == null || chunk.getBlock(x & 15, y, z & 15) != Blocks.air) return sections;
        }
        return 8;
    }

    private boolean matches(Cell cell) {
        int x = tile.xCoord + cell.dx, y = tile.yCoord + cell.dy, z = tile.zCoord + cell.dz;
        Chunk chunk = visible(x, y, z);
        if (chunk == null) return false;
        if (cell.role == Role.INPUT || cell.role == Role.OUTPUT)
            return hatch(at(chunk, x, y, z), cell.role == Role.INPUT);
        Block block = chunk.getBlock(x & 15, y, z & 15);
        int meta = chunk.getBlockMetadata(x & 15, y, z & 15);
        return matchesBlock(cell.role, block, meta, front)
            && (cell.role != Role.BACKPLANE || at(chunk, x, y, z) == tile);
    }

    /** Shared material checks for the production scan and the permission-filtered single-layer study. */
    public static boolean matchesBlock(Role role, Block block, int meta, ForgeDirection front) {
        switch (role) {
            case AIR:
                return block == Blocks.air;
            case BACKPLANE:
                return block == TidalModule.backplane && meta == front.ordinal();
            case FRAME:
                return match(block, meta, FRAME);
            case GLASS:
                return match(block, meta, GLASS);
            case RELAY:
                return block == TidalModule.relay && meta == 0;
            case BUS:
                return block == TidalModule.bus && meta == 0;
            case CELL:
                return block == TidalParts.cell() && meta == TidalParts.CELL_META;
            default:
                return false;
        }
    }

    private static boolean match(Block block, int meta, ItemStack expected) {
        return expected != null && block == Block.getBlockFromItem(expected.getItem())
            && meta == expected.getItemDamage();
    }

    /** Inspect an existing, authorized hatch only. No inventory or stored power is queried. */
    public static boolean matchesHatch(TileEntity target, boolean inlet, ForgeDirection front) {
        if (!(target instanceof IGregTechTileEntity) || target.isInvalid()) return false;
        IGregTechTileEntity host = (IGregTechTileEntity) target;
        if (!HatchAccess.available(host)) return false;
        IMetaTileEntity meta = host.getMetaTileEntity();
        if (meta == null || meta.getBaseMetaTileEntity() != host
            || meta.getClass() != (inlet ? MTEHatchEnergy.class : MTEHatchDynamo.class)
            || !((MTEHatch) meta).isValid()) return false;
        if (inlet) return host.getFrontFacing() == ForgeDirection.DOWN && host.getInputVoltage() == TidalParts.VOLTAGE
            && host.getInputAmperage() > 0;
        return host.getFrontFacing() == front.getOpposite() && host.getOutputVoltage() == TidalParts.VOLTAGE
            && host.getOutputAmperage() > 0;
    }

    static boolean member(UUID team, UUID player) {
        Team owner = player == null ? null : TeamManager.getTeamByPlayer(player);
        return owner != null && team.equals(owner.getTeamId())
            && (owner.isMember(player) || owner.isOfficer(player) || owner.isOwner(player));
    }

    private boolean hatch(TileEntity target, boolean inlet) {
        if (target == null || target.getWorldObj() != world || !matchesHatch(target, inlet, front)) return false;
        IGregTechTileEntity host = (IGregTechTileEntity) target;
        if (!member(team, host.getOwnerUuid())) {
            issue = "owner";
            return false;
        }
        if (inlet) input = (MTEHatch) host.getMetaTileEntity();
        else output = (MTEHatch) host.getMetaTileEntity();
        return true;
    }

    String location() {
        if (problem == null) return "";
        return problem.role.symbol + " @ "
            + (tile.xCoord + problem.dx)
            + ","
            + (tile.yCoord + problem.dy)
            + ","
            + (tile.zCoord + problem.dz);
    }
}
