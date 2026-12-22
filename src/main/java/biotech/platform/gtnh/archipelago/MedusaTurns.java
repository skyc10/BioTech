package biotech.platform.gtnh.archipelago;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.util.Constants.NBT;
import net.minecraftforge.event.world.ChunkDataEvent;

import biotech.core.industry.archipelago.MedusaPool;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;

/** Save the turn alongside the receiving bus in its own chunk. There is no second copy of the inventory. */
public final class MedusaTurns {

    static final MedusaTurns INSTANCE = new MedusaTurns();
    private static final String KEY = "biotech:medusa_turn";
    private final Map<MTEHatchInputBus, Entry> turns = new WeakHashMap<>();

    private static final class Entry {

        final WeakReference<IGregTechTileEntity> base;
        final NBTBase data;
        final MedusaPool turn;

        Entry(MTEHatchInputBus bus, NBTBase data, MedusaPool turn) {
            base = new WeakReference<>(bus.getBaseMetaTileEntity());
            this.data = data;
            this.turn = turn;
        }

        boolean matches(MTEHatchInputBus bus) {
            return base.get() != null && base.get() == bus.getBaseMetaTileEntity();
        }
    }

    static NBTTagCompound encode(MedusaPool turn) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("version", MedusaPool.VERSION);
        tag.setInteger("ordinaryDue", turn.ordinaryDue);
        tag.setBoolean("pending", turn.pending);
        return tag;
    }

    /** Preserve opaque records and lock that bus. A standalone reef with no recorded turn is unaffected. */
    static MedusaPool decode(NBTBase raw) {
        if (!(raw instanceof NBTTagCompound)) return null;
        NBTTagCompound tag = (NBTTagCompound) raw;
        try {
            MedusaPool turn = MedusaPool
                .restore(tag.getInteger("version"), tag.getInteger("ordinaryDue"), tag.getBoolean("pending"));
            return encode(turn).equals(tag) ? turn : null;
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    synchronized MedusaPool current(MTEHatchInputBus bus) {
        Entry entry = turns.get(bus);
        return entry != null && entry.matches(bus) ? entry.turn : MedusaPool.EMPTY;
    }

    /** Called only by BusPlan after writes, markDirty and readback have succeeded for the complete transfer. */
    synchronized boolean sent(MTEHatchInputBus bus, MedusaPool before, MedusaPool after) {
        if (before == null || before.pending || !after.pending || current(bus) != before) return false;
        turns.put(bus, new Entry(bus, encode(after), after));
        return true;
    }

    synchronized boolean received(MTEHatchInputBus bus) {
        MedusaPool turn = current(bus);
        if (turn == null) return false;
        if (turn.pending) {
            MedusaPool next = turn.received();
            turns.put(bus, new Entry(bus, encode(next), next));
        }
        return true;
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
        if (event.world.isRemote || !loading && turns.isEmpty()) return;
        Chunk chunk = event.getChunk();
        NBTTagList records = event.getData()
            .getCompoundTag("Level")
            .getTagList("TileEntities", NBT.TAG_COMPOUND);
        for (int i = 0; i < records.tagCount(); ++i) {
            NBTTagCompound tag = records.getCompoundTagAt(i);
            if (!tag.hasKey("mID", NBT.TAG_INT) || loading && !tag.hasKey(KEY)) continue;
            int x = tag.getInteger("x"), y = tag.getInteger("y"), z = tag.getInteger("z");
            TileEntity tile = chunk.chunkTileEntityMap.get(new ChunkPosition(x & 15, y, z & 15));
            if (!(tile instanceof BaseMetaTileEntity) || tile.xCoord != x || tile.yCoord != y || tile.zCoord != z)
                continue;
            BaseMetaTileEntity base = (BaseMetaTileEntity) tile;
            if (base.getMetaTileID() != tag.getInteger("mID") || base.getMetaTileEntity() == null
                || base.getMetaTileEntity()
                    .getClass() != MTEHatchInputBus.class)
                continue;
            MTEHatchInputBus bus = (MTEHatchInputBus) base.getMetaTileEntity();
            Entry old = turns.get(bus);
            if (loading) {
                NBTBase raw = old == null ? tag.getTag(KEY)
                    .copy() : new NBTTagCompound();
                turns.put(bus, new Entry(bus, raw, decode(raw)));
            } else if (old != null && old.matches(bus)) tag.setTag(KEY, old.data.copy());
        }
    }
}
