package biotech.content.gtnh.bamboo;

import net.minecraft.item.ItemStack;

import gregtech.api.enums.GTValues;
import gregtech.api.enums.TierEU;
import gregtech.api.enums.VoltageIndex;
import gregtech.api.metatileentity.implementations.MTEBasicBatteryBuffer;
import gregtech.api.util.GTModHandler;

/** A conservative start check for a dedicated direct IV output. GT alone withdraws the energy. */
public final class BambooSupply {

    private BambooSupply() {}

    /**
     * At IV a full output packet costs 8192 + 16 EU. GT discharges up to 8192 + 32 EU per cell
     * per tick, with an additional 5 EU cell fee. Leave the entire internal buffer out of the
     * usable budget so the buffer's minimum operating reserve and refill hysteresis are covered.
     */
    public static boolean charged(MTEBasicBatteryBuffer buffer, int ticks) {
        if (ticks <= 0 || buffer.maxEUOutput() != TierEU.IV || buffer.maxAmperesOut() < 1) return false;
        byte tier = VoltageIndex.IV;
        int packet = (int) TierEU.IV + (1 << (tier - 1));
        int draw = (int) (TierEU.IV + GTValues.B[tier]);
        long available = buffer.getBaseMetaTileEntity()
            .getStoredEU();
        if (available < buffer.getMinimumStoredEU() + packet) return false;
        long required = Math.addExact(buffer.maxEUStore(), Math.multiplyExact((long) ticks, draw + tier));
        for (int i = 0; i < buffer.getSizeInventory(); i++) {
            ItemStack cell = buffer.getStackInSlot(i);
            if (cell == null || cell.stackSize != 1
                || !GTModHandler.isElectricItem(cell, tier)
                || !GTModHandler.isChargerItem(cell)) continue;
            // Do not rely on the buffer's total charge. Non-discharging items count towards that reading too.
            if (GTModHandler.dischargeElectricItem(cell.copy(), draw, tier, false, true, false) < packet) continue;
            int usable = GTModHandler.dischargeElectricItem(
                cell.copy(),
                (int) Math.min(Integer.MAX_VALUE / 4, required - available),
                tier,
                true,
                true,
                false);
            if (usable > 0) available += usable;
            if (available >= required) return true;
        }
        return false;
    }
}
