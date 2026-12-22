package biotech.platform.gtnh.ark;

import java.util.UUID;
import java.util.function.BooleanSupplier;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import biotech.platform.gtnh.machine.HatchAccess;
import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;

/** A single personally owned, idle, ordinary 2A GT hatch. No debug, wireless or multi-amp subclasses. */
public final class ArkPower {

    private final IGregTechTileEntity base;
    private final MTEHatchEnergy hatch;

    private ArkPower(IGregTechTileEntity base, MTEHatchEnergy hatch) {
        this.base = base;
        this.hatch = hatch;
    }

    public static ArkPower of(World world, int x, int y, int z, UUID owner, long voltage) {
        if (!world.blockExists(x, y, z) || world.getBlock(x, y, z) != GregTechAPI.sBlockMachines) return null;
        TileEntity tile = world.getTileEntity(x, y, z);
        if (!(tile instanceof IGregTechTileEntity) || tile.isInvalid()
            || tile.getWorldObj() != world
            || tile.xCoord != x
            || tile.yCoord != y
            || tile.zCoord != z) return null;
        IGregTechTileEntity base = (IGregTechTileEntity) tile;
        if (!HatchAccess.available(base) || !owner.equals(base.getOwnerUuid())) return null;
        IMetaTileEntity meta = base.getMetaTileEntity();
        if (meta == null || meta.getClass() != MTEHatchEnergy.class || meta.getBaseMetaTileEntity() != base)
            return null;
        MTEHatchEnergy hatch = (MTEHatchEnergy) meta;
        if (!hatch.isValid() || hatch.getMachineCraftingIcon() != null
            || base.getInputVoltage() < voltage
            || base.getInputAmperage() != 2
            || base.getStoredEU() < 0) return null;
        return new ArkPower(base, hatch);
    }

    public long available() {
        return base.getStoredEU();
    }

    public boolean sameHatch(ArkPower fresh) {
        return fresh != null && base == fresh.base && hatch == fresh.hatch;
    }

    /** GT can store a final partial overfill above its displayed capacity. Never add to that excess. */
    public long room() {
        long stored = hatch.getEUVar();
        return stored < 0 || stored != available() ? 0 : Math.max(0, hatch.maxEUStore() - stored);
    }

    /** Credit a complete recovered lot or refuse it before the donor transaction commits. */
    public boolean credit(long amount) {
        if (amount <= 0 || room() < amount) return false;
        long before = hatch.getEUVar();
        if (!base.increaseStoredEnergyUnits(amount, false)) return false;
        base.markDirty();
        if (hatch.getEUVar() != before + amount) throw new IllegalStateException("Unexpected launch hatch credit");
        return true;
    }

    /**
     * Execute on the server thread without callbacks into other inventories. GT caps the displayed balance at
     * maxEUStore, but a final packet can exceed it. Check the exact debit against the underlying long counter.
     * Each core call either commits once or rejects without side effects.
     */
    public boolean pay(long amount, BooleanSupplier commit) {
        if (amount <= 0 || available() < amount) return false;
        long before = hatch.getEUVar();
        if (!base.decreaseStoredEnergyUnits(amount, false)) return false;
        base.markDirty();
        if (hatch.getEUVar() != before - amount) throw new IllegalStateException("Unexpected launch hatch debit");
        if (commit.getAsBoolean()) return true;
        if (!base.increaseStoredEnergyUnits(amount, true) || hatch.getEUVar() != before)
            throw new IllegalStateException("Launch hatch refund failed");
        return false;
    }
}
