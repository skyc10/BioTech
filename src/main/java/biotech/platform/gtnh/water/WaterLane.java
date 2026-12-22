package biotech.platform.gtnh.water;

import static net.minecraftforge.common.util.ForgeDirection.NORTH;
import static net.minecraftforge.common.util.ForgeDirection.SOUTH;

import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidStack;

import biotech.content.gtnh.bamboo.BambooRecipes.Water;
import biotech.content.gtnh.water.WaterRecipe;
import biotech.core.industry.water.WaterPlan.Pool;
import biotech.core.industry.water.WaterTransfer.Phase;
import gregtech.api.metatileentity.implementations.MTEBasicMachineWithRecipe;
import gregtech.api.metatileentity.implementations.MTEBasicTank;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.util.GTUtility;

/** One visit, one grade, one route. Only the actual stack returned by drain can be passed to fill. */
final class WaterLane implements WaterWatch.Port {

    private final WaterStation station;
    private final WaterMount mount;
    private final int poolX;
    private final MTEHatchInput supply, buffer;
    private final FluidStack incoming, stored;
    private MTEBasicMachineWithRecipe cutter;
    private MTEBasicTank from, to;
    private FluidStack before, held, moved;
    private ForgeDirection out, in;
    final Water grade;
    WaterRecipe recipe;
    Pool pool;
    String issue;
    int amount;

    WaterLane(WaterStation station, int poolX, Water expected) {
        this.station = station;
        mount = station.mount;
        this.poolX = poolX;
        supply = mount.tank(poolX - 1);
        buffer = mount.tank(poolX + 1);
        incoming = snapshot(supply);
        stored = snapshot(buffer);
        grade = expected == null ? Water.present(incoming == null ? stored : incoming) : expected;
        issue = inspect();
    }

    private String inspect() {
        if (grade == null) return incoming == null && stored == null ? "empty" : "grade";
        recipe = WaterRecipe.discover(grade);
        if (recipe == null) return "recipe";
        if (!recipe.accepts(incoming) || !recipe.accepts(stored)
            || volume(incoming) > supply.getCapacity()
            || volume(stored) > buffer.getCapacity()) return "grade";
        pool = new Pool(recipe.unit, volume(incoming), volume(stored), buffer.getCapacity());
        return null;
    }

    boolean unchanged() {
        return exact(supply, incoming) && exact(buffer, stored);
    }

    @Override
    public Pool inventory() {
        return pool;
    }

    @Override
    public boolean stage(int amount) {
        return prepare(false, amount);
    }

    boolean prepare(boolean feed, int volume) {
        if (issue != null) return false;
        if (volume == 0) {
            issue = feed ? "reserve" : "limit";
            return false;
        }
        amount = volume;
        if (feed) {
            cutter = mount.cutter(poolX);
            if (cutter == null) {
                issue = "cutter";
                return false;
            }
            if (cutter.getFillableStack() != null) {
                issue = "loaded";
                return false;
            }
            issue = ready();
            if (issue != null) return false;
        }
        from = feed ? buffer : supply;
        to = feed ? cutter : buffer;
        before = feed ? stored : incoming;
        held = feed ? null : stored;
        out = feed ? SOUTH : NORTH;
        in = feed ? NORTH : SOUTH;
        if (before == null || before.amount < amount
            || amount % recipe.unit != 0
            || to.getCapacity() - volume(held) < amount
            || !exact(to, held)) {
            issue = "blocked";
            return false;
        }
        FluidStack requested = new FluidStack(before, amount);
        FluidStack test = from.getBaseMetaTileEntity()
            .drain(out, requested.copy(), false);
        if (test == null || !requested.isFluidStackIdentical(test)
            || to.getBaseMetaTileEntity()
                .fill(in, test.copy(), false) != amount) {
            issue = "blocked";
            return false;
        }
        return true;
    }

