package biotech.content.gtnh.water;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import biotech.content.gtnh.bamboo.BambooRecipes;
import biotech.content.gtnh.bamboo.BambooRecipes.Gas;
import biotech.content.gtnh.bamboo.BambooRecipes.Water;
import biotech.core.industry.ProcessRoute;
import biotech.core.industry.ProcessRoute.Operation;
import gregtech.api.enums.TierEU;

/** Read the verified bamboo slicing step. No water production or substitute cutting recipe is registered here. */
public final class WaterRecipe {

    public final int grade, unit, ticks;
    public final long power;
    private final FluidStack water;
    private final ItemStack rod;

    private WaterRecipe(int grade, FluidStack water, ItemStack rod, Operation cutting) {
        this.grade = grade;
        this.water = water.copy();
        this.rod = rod;
        unit = water.amount;
        ticks = cutting.ticks;
        power = cutting.power;
    }

    /** Reject aliases even if each recipe on its own could still be found. */
    public static WaterRecipe discover(Water selected) {
        if (selected == null) return null;
        FluidStack fluid = selected.stack();
        FluidStack other = (selected == Water.THREE ? Water.FOUR : Water.THREE).stack();
        if (fluid == null || fluid.getFluid() == null
            || fluid.amount <= 0
            || fluid.tag != null
            || other != null && fluid.isFluidEqual(other)) return null;
        BambooRecipes bamboo = BambooRecipes.discover(Gas.NITROGEN, selected);
        if (bamboo.error != null) return null;
        Operation cut = bamboo.harvest.sliced.operations.get(1);
        int grade = selected == Water.THREE ? 3 : 4;
        if (cut.voltage != TierEU.EV || cut.inputs.getOrDefault(BambooRecipes.ROD, 0L) != 1L
            || cut.inputs.getOrDefault(ProcessRoute.fluid("biotech:purified_water/" + grade), 0L) != fluid.amount)
            return null;
        return new WaterRecipe(grade, fluid, bamboo.rod(), cut);
    }

    public FluidStack charge() {
        return water.copy();
    }

    public ItemStack rod() {
        return rod.copy();
    }

    public boolean accepts(FluidStack held) {
        return held == null || held.amount > 0 && held.tag == null && water.isFluidEqual(held);
    }
}
