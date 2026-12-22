package biotech.content.gtnh.guide;

import static bartworks.system.material.WerkstoffLoader.AmmoniumChloride;
import static bartworks.system.material.WerkstoffLoader.AquaRegia;
import static bartworks.system.material.WerkstoffLoader.PDAmmonia;
import static bartworks.system.material.WerkstoffLoader.PTConcentrate;
import static bartworks.system.material.WerkstoffLoader.PTMetallicPowder;
import static bartworks.system.material.WerkstoffLoader.PTResidue;
import static bartworks.system.material.WerkstoffLoader.PTSaltRefined;
import static gregtech.api.enums.OrePrefixes.dust;
import static gregtech.api.enums.OrePrefixes.dustTiny;

import java.util.Map;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.platinum.PlatinumRecipes;
import biotech.content.gtnh.platinum.PlatinumRecipes.Delivery;
import biotech.content.gtnh.swarm.FeedMachine;
import biotech.content.gtnh.swarm.SwarmRecipes;
import biotech.content.gtnh.swarm.SwarmRecipes.Kit;
import biotech.core.industry.ProcessRoute;
import biotech.core.industry.ProcessRoute.Operation;
import biotech.core.industry.ProcessRoute.Resource;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.util.GTRecipe;

/** GT machines make the goods. The four BioTech consoles only route them or reserve the two input buses. */
final class MillPages {

    private MillPages() {}

    static void add(GuideBook book) {
        ItemStack garden = book.part("metal_garden");
        ItemStack colony = book.part("platinum_colony");
        Delivery furnace = PlatinumRecipes.discover(false);
        Delivery loop = PlatinumRecipes.discover(true);
        if (furnace.error == null) garden(book, garden, colony, furnace);
        if (loop.error == null) colony(book, colony, loop);
        finish(book, colony, loop);
        swarm(book);
    }

    private static ItemStack machine(ItemList entry) {
        return entry.hasBeenSet() ? entry.get(1) : null;
    }

    private static void garden(GuideBook book, ItemStack garden, ItemStack colony, Delivery delivery) {
        ItemStack powder = delivery.item(0);
        ItemStack chlorine = book.fluid(delivery.liquid());
        book.page("mill.garden", garden)
            .transfer()
            .related(machine(ItemList.Hatch_Output_LV))
            .inputs(powder, chlorine)
            .outputs(powder, chlorine)
            .line("action")
            .line("bus")
            .line("hatch", delivery.lot.volume)
            .line("next")
            .end();
        book.page("mill.ports", garden)
            .operation()
            .at(0, 0, garden)
            .at(-1, 0, machine(ItemList.Hatch_Input_Bus_LV))
            .at(1, 0, machine(ItemList.Hatch_Output_Bus_LV))
            .at(0, -1, machine(ItemList.Hatch_Input_LV))
            .at(0, 1, machine(ItemList.Hatch_Output_LV))
            .related(
                colony,
                machine(ItemList.Hatch_Input_Bus_LV),
                machine(ItemList.Hatch_Output_Bus_LV),
                machine(ItemList.Hatch_Input_LV))
            .line("owner")
            .line("chunk")
            .line("cover")
            .line("space")
            .end();
        Operation smelt = delivery.route.operations.get(0);
        book.page("mill.furnace", machine(ItemList.Machine_Multi_BlastFurnace))
            .related(garden, colony)
            .circuit(1)
            .inputs(PTSaltRefined.get(dust))
            .outputs(powder, chlorine)
            .line("selector")
            .line("cost", smelt.power, smelt.ticks, delivery.route.energy)
            .line("split", delivery.lot.volume)
            .line("next")
            .end();
    }

    private static int amount(Map<Resource, Long> fluids, String key) {
        return Math.toIntExact(fluids.get(ProcessRoute.fluid("biotech:" + key)));
    }

