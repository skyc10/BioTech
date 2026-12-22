package biotech.content.gtnh.guide;

import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.archipelago.MedusaRecipes;
import biotech.content.gtnh.archipelago.PearlRecipes;
import biotech.content.gtnh.archipelago.ReefRecipes;
import biotech.content.gtnh.archipelago.RefitRecipes;
import biotech.content.gtnh.bridge.GraftBeamRecipe;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TierEU;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTUtility;

/** The shore stations route physical goods. Only GT assemblers and the packing transaction create products. */
final class ShorePages {

    private ShorePages() {}

    static void add(GuideBook book) {
        ItemStack medusa = book.part(MedusaRecipes.STATION);
        ItemStack reef = book.part(ReefRecipes.STATION);
        ItemStack beam = book.part(GraftBeamRecipe.STATION);
        ItemStack conch = book.part(RefitRecipes.CONCH);
        ItemStack pearls = book.part("twin_pearls");
        ItemStack dock = book.part(RefitRecipes.DOCK);
        ItemStack input = machine(ItemList.Hatch_Input_Bus_LV);
        ItemStack output = machine(ItemList.Hatch_Output_Bus_LV);

        book.page("shore.access", reef)
            .operation()
            .related(medusa, beam, conch, pearls, dock)
            .line("player")
            .line("permission")
            .line("layout")
            .line("devices")
            .end();
        sorting(book, medusa, reef, beam, input);
        supports(book, beam, conch, input, output);
        sails(book, pearls, dock, input, output);
    }

    private static void sorting(GuideBook book, ItemStack medusa, ItemStack reef, ItemStack beam, ItemStack input) {
        book.page("shore.medusa", machine(ItemList.AssemblingMachineLuV))
            .circuit(1)
            .inputs(
                book.part("ring_window"),
                ItemList.Hull_LuV.get(1),
                ItemList.Robot_Arm_LuV.get(1),
                ItemList.Sensor_LuV.get(1),
                pair(book.part("rib_medusa")),
                solder(book, 4))
            .outputs(medusa)
            .assemblyCost("base", TierEU.RECIPE_LuV, 30 * SECONDS)
            .line("parts")
            .line("next")
            .line("recover")
            .end();
        // Medusa checks the reef and its north bus. The two assemblers are only needed when the reef splits.
        book.page("shore.queue", medusa)
            .operation()
            .at(-1, 0, input)
            .at(0, 0, medusa)
            .at(1, 0, input)
            .at(0, 1, input)
            .at(0, 2, reef)
            .related(new ItemStack(Items.paper))
            .line("place")
            .line("shared")
            .line("sides")
            .line("preview")
            .end();
        book.page("shore.dispatch", medusa)
            .transfer()
            .inputs(ReefRecipes.rods(24), ReefRecipes.rods(8))
            .related(reef, input)
            .line("source")
            .line("reserve")
            .line("send")
            .line("order")
            .end();

        book.page("shore.reef", machine(ItemList.Machine_IV_Assembler))
            .circuit(2)
            .inputs(
                book.part("ring_window"),
                ItemList.Hull_IV.get(1),
                ItemList.Robot_Arm_IV.get(2),
                ItemList.Conveyor_Module_IV.get(2),
                pair(book.part("rib_reef")),
                solder(book, 4))
            .outputs(reef)
            .assemblyCost("base", TierEU.RECIPE_IV, 30 * SECONDS)
            .line("parts")
            .line("next")
            .line("example")
            .end();
        book.page("shore.workshop", reef)
            .operation()
            .at(0, -1, input)
            .at(-1, 0, machine(ItemList.Machine_LV_Assembler))
            .at(0, 0, reef)
            .at(1, 0, machine(ItemList.Machine_HV_Assembler))
            .related(assemblers())
            .line("north")
            .line("sides")
            .line("circuit", ReefRecipes.SELECTOR)
            .line("power")
            .end();
        book.page("shore.split", reef)
            .transfer()
            .inputs(ReefRecipes.rods(24))
            .related(input, medusa)
            .line("stock")
            .line("send")
            .line("batches")
            .line("collect")
            .end();
        book.page("shore.frame", machine(ItemList.Machine_LV_Assembler))
            .circuit(ReefRecipes.SELECTOR)
            .inputs(ReefRecipes.rods(ReefRecipes.RODS))
            .outputs(PearlRecipes.frame())
            .related(reef, beam)
            .related(assemblers())
            .line("circuit", ReefRecipes.SELECTOR)
            .assemblyCost("cost", GTUtility.calculateRecipeEU(Materials.TungstenSteel, 7), 3 * SECONDS + 4)
            .line("collect")
            .line("next")
            .end();
    }

