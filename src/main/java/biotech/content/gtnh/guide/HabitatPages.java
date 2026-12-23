package biotech.content.gtnh.guide;

import java.util.Locale;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.EdenCrop;
import biotech.content.gtnh.lunar.LunarCatalog;
import biotech.content.plan.Era;
import biotech.content.plan.HabitatPlan;
import biotech.integrations.cropsnh.Platina;
import gregtech.api.enums.ItemList;

/** Only productions have result slots. Moonlight places the player's own seed into the world. */
final class HabitatPages {

    private HabitatPages() {}

    static void add(GuideBook book) {
        ItemStack chamber = book.part(HabitatPlan.CHAMBER);
        ItemStack cradle = book.part(HabitatPlan.CRADLE);
        ItemStack cathedral = book.part(HabitatPlan.CATHEDRAL);
        book.page("habitat.chamber", chamber)
            .operation()
            .at(0, 0, chamber)
            .voxel(0, -1, 0, ItemList.Hatch_Energy_UHV.get(1))
            .line("study")
            .line("first")
            .line("home")
            .line("hatch")
            .related(book.part("planet_array"), book.part("home_core"))
            .end();
        book.page("habitat.repeat", chamber)
            .inputs(LunarCatalog.silver(), Platina.findLeaf(), new ItemStack(Items.water_bucket))
            .outputs(book.part("moonfruit_silver"), book.part("lunar_essence"))
            .line("hand", HabitatPlan.LIMIT)
            .line("price", Era.UHV.voltage)
            .line("space")
            .line("stop")
            .related(book.part("golden_realm"), cradle)
            .end();
        book.page("habitat.cradle", cradle)
            .operation()
            .at(0, 0, cradle)
            .voxel(0, -1, 0, ItemList.Hatch_Energy_UHV.get(1))
            .line("first")
            .line("crop")
            .line("hatch")
            .line("owner")
            .related(book.part("seed_atlas"), book.part("eden"), book.part("planet_array"))
            .end();
        for (EdenCrop crop : EdenCrop.values()) {
            book.page(
                "habitat." + crop.name()
                    .toLowerCase(Locale.ROOT),
                cradle)
                .inputs(new ItemStack(crop.produce), book.part("lunar_essence"), new ItemStack(Items.water_bucket))
                .outputs(new ItemStack(crop.seed, EdenCrop.PLANTS))
                .line("hand")
                .line("pay", Era.UHV.voltage)
                .line("space", EdenCrop.PLANTS)
                .line("bucket")
                .related(cathedral)
                .end();
        }
        field(book, "habitat.field", cathedral).line("north")
            .line("east")
            .line("light", EdenCrop.LIGHT)
            .line("sky")
            .end();
        book.page("habitat.sow", cathedral)
            .operation()
            .inputs(new ItemStack(Items.wheat_seeds), new ItemStack(Items.carrot), new ItemStack(Items.potato))
            .line("first")
            .line("hand")
            .line("seed")
            .line("cost")
            .related(book.part("seed_atlas"), cradle)
            .end();
        book.page("habitat.phase", cathedral)
            .operation()
            .line("time", HabitatPlan.DUSK, HabitatPlan.DAWN)
            .line("bright", HabitatPlan.sowingLimit(0, HabitatPlan.DUSK, true))
            .line("dim")
            .line("check")
            .end();
        field(book, "habitat.harvest", cathedral).localLayout()
            .at(0, HabitatPlan.BED_NORTH - 1, book.part("solar_field"))
            .voxel(0, -1, HabitatPlan.BED_NORTH, ItemList.Hatch_Energy_HV.get(1))
            .line("scan")
            .line("power", EdenCrop.EU_PER_BED)
            .line("pack", EdenCrop.PLANTS, EdenCrop.FREE_SLOTS)
            .line("collect")
            .end();
    }

    private static GuideBook.Builder field(GuideBook book, String id, ItemStack cathedral) {
        GuideBook.Builder field = book.page(id, cathedral)
            .operation()
            .at(0, 0, cathedral)
            .at(0, HabitatPlan.BED_NORTH, book.part("eden"));
        ItemStack soil = new ItemStack(Blocks.farmland);
        if (GuideBook.exists(soil)) {
            for (int i = 0; i < EdenCrop.PLANTS; i++) {
                field.voxel(HabitatPlan.east(i), -1, HabitatPlan.south(i), soil);
            }
        }
        return field.voxel(HabitatPlan.east(0), 2, HabitatPlan.south(0), new ItemStack(Blocks.glowstone));
    }
}