    private static void colony(GuideBook book, ItemStack colony, Delivery delivery) {
        Operation mix = delivery.route.operations.get(0);
        Operation dissolve = delivery.route.operations.get(1);
        Operation split = delivery.route.operations.get(3);
        ItemStack acid = book.fluid(delivery.liquid());
        ItemStack salt = delivery.item(0);
        ItemStack platinum = delivery.item(1);
        book.page("mill.colony", colony)
            .transfer()
            .related(machine(ItemList.Hatch_Input_LV))
            .inputs(salt, platinum, acid)
            .outputs(salt, platinum, acid)
            .line("action")
            .line("bus", salt.stackSize, platinum.stackSize)
            .line("hatch", delivery.lot.volume)
            .line("next")
            .end();
        book.page("mill.loop", colony)
            .operation()
            .at(0, 0, colony)
            .at(-1, 0, machine(ItemList.Hatch_Input_Bus_LV))
            .at(1, 0, machine(ItemList.Hatch_Output_Bus_LV))
            .at(0, -1, machine(ItemList.Hatch_Input_LV))
            .at(0, 1, machine(ItemList.Hatch_Input_LV))
            .line("sequence")
            .line("cost", delivery.route.ticks, delivery.route.energy)
            .line("return", delivery.lot.volume)
            .line("side")
            .end();
        book.page("mill.mixer", machine(ItemList.Machine_LV_Mixer))
            .related(colony)
            .circuit(3)
            .inputs(Materials.NitricAcid.getCells(1), acid)
            .outputs(
                Materials.Empty.getCells(1),
                book.fluid(AquaRegia.getFluidOrGas(amount(mix.outputs, "aqua_regia"))))
            .line("selector")
            .line("cost", mix.power, mix.ticks, mix.power * mix.ticks)
            .line("cell")
            .line("next")
            .end();
        book.page("mill.dissolve", machine(ItemList.Machine_LV_ChemicalReactor))
            .related(colony)
            .circuit(1)
            .inputs(
                PTMetallicPowder.get(dust),
                book.fluid(AquaRegia.getFluidOrGas(amount(dissolve.inputs, "aqua_regia"))))
            .outputs(
                PTResidue.get(dustTiny),
                book.fluid(PTConcentrate.getFluidOrGas(amount(dissolve.outputs, "concentrate"))))
            .line("selector")
            .line("cost", dissolve.power, dissolve.ticks, dissolve.power * dissolve.ticks)
            .line("residue")
            .line("next")
            .end();
        book.page("mill.separate", machine(ItemList.Machine_Multi_LargeChemicalReactor))
            .related(colony)
            .circuit(1)
            .inputs(
                book.fluid(PTConcentrate.getFluidOrGas(amount(split.inputs, "concentrate"))),
                book.fluid(AmmoniumChloride.getFluidOrGas(amount(split.inputs, "ammonium_chloride"))))
            .outputs(
                salt,
                platinum,
                book.fluid(PDAmmonia.getFluidOrGas(amount(split.outputs, "palladium_ammonia"))),
                book.fluid(Materials.NitrogenDioxide.getGas(amount(split.outputs, "nitrogen_dioxide"))),
                acid)
            .line("selector")
            .line("cost", split.power, split.ticks, split.power * split.ticks)
            .line("side")
            .line("next")
            .end();
    }

    private static void finish(GuideBook book, ItemStack colony, Delivery loop) {
        ItemStack dispatcher = book.part("swarm_dispatcher");
        ItemStack devourer = book.part("platinum_devourer");
        if (loop.error == null) {
            // Nine #1 cycles let both tiny-pile streams pack without leftovers. Show one real recipe per card.
            int cycles = 9;
            GTRecipe salt = PlatinumFinishing.pack(loop, true);
            if (salt != null) {
                int tiny = cycles * loop.item(0).stackSize;
                book.page("mill.salt", machine(ItemList.Machine_LV_Boxinator))
                    .inputs(salt.mInputs[0])
                    .outputs(salt.getOutput(0))
                    .related(
                        machine(ItemList.Schematic_Dust),
                        colony,
                        book.part("platinum_flytrap"),
                        dispatcher,
                        devourer)
                    .line("template")
                    .line("cost", salt.mEUt, salt.mDuration)
                    .line("total", cycles, tiny, tiny / salt.mInputs[0].stackSize)
                    .line("return")
                    .end();
            }
            GTRecipe raw = PlatinumFinishing.pack(loop, false);
            if (raw != null) {
                int tiny = cycles * loop.item(1).stackSize;
                long metal = cycles * loop.route.startup.get(ProcessRoute.item("biotech:metallic_powder"));
                book.page("mill.raw", machine(ItemList.Machine_LV_Boxinator))
                    .inputs(raw.mInputs[0])
                    .outputs(raw.getOutput(0))
                    .related(machine(ItemList.Schematic_Dust), colony, PTMetallicPowder.get(dust), dispatcher, devourer)
                    .line("template")
                    .line("cost", raw.mEUt, raw.mDuration)
                    .line("total", cycles, tiny, tiny / raw.mInputs[0].stackSize)
                    .line("upstream", metal)
                    .end();
            }
        }
        GTRecipe reduce = PlatinumFinishing.reduce();
        if (reduce != null) {
            book.page("mill.reduce", machine(ItemList.Machine_LV_ChemicalReactor))
                .inputs(reduce.mInputs)
                .outputs(reduce.mOutputs)
                .related(colony, dispatcher, devourer)
                .line("selector")
                .line("cost", reduce.mEUt, reduce.mDuration, reduce.mEUt * reduce.mDuration)
                .line("calcium")
                .line("salt")
                .end();
        }
    }