    private static void supports(GuideBook book, ItemStack beam, ItemStack conch, ItemStack input, ItemStack output) {
        book.page("shore.beam", machine(ItemList.AssemblingMachineLuV))
            .circuit(2)
            .inputs(
                book.part("honey_membrane"),
                ItemList.Hull_LuV.get(1),
                ItemList.Conveyor_Module_LuV.get(2),
                ItemList.Sensor_LuV.get(1),
                frames(2),
                solder(book, 4))
            .outputs(beam)
            .assemblyCost("base", TierEU.RECIPE_LuV, 20 * SECONDS)
            .line("parts")
            .line("next")
            .line("dedicated")
            .end();
        book.page("shore.line", beam)
            .operation()
            .at(-1, 0, machine(ItemList.Machine_HV_Assembler))
            .at(0, 0, beam)
            .at(1, 0, input)
            .at(2, 0, conch)
            .at(3, 0, output)
            .related(assemblers())
            .line("machine", ReefRecipes.SELECTOR)
            .line("settings")
            .line("west")
            .line("east")
            .end();
        book.page("shore.supply", beam)
            .transfer()
            .inputs(frames(6))
            .related(conch, input)
            .line("start")
            .line("idle")
            .line("send")
            .line("next")
            .end();
        book.page("shore.refill", beam)
            .transfer()
            .inputs(frames(4), frames(2))
            .related(conch, input)
            .line("target")
            .line("source")
            .line("send")
            .line("reserve")
            .end();

        book.page("shore.conch", machine(ItemList.AssemblingMachineZPM))
            .circuit(4)
            .inputs(
                book.part("ring_window"),
                ItemList.Hull_ZPM.get(1),
                ItemList.Sensor_ZPM.get(1),
                ItemList.Conveyor_Module_ZPM.get(2),
                frames(2),
                solder(book, 6))
            .outputs(conch)
            .assemblyCost("base", TierEU.RECIPE_ZPM, 30 * SECONDS)
            .line("parts")
            .line("next")
            .line("reserve")
            .end();
        book.page("shore.ports", conch)
            .operation()
            .at(-1, 0, input)
            .at(0, 0, conch)
            .at(1, 0, output)
            .line("west")
            .line("east")
            .line("feed")
            .line("lock")
            .end();
        book.page("shore.release", conch)
            .transfer()
            .inputs(frames(4))
            .related(input, output)
            .line("buses")
            .line("west")
            .line("send")
            .line("collect")
            .end();
    }

    private static void sails(GuideBook book, ItemStack pearls, ItemStack dock, ItemStack input, ItemStack output) {
        ItemStack uv = machine(ItemList.AssemblingMachineUV);
        book.page("shore.pearls", uv)
            .circuit(22)
            .inputs(
                ItemList.Hull_UV.get(1),
                ItemList.Robot_Arm_UV.get(2),
                ItemList.Sensor_UV.get(2),
                frames(2),
                solder(book, 8))
            .outputs(pearls)
            .assemblyCost("base", TierEU.RECIPE_UV, 40 * SECONDS)
            .line("parts")
            .line("next")
            .line("panels")
            .end();
        ItemStack foil = GTOreDictUnificator.get(OrePrefixes.foil, Materials.Platinum, 8);
        ItemStack wire = GTOreDictUnificator.get(OrePrefixes.wireGt01, Materials.Gold, 4);
        ItemStack left = PearlRecipes.sail(false);
        ItemStack right = PearlRecipes.sail(true);
        book.page("shore.left", uv)
            .circuit(23)
            .inputs(foil, wire, solder(book, 1))
            .outputs(left)
            .related(pearls)
            .assemblyCost("base", TierEU.RECIPE_UV, 10 * SECONDS)
            .line("parts")
            .line("next")
            .end();
        book.page("shore.right", uv)
            .circuit(24)
            .inputs(foil, wire, solder(book, 1))
            .outputs(right)
            .related(pearls)
            .assemblyCost("base", TierEU.RECIPE_UV, 10 * SECONDS)
            .line("parts")
            .line("next")
            .end();

        // Item + metadata index only. The server writes the manifest from the player's actual four pieces.
        ItemStack kit = PearlRecipes.shell();
        book.page("shore.pack", pearls)
            .operation()
            .inputs(left, right, frames(PearlRecipes.KIT.braces))
            .outputs(kit)
            .line("carry")
            .line("use")
            .line("manifest")
            .line("next")
            .end();
        book.page("shore.unpack", pearls)
            .transfer()
            .inputs(kit)
            .line("use")
            .line("return")
            .line("tags")
            .end();
        book.page("shore.dock", machine(ItemList.AssemblingMachineUHV))
            .circuit(5)
            .inputs(
                pearls,
                ItemList.Hull_MAX.get(1),
                ItemList.Robot_Arm_UHV.get(2),
                ItemList.Sensor_UHV.get(1),
                solder(book, 8))
            .outputs(dock)
            .assemblyCost("base", TierEU.RECIPE_UHV, 40 * SECONDS)
            .line("parts")
            .line("next")
            .line("names")
            .end();
        book.page("shore.berth", dock)
            .operation()
            .at(0, -1, input)
            .at(-1, 0, input)
            .at(0, 0, dock)
            .at(1, 0, output)
            .related(pearls)
            .line("west")
            .line("north")
            .line("slot")
            .line("east")
            .end();
        book.page("shore.refit", dock)
            .transfer()
            .inputs(kit, kit)
            .related(input, output)
            .line("check")
            .line("install")
            .line("return")
            .line("limit")
            .end();
    }

    private static ItemStack machine(ItemList assembler) {
        return assembler.hasBeenSet() ? assembler.get(1) : null;
    }

    private static ItemStack[] assemblers() {
        return new ItemStack[] { machine(ItemList.Machine_LV_Assembler), machine(ItemList.Machine_MV_Assembler),
            machine(ItemList.Machine_HV_Assembler), machine(ItemList.Machine_EV_Assembler),
            machine(ItemList.Machine_IV_Assembler) };
    }

    private static ItemStack solder(GuideBook book, int ingots) {
        return book.fluid(Materials.SolderingAlloy.getMolten(ingots * INGOTS));
    }

    private static ItemStack frames(long count) {
        return GTOreDictUnificator.get(OrePrefixes.frameGt, Materials.TungstenSteel, count);
    }

    private static ItemStack pair(ItemStack part) {
        if (part == null) return null;
        ItemStack copy = part.copy();
        copy.stackSize = 2;
        return copy;
    }
}
