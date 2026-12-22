package biotech.platform.gtnh.construction;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.common.util.Constants.NBT;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.event.world.ChunkDataEvent;
import net.minecraftforge.event.world.ExplosionEvent;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;

/**
 * Forge 1.7.10 has no TileEntity.getTileData. Load after GT has constructed its tiles, save into the exact
 * tile records serialized by GT before the chunk goes to disk. Never attach a claim to a dropped item.
 */
public final class SiteClaims {

    private static final String KEY = "biotech:construction";
    private static final Map<Chunk, Map<ChunkPosition, Entry>> CLAIMS = new WeakHashMap<>();

    private static final class Entry {

        final WeakReference<BaseMetaTileEntity> base;
        final WeakReference<IMetaTileEntity> machine;
        final NBTBase data;

        Entry(BaseMetaTileEntity tile, NBTBase data) {
            base = new WeakReference<>(tile);
            machine = new WeakReference<>(tile.getMetaTileEntity());
            this.data = data;
        }

        boolean matches(TileEntity tile) {
            return tile != null && base.get() == tile
                && machine.get() != null
                && machine.get() == ((BaseMetaTileEntity) tile).getMetaTileEntity();
        }
    }

    /** Do not use provideChunk or World.getTileEntity. Both can create objects during a preview. */
    static Chunk loaded(World world, int x, int z) {
        if (!(world instanceof WorldServer) || world.isRemote) return null;
        long key = ChunkCoordIntPair.chunkXZ2Int(x >> 4, z >> 4);
        Chunk chunk = (Chunk) ((WorldServer) world).theChunkProviderServer.loadedChunkHashMap.getValueByKey(key);
        return chunk != null && chunk.isChunkLoaded
            && chunk.worldObj == world
            && chunk.xPosition == (x >> 4)
            && chunk.zPosition == (z >> 4) ? chunk : null;
    }

    private static ChunkPosition local(int x, int y, int z) {
        return new ChunkPosition(x & 15, y, z & 15);
    }

    static TileEntity tile(Chunk chunk, int x, int y, int z) {
        if (chunk == null || y < 0 || y >= 256 || chunk.xPosition != (x >> 4) || chunk.zPosition != (z >> 4))
            return null;
        TileEntity tile = chunk.chunkTileEntityMap.get(local(x, y, z));
        return tile != null && tile.xCoord == x
            && tile.yCoord == y
            && tile.zCoord == z
            && tile.getWorldObj() == chunk.worldObj ? tile : null;
    }

    private static Entry at(Chunk chunk, int x, int y, int z) {
        if (chunk == null) return null;
        Map<ChunkPosition, Entry> entries = CLAIMS.get(chunk);
        return entries == null ? null : entries.get(local(x, y, z));
    }

    static NBTBase read(Chunk chunk, BaseMetaTileEntity tile) {
        Entry entry = at(chunk, tile.xCoord, tile.yCoord, tile.zCoord);
        if (entry == null) return null;
        // A replacement in an already loaded chunk cannot inherit the original machine's receipt.
        return entry.matches(tile) ? entry.data : new NBTTagCompound();
    }

    static void update(Chunk chunk, BaseMetaTileEntity bus, BaseMetaTileEntity energy, NBTBase data) {
        Map<ChunkPosition, Entry> entries = CLAIMS.computeIfAbsent(chunk, ignored -> new HashMap<>());
        for (BaseMetaTileEntity tile : new BaseMetaTileEntity[] { bus, energy }) {
            ChunkPosition key = local(tile.xCoord, tile.yCoord, tile.zCoord);
            if (data == null) entries.remove(key);
            else entries.put(key, new Entry(tile, data));
        }
        if (entries.isEmpty()) CLAIMS.remove(chunk);
        chunk.setChunkModified();
    }

    private static BaseMetaTileEntity machine(Chunk chunk, NBTTagCompound record) {
        if (!record.hasKey("x", NBT.TAG_INT) || !record.hasKey("y", NBT.TAG_INT)
            || !record.hasKey("z", NBT.TAG_INT)
            || !record.hasKey("mID", NBT.TAG_INT)) return null;
        TileEntity tile = tile(chunk, record.getInteger("x"), record.getInteger("y"), record.getInteger("z"));
        if (!(tile instanceof BaseMetaTileEntity)) return null;
        BaseMetaTileEntity machine = (BaseMetaTileEntity) tile;
        return machine.getMetaTileID() == record.getInteger("mID") ? machine : null;
    }