    private static void swarm(GuideBook book) {
        Kit kit = SwarmRecipes.inspect(false);
        if (kit.error != null) return;
        ItemStack dispatcher = book.part("swarm_dispatcher");
        ItemStack devourer = book.part("platinum_devourer");
        ItemStack ingot = SwarmRecipes.ingot();
        ItemStack platinum = PlatinumFinishing.smeltingInput(ingot);
        if (platinum != null) {
            book.page("mill.ingot", new ItemStack(Blocks.furnace))
                .inputs(platinum)
                .outputs(ingot)
                .related(book.part("platinum_colony"), dispatcher, devourer)
                .line("fuel")
                .line("powder")
                .line("pair")
                .line("feed")
                .end();
        }
        book.page("mill.bend", machine(ItemList.Machine_LV_Bender))
            .related(dispatcher, devourer)
            .circuit(1)
            .inputs(ingot)
            .outputs(kit.plate)
            .line("selector")
            .line("cost")
            .line("next")
            .end();
        book.page("mill.turn", machine(ItemList.Machine_LV_Lathe))
            .related(dispatcher, devourer)
            .inputs(ingot)
            .outputs(kit.rod, kit.trim)
            .line("selector")
            .line("cost")
            .line("trim")
            .line("next")
            .end();
        book.page("mill.dispatch", dispatcher)
            .operation()
            .related(devourer, machine(ItemList.Hatch_Input_Bus_LV), machine(ItemList.Hatch_Energy_ZPM))
            .inputs(kit.plate, kit.rod, kit.trim)
            .line("west")
            .line("east")
            .line("north")
            .line("action")
            .end();
        supply(book, dispatcher, devourer, ingot);
        book.page("mill.reserve", dispatcher)
            .operation()
            .related(devourer, new ItemStack(Items.paper), new ItemStack(Items.stick))
            .line("action")
            .line("paper", SwarmRecipes.MAX_KITS)
            .line("cost", SwarmRecipes.reservationEU(1), SwarmRecipes.RESERVATION_TICKS)
            .line("cancel")
            .end();
        book.page("mill.hold", dispatcher)
            .operation()
            .related(devourer)
            .line("check")
            .line("stock")
            .line("leave")
            .line("unload")
            .end();
        int max = SwarmRecipes.MAX_KITS;
        Kit bulk = SwarmRecipes.inspect(true, max);
        if (bulk.error != null) return;
        book.page("mill.receiver", devourer)
            .operation()
            .at(0, -3, machine(ItemList.Hatch_Energy_ZPM))
            .at(-1, -2, machine(ItemList.Hatch_Input_Bus_LV))
            .at(0, -2, dispatcher)
            .at(1, -2, machine(ItemList.Hatch_Input_Bus_LV))
            .at(0, 0, devourer)
            .at(1, 0, machine(ItemList.Hatch_Energy_UV))
            .at(0, 1, machine(ItemList.Hatch_Output_Bus_LV))
            .related(dispatcher, machine(ItemList.Hatch_Energy_UV), machine(ItemList.Hatch_Output_Bus_LV))
            .line("distance")
            .line("power")
            .line("south")
            .line("ports")
            .end();
        book.page("mill.delivery", devourer)
            .transfer()
            .related(dispatcher)
            .inputs(kit.plate, kit.rod, kit.trim)
            .outputs(kit.plate, kit.rod, kit.trim)
            .line("owner")
            .line("count")
            .line("cost", SwarmRecipes.deliveryEU(1))
            .line("retry")
            .end();
        ItemStack shears = new ItemStack(Items.shears);
        book.page("mill.split", devourer)
            .operation()
            .at(0, -3, machine(ItemList.Hatch_Energy_ZPM))
            .at(-1, -2, machine(ItemList.Hatch_Input_Bus_LV))
            .at(0, -2, dispatcher)
            .at(1, -2, machine(ItemList.Hatch_Input_Bus_LV))
            .at(0, -1, machine(ItemList.Hatch_Output_Bus_LV))
            .at(-1, 0, machine(ItemList.Hatch_Output_Bus_LV))
            .at(0, 0, devourer)
            .at(1, 0, machine(ItemList.Hatch_Energy_UV))
            .at(0, 1, machine(ItemList.Hatch_Output_Bus_LV))
            .related(shears)
            .line("metals")
            .line("trim")
            .line("buses")
            .line("feed")
            .end();
        book.page("mill.under", devourer)
            .operation()
            .at(0, -3, machine(ItemList.Hatch_Energy_ZPM))
            .at(-2, -2, machine(ItemList.Machine_LV_Bender))
            .at(-1, -2, machine(ItemList.Hatch_Input_Bus_LV))
            .at(0, -2, dispatcher)
            .at(1, -2, machine(ItemList.Hatch_Input_Bus_LV))
            .at(2, -2, machine(ItemList.Machine_LV_Lathe))
            .at(-1, 0, machine(ItemList.Hatch_Output_Bus_LV))
            .at(0, 0, devourer)
            .at(1, 0, machine(ItemList.Hatch_Energy_UV))
            .at(0, 1, machine(ItemList.Hatch_Output_Bus_LV))
            .voxel(0, 1, -2, machine(ItemList.Hatch_Input_Bus_LV))
            .voxel(0, -1, 0, machine(ItemList.Hatch_Output_Bus_LV))
            .related(shears)
            .line("outlets")
            .line("north")
            .line("space")
            .line("feed")
            .end();
        book.page("mill.shears", devourer)
            .transfer()
            .related(shears, dispatcher)
            .inputs(kit.plate, kit.rod, kit.trim)
            .outputs(kit.plate, kit.rod, kit.trim)
            .line("tool")
            .line("action")
            .line("cost", max, SwarmRecipes.deliveryEU(1))
            .line("blocked")
            .end();
        book.page("mill.pickup", devourer)
            .operation()
            .related(dispatcher)
            .line("hand")
            .line("fixed")
            .line("hatches")
            .line("end")
            .end();
        book.page("mill.bulk", devourer)
            .operation()
            .related(dispatcher)
            .inputs(bulk.plate, bulk.rod, bulk.trim)
            .line("stock", bulk.plate.stackSize, bulk.rod.stackSize, bulk.trim.stackSize)
            .line("reserve", max, SwarmRecipes.reservationEU(max))
            .line("deliver", SwarmRecipes.deliveryEU(max))
            .line("upstream")
            .end();
    }

