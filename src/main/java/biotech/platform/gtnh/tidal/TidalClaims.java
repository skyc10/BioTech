package biotech.platform.gtnh.tidal;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.util.Constants.NBT;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.event.world.ChunkDataEvent;

import biotech.content.gtnh.tidal.TidalParts;
import biotech.core.structure.TidalShape.Cell;
import biotech.core.structure.TidalShape.Role;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/**
 * Save an endpoint's transfer sequence in the very same chunk record as its unmodified GT tile. A stale chunk,
 * a stale project ledger or a missing claim blocks further transfers. No charge is stored here or in item drops.
 */
public final class TidalClaims {

    private static final String KEY = "biotech:tidal_endpoints";
    private static final Map<Chunk, NBTBase> CLAIMS = new WeakHashMap<>();

    @SubscribeEvent
    public void load(ChunkDataEvent.Load event) {
        if (event.world.isRemote) return;
        NBTBase data = event.getData()
            .getTag(KEY);
        if (data != null) CLAIMS.put(event.getChunk(), data.copy());
    }

    @SubscribeEvent
    public void save(ChunkDataEvent.Save event) {
        if (event.world.isRemote) return;
        NBTBase data = CLAIMS.get(event.getChunk());
        if (data != null) event.getData()
            .setTag(KEY, data.copy());
    }

    @SubscribeEvent
    public void protect(BlockEvent.BreakEvent event) {
        if (event.world.isRemote
            || (event.block != GregTechAPI.sBlockMachines
                && (event.block != TidalParts.cell() || event.blockMetadata != TidalParts.CELL_META))
            || !event.world.blockExists(event.x, event.y, event.z)) return;
        NBTBase data = CLAIMS.get(TidalStructure.loaded(event.world, event.x, event.z));
        if (data instanceof NBTTagCompound && ((NBTTagCompound) data).hasKey(key(event.x, event.y, event.z))) {
            event.setCanceled(true);
            if (event.getPlayer() != null) event.getPlayer()
                .addChatMessage(new ChatComponentTranslation("biotech.tidal.locked"));
        }
    }

    private static String key(int x, int y, int z) {
        return x + "," + y + "," + z;
    }

    private static boolean endpoint(Role role) {
        return role == Role.INPUT || role == Role.OUTPUT;
    }

    private static String stamp(UUID network, Role role, long sequence) {
        return endpoint(role) ? network + "@" + sequence : network.toString();
    }

    static boolean matches(TidalStructure site, UUID network, long sequence) {
        return matches(site, site.shape.cells, network, sequence)
            && (site.branch == null || matchesBranch(site, network));
    }

    static boolean matchesBranch(TidalStructure site, UUID network) {
        return site.branch != null && matches(site, site.branch.branchCells, network, 0);
    }

    private static boolean matches(TidalStructure site, List<Cell> cells, UUID network, long sequence) {
        for (Cell cell : cells) {
            if (cell.role != Role.CELL && !endpoint(cell.role)) continue;
            int x = site.tile.xCoord + cell.dx, y = site.tile.yCoord + cell.dy, z = site.tile.zCoord + cell.dz;
            Chunk chunk = TidalStructure.loaded(site.world, x, z);
            if (chunk == null) return false;
            NBTBase raw = CLAIMS.get(chunk);
            if (!matches(raw, key(x, y, z), network, cell.role, sequence)) return false;
        }
        return true;
    }

    static boolean matches(NBTBase raw, String id, UUID network, Role role, long sequence) {
        if (raw == null) return network == null;
        if (!(raw instanceof NBTTagCompound)) return false;
        NBTTagCompound data = (NBTTagCompound) raw;
        if (!data.hasKey("version", NBT.TAG_INT) || data.getInteger("version") != 1) return false;
        return network == null ? !data.hasKey(id) : stamp(network, role, sequence).equals(data.getString(id));
    }

    /**
     * A destroyed backplane drops no identity. A replacement can request the original network only if all
     * physical claims agree. TidalGrid still verifies owner, dimension, orientation, location and receipt.
     */
    static TidalState recover(TidalStructure site, UUID team) {
        IGregTechTileEntity input = site.input.getBaseMetaTileEntity();
        int x = input.getXCoord(), y = input.getYCoord(), z = input.getZCoord();
        Chunk chunk = TidalStructure.loaded(site.world, x, z);
        if (chunk == null) return null;
        NBTBase data = CLAIMS.get(chunk);
        if (!(data instanceof NBTTagCompound)) return null;
        TidalState recovered = parse(((NBTTagCompound) data).getString(key(x, y, z)), team, site.shape.sections);
        if (recovered == null || !matches(site, recovered.network, recovered.sequence)) return null;
        return recovered;
    }

    static TidalState parse(String receipt, UUID team, int sections) {
        int split = receipt.indexOf('@');
        if (split <= 0 || team == null || sections < 0 || sections > 8) return null;
        TidalState result = new TidalState();
        try {
            result.team = team;
            result.sections = sections;
            result.network = UUID.fromString(receipt.substring(0, split));
            result.sequence = Long.parseLong(receipt.substring(split + 1));
            if (result.sequence < 0 || !receipt.equals(stamp(result.network, Role.INPUT, result.sequence))) return null;
            return result;
        } catch (IllegalArgumentException bad) {
            return null;
        }
    }

    /** Server thread only, directly after validating every positional claim. */
    static void update(TidalStructure site, UUID network, long sequence, boolean endpointsOnly) {
        update(site, site.shape.cells, network, sequence, endpointsOnly);
        if (!endpointsOnly && site.branch != null) update(site, site.branch.branchCells, network, 0, false);
    }

    private static void update(TidalStructure site, List<Cell> cells, UUID network, long sequence,
        boolean endpointsOnly) {
        for (Cell cell : cells) {
            if (!endpoint(cell.role) && (endpointsOnly || cell.role != Role.CELL)) continue;
            int x = site.tile.xCoord + cell.dx, y = site.tile.yCoord + cell.dy, z = site.tile.zCoord + cell.dz;
            Chunk chunk = TidalStructure.loaded(site.world, x, z);
            if (chunk == null) throw new IllegalStateException("Tidal endpoint unloaded");
            NBTTagCompound data = (NBTTagCompound) CLAIMS.computeIfAbsent(chunk, ignored -> {
                NBTTagCompound fresh = new NBTTagCompound();
                fresh.setInteger("version", 1);
                return fresh;
            });
            String id = key(x, y, z);
            if (network == null) data.removeTag(id);
            else data.setString(id, stamp(network, cell.role, sequence));
            chunk.setChunkModified();
        }
    }
}
