package biotech.platform.gtnh.lotus;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.chunk.Chunk;

import biotech.core.industry.lotus.LotusBuffer;
import biotech.core.industry.lotus.LotusResearch.Proof;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;

/**
 * GT alone saves, drops and exposes the real ingots. The two optional slot witnesses ride on that bus's chunk
 * record, never on a portable item. Bind stack references on chunk load, before any player can replace a unit.
 */
final class LotusCargo {

    private static final String KEY = "biotech:lotus_delivery_";

    private final BaseMetaTileEntity base;
    final MTEHatchOutputBus bus;
    private final Slot[] claims = new Slot[LotusBuffer.CAPACITY];

    private static final class Slot {

        final ItemStack live, original;
        final NBTBase data;
        private LotusRecord source;
        private Proof proof;

        Slot(ItemStack live, NBTBase data) {
            this.live = live;
            original = live.copy();
            this.data = data.copy();
        }

        boolean matches(ItemStack stack) {
            return live == stack && ItemStack.areItemStacksEqual(original, stack);
        }

        Proof resolve(LotusRecord record, int position) {
            if (source != record) {
                proof = record.decode(position, (NBTTagCompound) data);
                source = record;
            }
            return proof;
        }
    }

    LotusCargo(MTEHatchOutputBus bus) {
        this.bus = bus;
        base = (BaseMetaTileEntity) bus.getBaseMetaTileEntity();
    }

    boolean attached(MTEHatchOutputBus target) {
        return target == bus && base != null && base.getMetaTileEntity() == bus && bus.getBaseMetaTileEntity() == base;
    }

    static boolean tagged(NBTTagCompound tag) {
        for (int i = 0; i < LotusBuffer.CAPACITY; i++) if (tag.hasKey(KEY + i)) return true;
        return false;
    }

    static void visit(Chunk chunk, BaseMetaTileEntity base, NBTTagCompound tag, boolean loading) {
        ChunkPosition pos = new ChunkPosition(base.xCoord & 15, base.yCoord + 1, base.zCoord & 15);
        TileEntity candidate = chunk.chunkTileEntityMap.get(pos);
        if (!(candidate instanceof LotusTile) || candidate.xCoord != base.xCoord
            || candidate.yCoord != base.yCoord + 1
            || candidate.zCoord != base.zCoord
            || candidate.getWorldObj() != chunk.worldObj) return;
        LotusTile bench = (LotusTile) candidate;
        MTEHatchOutputBus bus = (MTEHatchOutputBus) base.getMetaTileEntity();
        if (loading) {
            LotusCargo cargo = new LotusCargo(bus);
            for (int i = 0; i < LotusBuffer.CAPACITY; i++) {
                ItemStack stack = bus.getStackInSlot(i);
                if (stack != null && tag.hasKey(KEY + i))
                    cargo.claims[i] = new Slot(stack, bench.cargo == null ? tag.getTag(KEY + i) : new NBTTagCompound());
            }
            bench.cargo = cargo;
        } else if (bench.cargo != null && bench.cargo.attached(bus)) {
            for (int i = 0; i < LotusBuffer.CAPACITY; i++) {
                Slot claim = bench.cargo.live(i);
                if (claim != null) tag.setTag(KEY + i, claim.data.copy());
            }
        }
    }

    /** Removal, slot swaps and even an equal replacement stack retire the old right to transfer. */
    private Slot live(int slot) {
        Slot prior = claims[slot];
        if (prior != null && !prior.matches(bus.getStackInSlot(slot))) claims[slot] = null;
        return claims[slot];
    }

    LotusBuffer inspect(LotusRecord record, LotusPorts ports, ItemStack unit) {
        Proof[] slots = new Proof[LotusBuffer.CAPACITY];
        for (int i = 0; i < bus.getSizeInventory(); ++i) {
            ItemStack stack = bus.getStackInSlot(i);
            Slot claim = i < slots.length ? live(i) : null;
            if (stack == null) continue;
            if (claim == null || !(claim.data instanceof NBTTagCompound) || !ItemStack.areItemStacksEqual(unit, stack))
                return null;
            try {
                slots[i] = claim.resolve(record, i);
            } catch (IllegalArgumentException damaged) {
                return null;
            }
        }
        return LotusBuffer.inspect(
            record.history,
            ports.identity(true, false),
            ports.furnace.recipesDone,
            ports.furnace.getTotalRunTime(),
            slots);
    }

    /** Called only after both physical writes and the final permission check passed. */
    boolean received(int slot, ItemStack unit, NBTTagCompound receipt) {
        ItemStack stack = bus.getStackInSlot(slot);
        if (!ItemStack.areItemStacksEqual(unit, stack)) return false;
        claims[slot] = new Slot(stack, receipt);
        return true;
    }

    boolean released(int slot) {
        if (bus.getStackInSlot(slot) != null) return false;
        claims[slot] = null;
        return true;
    }
}
