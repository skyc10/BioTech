package biotech.platform.gtnh.minerals;

import java.util.function.BooleanSupplier;

import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidStack;

import gregtech.api.metatileentity.implementations.MTEBasicTank;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;

/** Snapshot both ends. GT single blocks have different input and output tanks, even when both hold the same fluid. */
final class MineralLiquid {

    private final MTEBasicTank from, to;
    private final ForgeDirection face;
    private final FluidStack lot, source, target;

    MineralLiquid(MTEBasicTank from, ForgeDirection face, MTEBasicTank to, FluidStack fluid, int runs) {
        this.from = from;
        this.to = to;
        this.face = face;
        source = copy(from.getDrainableStack());
        target = copy(to.getFillableStack());
        lot = fluid.copy();
        lot.amount = Math.multiplyExact(lot.amount, runs);
    }

    private static FluidStack copy(FluidStack fluid) {
        return fluid == null ? null : fluid.copy();
    }

    private static boolean same(FluidStack actual, FluidStack expected) {
        return expected == null ? actual == null : actual != null && expected.isFluidStackIdentical(actual);
    }

    private boolean unchanged() {
        return same(from.getDrainableStack(), source) && same(to.getFillableStack(), target);
    }

    private int fill(boolean apply) {
        if (to instanceof MTEHatchOutput) {
            MTEHatchOutput hatch = (MTEHatchOutput) to;
            return !hatch.isFluidLocked() && hatch.canStoreFluid(lot) ? hatch.fill(lot.copy(), apply) : 0;
        }
        return to.getBaseMetaTileEntity()
            .fill(ForgeDirection.WEST, lot.copy(), apply);
    }

    private FluidStack drain(boolean apply) {
        return from.getBaseMetaTileEntity()
            .drain(face, lot.copy(), apply);
    }

    boolean ready() {
        return from != to && lot.amount > 0
            && source != null
            && source.amount >= lot.amount
            && source.amount <= from.getCapacity()
            && lot.isFluidEqual(source)
            && (target == null || target.amount > 0 && lot.isFluidEqual(target))
            && to.getCapacity() - (target == null ? 0 : target.amount) >= lot.amount
            && unchanged()
            && same(drain(false), lot)
            && fill(false) == lot.amount;
    }

    private boolean transferred() {
        int remaining = source.amount - lot.amount;
        FluidStack input = from.getDrainableStack(), output = to.getFillableStack();
        return (remaining == 0 ? input == null : lot.isFluidEqual(input) && input.amount == remaining)
            && lot.isFluidEqual(output)
            && output.amount == lot.amount + (target == null ? 0 : target.amount);
    }

    private void undo() {
        if (!same(to.getFillableStack(), target)) {
            to.setFillableStack(copy(target));
            to.markDirty();
            if (!same(to.getFillableStack(), target)) throw new IllegalStateException("Mineral receiver rollback");
        }
        if (!same(from.getDrainableStack(), source)) {
            from.setDrainableStack(copy(source));
            from.markDirty();
        }
        if (!unchanged()) throw new IllegalStateException("Mineral source rollback");
    }

    /** Called under BusPlan's shared write guard, after all solids were accepted. Undo in reverse on any refusal. */
    static boolean settle(BooleanSupplier checked, MineralLiquid... moves) {
        int attempted = 0;
        boolean accepted = false;
        try {
            for (MineralLiquid move : moves) {
                if (!move.ready()) return false;
                attempted++;
                if (!same(move.drain(true), move.lot) || !same(move.to.getFillableStack(), move.target)
                    || move.fill(true) != move.lot.amount) return false;
                move.from.markDirty();
                move.to.markDirty();
                if (!move.transferred()) return false;
            }
            if (!checked.getAsBoolean()) return false;
            for (MineralLiquid move : moves) if (!move.transferred()) return false;
            accepted = true;
            return true;
        } finally {
            if (!accepted) {
                RuntimeException problem = null;
                for (int i = attempted - 1; i >= 0; i--) {
                    try {
                        moves[i].undo();
                    } catch (RuntimeException failure) {
                        if (problem == null) problem = failure;
                        else problem.addSuppressed(failure);
                    }
                }
                if (problem != null) throw problem;
            }
        }
    }
}
