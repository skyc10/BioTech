package biotech.content.gtnh.guide;

import static biotech.content.gtnh.minerals.MineralPort.COLLECT;
import static biotech.content.gtnh.minerals.MineralPort.FEED;
import static biotech.content.gtnh.minerals.MineralPort.LIQUID;
import static biotech.content.gtnh.minerals.MineralPort.MAIN;
import static biotech.content.gtnh.minerals.MineralPort.REACTOR;
import static biotech.content.gtnh.minerals.MineralPort.SALT;
import static biotech.content.gtnh.minerals.MineralPort.SIDE;
import static biotech.content.gtnh.minerals.MineralPort.STOCK;
import static biotech.content.gtnh.minerals.MineralPort.SUPPLY;
import static biotech.content.gtnh.minerals.MineralPort.WASTE_IN;
import static biotech.content.gtnh.minerals.MineralPort.WASTE_OUT;
import static biotech.content.gtnh.minerals.MineralRecipes.LEACHES;
import static biotech.content.gtnh.minerals.MineralRecipes.RECOVERIES;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import biotech.content.gtnh.minerals.ActivationLot;
import biotech.content.gtnh.minerals.MineralPort;
import biotech.content.gtnh.minerals.MineralRecipes;
import biotech.content.gtnh.minerals.MineralRecipes.Step;
import goodgenerator.loader.Loaders;
import gregtech.api.enums.ItemList;
import gregtech.api.util.GTRecipe;

/** Separate real GT outputs from the console's retained goods, including the two fluid returns. */
final class MineralPages {

    private MineralPages() {}

    static void add(GuideBook book) {
        ItemStack gaia = book.part(MineralRecipes.GAIA);
        ItemStack vine = book.part(MineralRecipes.VINE);
        ItemStack nest = book.part(MineralRecipes.NEST);
        ItemStack world = book.part(MineralRecipes.WORLD);
        ItemStack abyss = book.part(MineralRecipes.ABYSS);
        layout(book, "minerals.gaia", gaia, STOCK, MAIN, SUPPLY, LIQUID, WASTE_IN, WASTE_OUT);
        layout(book, "minerals.vine", vine, STOCK, SUPPLY, FEED);
        layout(book, "minerals.nest", nest, COLLECT, MAIN, LIQUID);
        layout(book, "minerals.world", world, STOCK, MAIN, SALT, SIDE);
        layout(book, "minerals.abyss", abyss, STOCK, SUPPLY, REACTOR, SIDE);
        // Optional joint example. Both consoles inspect the same GT machine, with an open panel on the south.
        book.page("minerals.pair", vine)
            .operation()
            .localLayout()
            .at(0, 0, vine)
            .at(STOCK.x, STOCK.z, STOCK.stack())
            .at(SUPPLY.x, SUPPLY.z, SUPPLY.stack())
            .at(FEED.x, FEED.z, FEED.stack())
            .at(2, 0, nest)
            .at(2 + MAIN.x, MAIN.z, MAIN.stack())
            .at(2 + LIQUID.x, LIQUID.z, LIQUID.stack())
            .related(nest, gaia, new ItemStack(Blocks.redstone_torch))
            .line("shape")
            .line("feed")
            .line("wait")
            .line("return")
            .end();
        leach(book, gaia, vine);
        autoclave(book, vine, nest, world);
        activation(book, world, nest, abyss);
        recovery(book, abyss, world, gaia);
    }

    private static void layout(GuideBook book, String id, ItemStack station, MineralPort... ports) {
        GuideBook.Builder plan = book.page(id, station)
            .operation()
            .at(0, 0, station)
            .related(new ItemStack(Items.paper), new ItemStack(Blocks.redstone_torch));
        for (MineralPort part : ports) {
            if (part.y == 0) plan.at(part.x, part.z, part.stack());
            else plan.voxel(part.x, part.y, part.z, part.stack());
        }
        plan.line("west")
            .line("east")
            .line("ports")
            .line("action")
            .end();
    }

    private static ItemStack times(ItemStack item, int lots) {
        ItemStack sample = item.copy();
        sample.stackSize = Math.multiplyExact(item.stackSize, lots);
        return sample;
    }

    private static ItemStack liquid(GuideBook book, FluidStack fluid, int lots) {
        FluidStack sample = fluid.copy();
        sample.amount = Math.multiplyExact(fluid.amount, lots);
        return book.fluid(sample);
    }