    @SubscribeEvent
    public void load(ChunkDataEvent.Load event) {
        if (event.world.isRemote) return;
        Chunk chunk = event.getChunk();
        NBTTagList tiles = event.getData()
            .getCompoundTag("Level")
            .getTagList("TileEntities", NBT.TAG_COMPOUND);
        for (int i = 0; i < tiles.tagCount(); i++) {
            NBTTagCompound record = tiles.getCompoundTagAt(i);
            if (!record.hasKey(KEY)) continue;
            BaseMetaTileEntity tile = machine(chunk, record);
            if (tile == null) continue;
            Map<ChunkPosition, Entry> entries = CLAIMS.computeIfAbsent(chunk, ignored -> new HashMap<>());
            ChunkPosition key = local(tile.xCoord, tile.yCoord, tile.zCoord);
            NBTBase raw = entries.containsKey(key) ? new NBTTagCompound()
                : record.getTag(KEY)
                    .copy();
            entries.put(key, new Entry(tile, raw));
        }
    }

    @SubscribeEvent
    public void save(ChunkDataEvent.Save event) {
        Chunk chunk = event.getChunk();
        if (event.world.isRemote || !CLAIMS.containsKey(chunk)) return;
        NBTTagList tiles = event.getData()
            .getCompoundTag("Level")
            .getTagList("TileEntities", NBT.TAG_COMPOUND);
        for (int i = 0; i < tiles.tagCount(); i++) {
            NBTTagCompound record = tiles.getCompoundTagAt(i);
            BaseMetaTileEntity tile = machine(chunk, record);
            if (tile == null) continue;
            Entry entry = at(chunk, tile.xCoord, tile.yCoord, tile.zCoord);
            if (entry != null && entry.matches(tile)) record.setTag(KEY, entry.data.copy());
        }
    }

    /** A torn save can retain a GT receipt after the terminal's own record was lost. Never infer a refund. */
    static boolean references(SiteTile terminal) {
        World world = terminal.getWorldObj();
        if (world == null || world.isRemote || CLAIMS.isEmpty()) return false;
        int x = terminal.xCoord, y = terminal.yCoord, z = terminal.zCoord;
        Map<ChunkPosition, Entry> entries = CLAIMS.get(loaded(world, x, z));
        if (entries == null) return false;
        for (Entry entry : entries.values()) {
            if (!(entry.data instanceof NBTTagCompound)) continue;
            NBTTagCompound site = ((NBTTagCompound) entry.data).getCompoundTag("site");
            if (site.hasKey("x", NBT.TAG_INT) && site.hasKey("y", NBT.TAG_INT)
                && site.hasKey("z", NBT.TAG_INT)
                && site.getInteger("x") == x
                && site.getInteger("y") == y
                && site.getInteger("z") == z
                && world.provider.dimensionId == site.getInteger("dimension")) return true;
        }
        return false;
    }

    private static boolean held(Chunk chunk, int x, int y, int z, int dx, int dz) {
        TileEntity candidate = tile(chunk, x + dx, y, z + dz);
        return candidate instanceof SiteTile && !candidate.isInvalid() && ((SiteTile) candidate).holdsPort(x, y, z);
    }

    static boolean locked(World world, int x, int y, int z) {
        if (world == null || world.isRemote) return false;
        Chunk chunk = loaded(world, x, z);
        // A missing receipt is not evidence that the neighbour relinquished custody. Preserve the gap for review.
        return chunk != null && (at(chunk, x, y, z) != null || held(chunk, x, y, z, 1, 0)
            || held(chunk, x, y, z, -1, 0)
            || held(chunk, x, y, z, 0, 1)
            || held(chunk, x, y, z, 0, -1));
    }

    @SubscribeEvent
    public void breaking(BlockEvent.BreakEvent event) {
        if (event.block == GregTechAPI.sBlockMachines && locked(event.world, event.x, event.y, event.z))
            event.setCanceled(true);
    }

    @SubscribeEvent
    public void replacing(BlockEvent.PlaceEvent event) {
        if (event.world.isRemote) return;
        // Forge posts PlaceEvent after replacement. Check the original GT block and its existing positional lock.
        if (event instanceof BlockEvent.MultiPlaceEvent) {
            for (BlockSnapshot snapshot : ((BlockEvent.MultiPlaceEvent) event).getReplacedBlockSnapshots()) {
                if (protectedSlot(snapshot)) {
                    event.setCanceled(true);
                    return;
                }
            }
        } else if (protectedSlot(event.blockSnapshot)) event.setCanceled(true);
    }

    private static boolean protectedSlot(BlockSnapshot block) {
        return block.replacedBlock instanceof SiteBlock
            || block.replacedBlock == GregTechAPI.sBlockMachines && locked(block.world, block.x, block.y, block.z);
    }

    @SubscribeEvent
    public void detonate(ExplosionEvent.Detonate event) {
        if (event.world.isRemote) return;
        event.getAffectedBlocks()
            .removeIf(p -> {
                int x = p.chunkPosX, y = p.chunkPosY, z = p.chunkPosZ;
                TileEntity target = tile(loaded(event.world, x, z), x, y, z);
                return target instanceof SiteTile && ((SiteTile) target).protectedOrder()
                    || locked(event.world, x, y, z);
            });
    }
}
