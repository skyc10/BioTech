package biotech.content.gtnh.guide;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.refinery.RefineryRecipes;
import biotech.content.plan.RefineryPlan;
import biotech.content.plan.RefineryPlan.Cut;
import biotech.content.plan.RefineryPlan.Feed;
import biotech.content.plan.RefineryPlan.Lane;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.TierEU;
import gregtech.api.util.GTRecipe;

/** The consoles transfer only crude. Only the matching GT distillery recipes supply a fraction. */
final class RefineryPages {

    private RefineryPages() {}

    static void add(GuideBook book) {
        ItemStack hatch = ItemList.Hatch_Input_LV.get(1);
        ItemStack machine = RefineryRecipes.tool(1);
        for (RefineryPlan plan : RefineryPlan.values()) {
            ItemStack console = book.part(plan.name);
            GuideBook.Builder layout = book.page("refinery." + plan.name, console)
                .operation()
                .at(0, 0, console)
                .at(0, -1, hatch)
                .related(hatch);
            for (int i = 0; i < plan.lanes; i++) {
                layout.at(plan.east(i), plan.south(i), machine)
                    .voxel(plan.east(i), 1, plan.south(i), hatch);
            }
            if (plan == RefineryPlan.OCEAN) layout.related(new ItemStack(Items.redstone));
            layout.line("layout")
                .line("supply")
                .line("eject")
                .line("access")
                .end();
        }

        GTRecipe[] actual = new GTRecipe[Cut.values().length];
        for (Cut cut : Cut.values()) {
            GTRecipe recipe = RefineryRecipes.match(cut, TierEU.LV);
            if (recipe == null) continue;
            actual[cut.circuit - 1] = recipe;
            book.page("refinery.cut" + cut.circuit, machine)
                .related(
                    book.part(RefineryPlan.SAC.name),
                    book.part(RefineryPlan.REFINERY.name),
                    book.part(RefineryPlan.OCEAN.name))
                .related(
                    RefineryRecipes.tool(2),
                    RefineryRecipes.tool(3),
                    RefineryRecipes.tool(4),
                    RefineryRecipes.tool(5))
                .inputs(book.fluid(recipe.mFluidInputs[0]))
                .outputs(book.fluid(recipe.mFluidOutputs[0]))
                .circuit(cut.circuit)
                .line("selector", cut.circuit)
                .line("volume", cut.oil, cut.product)
                .baseCost("cost", recipe.mEUt, recipe.mDuration)
                .line("single")
                .end();
        }
        for (RefineryPlan plan : RefineryPlan.values()) example(book, plan, actual);
    }

    /** Empty bins, full supply, increasing circuit numbers. The server reruns the same allocator on real stocks. */
    private static void example(GuideBook book, RefineryPlan plan, GTRecipe[] actual) {
        Lane[] lanes = new Lane[plan.lanes];
        Cut[] cuts = Cut.values();
        for (int i = 0; i < plan.lanes; i++) {
            if (actual[i] == null) return;
            lanes[i] = new Lane(cuts[i], 0, 8000, 1000, 1000);
        }
        Feed feed = plan.allocate(8000, plan.defaultSteps, lanes);
        GuideBook.Builder move = book.page("refinery." + plan.name + ".feed", book.part(plan.name))
            .transfer()
            .inputs(book.fluid(RefineryRecipes.oil(feed.total)))
            .related(RefineryRecipes.tool(1));
        for (int i = 0; i < plan.lanes; i++) move.outputs(book.fluid(RefineryRecipes.oil(feed.oil(i))));
        if (plan != RefineryPlan.SAC) move.related(new ItemStack(Blocks.redstone_torch));
        move.line("action", plan.limit);
        if (plan == RefineryPlan.OCEAN) {
            move.related(new ItemStack(Items.redstone))
                .line("goal", feed.target, RefineryPlan.TARGET_STEP);
        } else if (plan == RefineryPlan.REFINERY) move.line("goal", feed.target);
        else move.line("goal");
        move.line("sample", feed.total)
            .line("stop")
            .end();
    }
}
