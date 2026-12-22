package biotech.platform.gtnh.corridor;

import java.util.UUID;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import biotech.content.gtnh.corridor.CorridorParts;
import biotech.platform.gtnh.machine.HatchAccess;
import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;

/** Dedicated ordinary GT input hatch directly below the station. A reading lives for one call only. */
final class CorridorPower {

    private final IGregTechTileEntity base;
    private final MTEHatchEnergy hatch;

    private CorridorPower(IGregTechTileEntity base, MTEHatchEnergy hatch) {
        this.base = base;
        this.hatch = hatch;
    }

    static CorridorPower find(World world, int x, int y, int z, UUID owner) {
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
            || base.getInputVoltage() < CorridorParts.PLAN.voltage
            || base.getInputAmperage() != 2
            || base.getStoredEU() < 0) return null;
        return new CorridorPower(base, hatch);
    }

    long voltage() {
        return base.getInputVoltage();
    }

    long stored() {
        return base.getStoredEU();
    }

    /** GT can cap its displayed energy. Settle against the actual EU counter and flag ambiguous debits. */
    long debit(long cost) {
        if (cost <= 0 || stored() < cost) return 0;
        long before = hatch.getEUVar();
        boolean accepted;
        try {
            accepted = base.decreaseStoredEnergyUnits(cost, false);
        } finally {
            base.markDirty();
        }
        long paid = Math.subtractExact(before, hatch.getEUVar());
        if (accepted != (paid == cost) && (paid == 0 || paid == cost))
            throw new IllegalStateException("Ambiguous sorting hatch response");
        return paid;
    }
}