    private static GuideBook.Builder process(GuideBook book, String id, ItemStack machine, GTRecipe recipe) {
        GuideBook.Builder step = book.page(id, machine)
            .inputs(recipe.mInputs)
            .outputs(recipe.mOutputs);
        for (FluidStack fluid : recipe.mFluidInputs) step.inputs(book.fluid(fluid));
        for (FluidStack fluid : recipe.mFluidOutputs) step.outputs(book.fluid(fluid));
        return step;
    }

    private static GuideBook.Builder move(GuideBook book, String id, ItemStack station, ItemStack... goods) {
        return book.page(id, station)
            .transfer()
            .inputs(goods)
            .outputs(goods)
            .related(new ItemStack(Items.paper), new ItemStack(Blocks.redstone_torch));
    }

    private static void leach(GuideBook book, ItemStack gaia, ItemStack vine) {
        GTRecipe reaction = Step.LEACH.inspect();
        if (reaction == null) return;
        ItemStack lcr = ItemList.Machine_Multi_LargeChemicalReactor.get(1);
        process(book, "minerals.leach", lcr, reaction).related(gaia, vine)
            .baseCost("power", reaction.mEUt, reaction.mDuration)
            .line("stock")
            .line("return")
            .line("side")
            .end();
        move(
            book,
            "minerals.lot",
            gaia,
            times(reaction.mOutputs[0], LEACHES),
            times(reaction.mOutputs[1], LEACHES),
            liquid(book, reaction.mFluidOutputs[0], LEACHES),
            liquid(book, reaction.mFluidOutputs[1], LEACHES)).related(lcr, vine)
                .line("batch", LEACHES)
                .line("rich")
                .line("waste")
                .line("join")
                .end();
    }

    private static void autoclave(GuideBook book, ItemStack vine, ItemStack nest, ItemStack world) {
        GTRecipe recipe = Step.PRECIPITATE.inspect();
        if (recipe == null) return;
        ItemStack machine = FEED.stack();
        process(book, "minerals.precipitate", machine, recipe).related(vine, nest)
            .baseCost("power", recipe.mEUt, recipe.mDuration)
            .line("speed")
            .line("slot")
            .line("solvent")
            .end();
        move(book, "minerals.feed", vine, recipe.mInputs[0], book.fluid(recipe.mFluidInputs[0])).related(machine, nest)
            .line("clear")
            .line("panel")
            .line("access")
            .line("repeat")
            .end();
        move(book, "minerals.collect", nest, recipe.mOutputs[0], book.fluid(recipe.mFluidOutputs[0]))
            .related(machine, vine, world)
            .line("wait")
            .line("return")
            .line("pair")
            .line("blocked")
            .end();
    }

    private static void activation(GuideBook book, ItemStack world, ItemStack nest, ItemStack abyss) {
        GTRecipe recipe = Step.ACTIVATE.inspect();
        if (recipe == null) return;
        process(book, "minerals.activate", Loaders.NA, recipe).related(world, nest)
            .line("energy", MineralRecipes.FLOOR, MineralRecipes.CEILING)
            .line("cost", recipe.mDuration)
            .line("waste")
            .line("real")
            .end();
        ItemStack[] goods = ActivationLot.groups(recipe.mOutputs);
        move(book, "minerals.sort", world, goods).related(Loaders.NA, abyss)
            .line("east", goods[0].stackSize)
            .line("north", goods[1].stackSize)
            .line("south", goods[2].stackSize)
            .line("all")
            .end();
    }

    private static void recovery(GuideBook book, ItemStack abyss, ItemStack world, ItemStack gaia) {
        GTRecipe smelt = Step.SMELT.inspect(), recover = Step.RECOVER.inspect();
        ItemStack furnace = ItemList.Machine_Multi_BlastFurnace.get(1);
        if (smelt != null) {
            process(book, "minerals.smelt", furnace, smelt).related(abyss, world)
                .line("heat", MineralRecipes.HEAT)
                .baseCost("power", smelt.mEUt, smelt.mDuration)
                .line("hot")
                .line("side")
                .end();
        }
        if (recover == null) return;
        ItemStack reactor = REACTOR.stack();
        process(book, "minerals.recover", reactor, recover).related(abyss, gaia)
            .baseCost("power", recover.mEUt, recover.mDuration)
            .line("twice", RECOVERIES)
            .line("zinc")
            .line("acid")
            .end();
        if (smelt == null || !ItemStack.areItemStacksEqual(smelt.mOutputs[1], times(recover.mInputs[0], RECOVERIES)))
            return;
        move(
            book,
            "minerals.charge",
            abyss,
            smelt.mOutputs[0],
            smelt.mOutputs[1],
            liquid(book, recover.mFluidInputs[0], RECOVERIES)).related(furnace, reactor)
                .line("hot")
                .line("feed")
                .line("power")
                .line("return")
                .end();
    }
}