    /** Bamboo dispatch inserts the rod from the north only after a charge is in the idle cutter. */
    private String ready() {
        if (cutter.mProgresstime != 0 || cutter.mMaxProgresstime != 0
            || cutter.mEUt != 0
            || cutter.mStuttering
            || cutter.getBaseMetaTileEntity()
                .isActive()
            || cutter.getDrainableStack() != null
            || cutter.mOutputFluid != null
            || cutter.getStackInSlot(cutter.getCircuitSlot()) != null
            || cutter.getStackInSlot(cutter.getSpecialSlotIndex()) != null
            || GTUtility.isDebugItem(cutter.getStackInSlot(cutter.dechargerSlotStartIndex()))) return "busy";
        for (int i = 0; i < cutter.mInputSlotCount; i++) {
            if (cutter.getStackInSlot(cutter.getInputSlot() + i) != null) return "busy";
        }
        for (int i = 0; i < cutter.mOutputItems.length; i++) {
            if (cutter.mOutputItems[i] != null || cutter.getStackInSlot(cutter.getOutputSlot() + i) != null)
                return "busy";
        }
        return cutter.getBaseMetaTileEntity()
            .getStoredEU() >= cutter.getMinimumStoredEU() / 2 ? null : "power";
    }

    @Override
    public boolean matches(Phase phase) {
        if (!station.allowed() || !mount.check()) return false;
        if (cutter != null && (mount.cutter(poolX) != cutter || ready() != null || !exact(supply, incoming)))
            return false;
        int left = before.amount - (phase == Phase.READY ? 0 : amount);
        int right = volume(held) + (phase == Phase.FILLED ? amount : 0);
        if (!exact(from, left == 0 ? null : new FluidStack(before, left))
            || !exact(to, right == 0 ? null : new FluidStack(before, right))) return false;
        if (cutter != null && phase == Phase.FILLED
            && !cutter.getBaseMetaTileEntity()
                .canInsertItem(cutter.getInputSlot(), recipe.rod(), NORTH.ordinal()))
            return false;
        return station.allowed();
    }

    @Override
    public boolean drain() {
        FluidStack requested = new FluidStack(before, amount);
        moved = from.getBaseMetaTileEntity()
            .drain(out, requested.copy(), true);
        return moved != null && requested.isFluidStackIdentical(moved);
    }

    @Override
    public boolean fill() {
        return moved != null && moved.amount == amount
            && before.isFluidEqual(moved)
            && to.getBaseMetaTileEntity()
                .fill(in, moved.copy(), true) == amount;
    }

    @Override
    public boolean reverseFill() {
        return restore(to, held, volume(held), volume(held) + amount);
    }

    @Override
    public boolean reverseDrain() {
        return restore(from, before, before.amount - amount, before.amount);
    }

    private boolean restore(MTEBasicTank tank, FluidStack original, int low, int high) {
        if (!tank.isValid() || tank.getBaseMetaTileEntity() == null
            || tank.getBaseMetaTileEntity()
                .getMetaTileEntity() != tank)
            return false;
        if (exact(tank, original)) return true;
        FluidStack now = snapshot(tank);
        if (volume(now) < low || volume(now) > high || now != null && !before.isFluidEqual(now)) return false;
        tank.setFillableStack(original == null ? null : original.copy());
        tank.markDirty();
        return exact(tank, original);
    }

    private static int volume(FluidStack fluid) {
        return fluid == null ? 0 : fluid.amount;
    }

    private static FluidStack snapshot(MTEBasicTank tank) {
        FluidStack fluid = tank.getFillableStack();
        return fluid == null ? null : fluid.copy();
    }

    private static boolean exact(MTEBasicTank tank, FluidStack expected) {
        FluidStack current = tank.getFillableStack();
        return expected == null ? current == null : current != null && expected.isFluidStackIdentical(current);
    }

    int sourceAmount() {
        return volume(supply.getFillableStack());
    }

    int bufferAmount() {
        return volume(buffer.getFillableStack());
    }
}