    private static void supply(GuideBook book, ItemStack dispatcher, ItemStack devourer, ItemStack ingot) {
        if (!GuideBook.exists(ingot)) return;
        ItemStack bender = machine(ItemList.Machine_LV_Bender);
        ItemStack lathe = machine(ItemList.Machine_LV_Lathe);
        ItemStack top = machine(ItemList.Hatch_Input_Bus_LV);
        ItemStack redstone = new ItemStack(Items.redstone);
        book.page("mill.feeders", dispatcher)
            .operation()
            .at(0, -1, machine(ItemList.Hatch_Energy_ZPM))
            .at(-2, 0, bender)
            .at(-1, 0, machine(ItemList.Hatch_Input_Bus_LV))
            .at(0, 0, dispatcher)
            .at(1, 0, machine(ItemList.Hatch_Input_Bus_LV))
            .at(2, 0, lathe)
            .voxel(0, 1, 0, top)
            .voxel(0, 0, 2, devourer)
            .voxel(1, 0, 2, machine(ItemList.Hatch_Energy_UV))
            .voxel(0, 0, 3, machine(ItemList.Hatch_Output_Bus_LV))
            .related(bender, top, lathe)
            .line("top")
            .line("west")
            .line("east")
            .line("power")
            .end();
        book.page("mill.upgrade", dispatcher)
            .operation()
            .related(FeedMachine.BENDER.examples())
            .related(FeedMachine.LATHE.examples())
            .related(devourer)
            .line("machines")
            .line("slow")
            .line("power")
            .line("stock")
            .end();
        book.page("mill.prepare", dispatcher)
            .operation()
            .related(bender, machine(ItemList.Hatch_Energy_ZPM), lathe, redstone)
            .line("circuits")
            .line("empty")
            .line("machines")
            .line("hold")
            .end();
        ItemStack pair = ingot.copy();
        pair.stackSize = 2;
        book.page("mill.feed", dispatcher)
            .transfer()
            .related(redstone, top, bender, lathe, devourer)
            .inputs(pair)
            .outputs(ingot, ingot)
            .line("action", SwarmRecipes.MAX_KITS)
            .line("split")
            .line("keep")
            .line("next")
            .end();
    }
}
