package biotech.platform.gtnh.lotus;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.util.Constants.NBT;
import net.minecraftforge.event.world.ChunkDataEvent;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.common.tileentities.machines.multi.MTEElectricBlastFurnace;
import gregtech.common.tileentities.machines.multi.MTEVacuumFreezer;

/**
 * Forge 1.7.10 has no persistent per-tile extension. Stamp the two controllers only in their saved chunk records.
 * A removed machine, a replaced base or a changed meta tile never inherits a coordinate's previous identity.
 */
public final class LotusIdentity {

    static final LotusIdentity INSTANCE = new LotusIdentity();
    private static final String KEY = "biotech:lotus_machine";
    private final Map<Chunk, Map<ChunkPosition, Stamp>> chunks = new WeakHashMap<>();

    private LotusIdentity() {}

    private static final class Stamp {

        final WeakReference<BaseMetaTileEntity> base;
        final WeakReference<IMetaTileEntity> machine;
        final NBTBase raw;
        final UUID id;

        Stamp(BaseMetaTileEntity tile, NBTBase data) {
            base = new WeakReference<>(tile);
            machine = new WeakReference<>(tile.getMetaTileEntity());
            raw = data;
            id = decode(data);
        }

        boolean matches(BaseMetaTileEntity tile) {
            return base.get() == tile && machine.get() != null && machine.get() == tile.getMetaTileEntity();
        }
    }

    private static NBTTagCompound encode(UUID id) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("version", 1);
        tag.setString("id", id.toString());
        return tag;
    }

    private static UUID decode(NBTBase value) {
        if (!(value instanceof NBTTagCompound)) return null;
        try {
            UUID id = UUID.fromString(((NBTTagCompound) value).getString("id"));
            return encode(id).equals(value) ? id : null;
        } catch (IllegalArgumentException bad) {
            return null;
        }
    }

    synchronized UUID id(Chunk chunk, BaseMetaTileEntity controller, boolean assign) {
        ChunkPosition pos = local(controller.xCoord, controller.yCoord, controller.zCoord);
        if (!chunk.isChunkLoaded || chunk.chunkTileEntityMap.get(pos) != controller || controller.isInvalid())
            return null;
        Map<ChunkPosition, Stamp> entries = chunks.get(chunk);
        Stamp stamp = entries == null ? null : entries.get(pos);
        if (stamp != null && stamp.matches(controller)) return stamp.id;
        if (!assign) return null;
        stamp = new Stamp(controller, encode(UUID.randomUUID()));
        chunks.computeIfAbsent(chunk, ignored -> new HashMap<>())
            .put(pos, stamp);
        chunk.setChunkModified();
        return stamp.id;
    }

    private static ChunkPosition local(int x, int y, int z) {
        return new ChunkPosition(x & 15, y, z & 15);
    }

    @SubscribeEvent
    public synchronized void load(ChunkDataEvent.Load event) {
        visit(event, true);
    }

    @SubscribeEvent
    public synchronized void save(ChunkDataEvent.Save event) {
        visit(event, false);
    }

    private void visit(ChunkDataEvent event, boolean loading) {
        Chunk chunk = event.getChunk();
        if (event.world.isRemote || !loading && !chunks.containsKey(chunk)) return;
        NBTTagList records = event.getData()
            .getCompoundTag("Level")
            .getTagList("TileEntities", NBT.TAG_COMPOUND);
        for (int i = 0; i < records.tagCount(); ++i) {
            NBTTagCompound tag = records.getCompoundTagAt(i);
            if (!tag.hasKey("mID", NBT.TAG_INT) || loading && !tag.hasKey(KEY) && !LotusCargo.tagged(tag)) continue;
            int x = tag.getInteger("x"), y = tag.getInteger("y"), z = tag.getInteger("z");
            ChunkPosition pos = local(x, y, z);
            TileEntity tile = chunk.chunkTileEntityMap.get(pos);
            if (!(tile instanceof BaseMetaTileEntity) || tile.xCoord != x || tile.yCoord != y || tile.zCoord != z)
                continue;
            BaseMetaTileEntity base = (BaseMetaTileEntity) tile;
            IMetaTileEntity machine = base.getMetaTileEntity();
            if (base.getMetaTileID() != tag.getInteger("mID") || machine == null) continue;
            if (machine.getClass() == MTEHatchOutputBus.class) {
                LotusCargo.visit(chunk, base, tag, loading);
                continue;
            }
            if (machine.getClass() != MTEElectricBlastFurnace.class && machine.getClass() != MTEVacuumFreezer.class)
                continue;
            Map<ChunkPosition, Stamp> entries = chunks.computeIfAbsent(chunk, ignored -> new HashMap<>());
            Stamp stamp = entries.get(pos);
            if (loading) {
                entries.put(
                    pos,
                    new Stamp(
                        base,
                        stamp == null ? tag.getTag(KEY)
                            .copy() : new NBTTagCompound()));
            } else if (stamp != null && stamp.matches(base)) tag.setTag(KEY, stamp.raw.copy());
        }
    }
}
