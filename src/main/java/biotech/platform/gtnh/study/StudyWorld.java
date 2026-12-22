package biotech.platform.gtnh.study;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BiPredicate;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.util.ForgeDirection;

import biotech.content.plan.StudyPlan.Part;
import biotech.content.plan.StudyRequest;
import biotech.content.plan.StudyRequest.Mode;
import biotech.core.structure.FlytrapShape.Role;
import biotech.core.structure.StudyShape;
import biotech.core.structure.StudyShape.Placement;
import biotech.core.structure.StudyShape.Report;
import biotech.core.structure.StudyShape.Status;
import biotech.core.structure.TidalShape;
import biotech.integrations.serverutilities.StudyClaims;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.machine.FlytrapStructure;
import biotech.platform.gtnh.tidal.TidalStructure;
import biotech.platform.gtnh.tidal.TidalTile;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/** A single synchronous read. Neither the chunk provider nor an inventory is asked to create or load anything. */
final class StudyWorld {

    private final EntityPlayerMP player;
    private final WorldServer world;
    private final StudyRequest request;
    private final ForgeDirection front;
    private final BiPredicate<Integer, Integer> visible;
    private final Map<Long, Boolean> access = new HashMap<>();

    StudyWorld(EntityPlayerMP player, StudyRequest request, BiPredicate<Integer, Integer> visible) {
        this.player = player;
        this.world = (WorldServer) player.worldObj;
        this.request = request;
        this.front = ForgeDirection.valueOf(request.placement.facing.name());
        this.visible = visible;
    }

    Report inspect() {
        Placement place = request.placement;
        if (!place.fits(30000000, Math.min(256, world.getActualHeight()))) {
            throw new IllegalArgumentException("Outside world limits");
        }
        // Never consult hatches without an accessible live machine, even when comparing a different layer.
        if (request.mode == Mode.MACHINE && !controller()) throw new SecurityException("Controller");
        return place.inspect(request.layer, request.page, player.posX, player.posY, player.posZ, this::check);
    }

    private boolean controller() {
        int x = request.controlX, y = request.controlY, z = request.controlZ;
        if (!(player.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) <= 64)) return false;
        Chunk chunk = permitted(x, y, z);
        if (chunk == null) return false;
        if (request.tidal != null) {
            if (!tidalBlock(chunk, x, y, z, TidalShape.Role.BACKPLANE)) return false;
            TileEntity backplane = existingTile(chunk, x, y, z);
            return backplane instanceof TidalTile && ((TidalTile) backplane).canInspect(player, request.tidal.sections);
        }
        if (!matches(chunk, x, y, z, "biotech:platinum_flytrap", front.ordinal())) return false;
        TileEntity tile = existingTile(chunk, x, y, z);
        return tile instanceof FlytrapTile && ((FlytrapTile) tile).canInspect(player, front);
    }

    private Chunk permitted(int x, int y, int z) {
        if (!(player.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) <= StudyShape.RADIUS * StudyShape.RADIUS)
            || !world.blockExists(x, y, z)) return null;
        int cx = x >> 4, cz = z >> 4;
        long key = ChunkCoordIntPair.chunkXZ2Int(cx, cz);
        if (!access.computeIfAbsent(
            key,
            k -> visible.test(cx, cz) && StudyClaims.allowed(player.getUniqueID(), world.provider.dimensionId, cx, cz)))
            return null;
        if (!player.canPlayerEdit(x, y, z, 1, null) || !world.canMineBlock(player, x, y, z)) return null;
        Chunk chunk = (Chunk) world.theChunkProviderServer.loadedChunkHashMap.getValueByKey(key);
        return chunk != null && chunk.isChunkLoaded
            && chunk.worldObj == world
            && chunk.xPosition == cx
            && chunk.zPosition == cz ? chunk : null;
    }

    private TileEntity existingTile(Chunk chunk, int x, int y, int z) {
        // World.getTileEntity can instantiate a missing tile in 1.7.10.
        TileEntity tile = chunk.chunkTileEntityMap.get(new ChunkPosition(x & 15, y, z & 15));
        return tile != null && !tile.isInvalid()
            && tile.getWorldObj() == world
            && tile.xCoord == x
            && tile.yCoord == y
            && tile.zCoord == z ? tile : null;
    }

    private static boolean matches(Chunk chunk, int x, int y, int z, String name, int meta) {
        Block block = chunk.getBlock(x & 15, y, z & 15);
        return name.equals(Block.blockRegistry.getNameForObject(block))
            && chunk.getBlockMetadata(x & 15, y, z & 15) == meta;
    }

    private Status check(int x, int y, int z, int slot) {
        Chunk chunk = permitted(x, y, z);
        if (chunk == null) return Status.UNREAD;
        if (request.tidal != null) {
            TidalShape.Role role = request.tidal.role(slot);
            if (role != TidalShape.Role.INPUT && role != TidalShape.Role.OUTPUT) {
                return result(tidalBlock(chunk, x, y, z, role));
            }
            TileEntity tile = existingTile(chunk, x, y, z);
            if (foreign(tile)) return Status.UNREAD;
            return result(TidalStructure.matchesHatch(tile, role == TidalShape.Role.INPUT, front));
        }
        if (slot == 0) return result(world.isAirBlock(x, y, z));
        Part part = request.plan.part(slot);
        if (request.mode == Mode.ORIGINAL) return result(matches(chunk, x, y, z, part.original, part.originalMeta));
        if (request.mode == Mode.APPEARANCE) {
            return result(matches(chunk, x, y, z, part.appearance, part.appearanceMeta));
        }
        Role role = part.machine;
        switch (role) {
            case CONTROLLER:
                return Status.MATCH; // Already gated by controller().
            case FRAME:
                return result(matches(chunk, x, y, z, "biotech:flytrap_frame", 0));
            case GLASS:
                return result(matches(chunk, x, y, z, "biotech:flytrap_glass", 0));
            case STEM:
                return result(matches(chunk, x, y, z, "biotech:flytrap_stem", 0));
            default:
                TileEntity tile = existingTile(chunk, x, y, z);
                // GT playerOwnsThis can write ownership on first access. Only inspect the placing player's hatches.
                if (foreign(tile)) return Status.UNREAD;
                return result(FlytrapStructure.matchesHatch(tile, role));
        }
    }

    private boolean foreign(TileEntity tile) {
        return tile instanceof IGregTechTileEntity && !player.getUniqueID()
            .equals(((IGregTechTileEntity) tile).getOwnerUuid());
    }

    private boolean tidalBlock(Chunk chunk, int x, int y, int z, TidalShape.Role role) {
        return TidalStructure
            .matchesBlock(role, chunk.getBlock(x & 15, y, z & 15), chunk.getBlockMetadata(x & 15, y, z & 15), front);
    }

    private static Status result(boolean match) {
        return match ? Status.MATCH : Status.MISMATCH;
    }
}
