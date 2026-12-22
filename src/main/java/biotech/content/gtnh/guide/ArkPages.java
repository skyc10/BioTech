package biotech.content.gtnh.guide;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.ark.ArkRecipes;
import biotech.content.gtnh.lunar.LunarCatalog;
import biotech.content.gtnh.lunar.LunarProgram;
import biotech.content.plan.Era;
import biotech.core.genesis.ark.LaunchPad;
import biotech.integrations.cropsnh.Platina;
import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Mods;
import gtPlusPlus.xmod.gregtech.api.enums.GregtechItemList;

/** Late game stations. Registered item samples show the icon, never a valid team or traveller credential. */
final class ArkPages {

    private ArkPages() {}

    static void add(GuideBook book) {
        lunar(book);
        home(book);
        sail(book);
        pad(book);
        launch(book);
        equipment(book);
    }

    /** Existing pack machines and research are references only. The components never drop from the projection. */
    private static void equipment(GuideBook book) {
        book.page("ark.hull", book.part("golden_realm"))
            .operation()
            .related(
                ItemList.Casing_UEV.get(1),
                ItemList.Hull_UEV.get(1),
                book.part("tidal_gate"),
                book.part("black_ocean"),
                book.part("world_devourer"),
                book.part("abyss_stomach"))
            .line("bare")
            .line("wire")
            .line("pbi")
            .line("time")
            .end();

        book.page("ark.assembly", book.part("life_ark"))
            .operation()
            .related(
                GregtechItemList.GT4_Multi_Crafter.get(1),
                ItemList.Hatch_Energy_UXV.get(1),
                ItemList.Electric_Motor_UXV.get(1),
                book.part("genesis_engine"),
                book.part("cosmic_dish"))
            .line("block")
            .line("power")
            .line("choice")
            .line("tank")
            .end();

        ItemStack planck = GameRegistry.findItemStack(Mods.NewHorizonsCoreMod.ID, "PlanckCircuit", 1);
        if (GuideBook.exists(planck)) {
            book.page("ark.planck", book.part("cosmic_dish"))
                .operation()
                .related(ItemList.Field_Generator_UXV.get(1), planck, GregtechItemList.GT4_Multi_Crafter.get(1))
                .line("research")
                .line("chip")
                .line("supply")
                .line("use")
                .end();
        }
    }

    private static void lunar(GuideBook book) {
        book.page("ark.access", book.part("planet_array"))
            .operation()
            .line("click")
            .line("pack")
            .line("hatch")
            .line("below")
            .related(
                book.part("golden_realm"),
                book.part("home_core"),
                book.part("star_loom"),
                book.part("dyson_tree"),
                book.part("myriad_brain"),
                book.part("life_ark"),
                book.part("genesis_engine"),
                book.part("cosmic_dish"))
            .end();

        book.page("ark.samples", book.part("planet_array"))
            .operation()
            .line("pack")
            .line("plain")
            .line("team")
            .line("pass")
            .related(
                book.part("moonfruit_silver"),
                book.part("lunar_essence"),
                book.part("rebuilt_silver"),
                book.part("stellar_fruit"),
                book.part("home_pass"))
            .end();

        book.page("ark.moon", book.part("planet_array"))
            .operation()
            .inputs(LunarCatalog.moonstone(), LunarCatalog.ore())
            .line("site", LunarProgram.MOON_DIMENSION)
            .line("ore")
            .line("click")
            .line("next")
            .end();

        book.page("ark.home", book.part("planet_array"))
            .operation()
            .inputs(LunarCatalog.moonstone(), LunarCatalog.ore())
            .line("site")
            .line("study")
            .line("cost")
            .line("other")
            .related(book.part("home_core"))
            .end();

        book.page("ark.sifter", book.part("planet_array"))
            .operation()
            .line("before")
            .line("proof")
            .line("host")
            .line("plate")
            .related(book.part("platinum_flytrap"))
            .end();

        book.page("ark.survey", book.part("planet_array"))
            .operation()
            .inputs(LunarCatalog.ore(), LunarCatalog.moonstone())
            .line("idle")
            .line("offer")
            .line("confirm")
            .line("cost", LunarProgram.SURVEY_EU)
            .related(book.part("platinum_flytrap"))
            .end();

        book.page("ark.local", book.part("planet_array"))
            .inputs(LunarCatalog.silver(), Platina.findLeaf(), new ItemStack(Items.water_bucket))
            .outputs(book.part("moonfruit_silver"), book.part("lunar_essence"))
            .line("click")
            .line("cost")
            .line("space")
            .line("power", Era.UHV.voltage)
            .end();

        book.page("ark.gold", book.part("golden_realm"))
            .inputs(book.part("moonfruit_silver"), book.part("lunar_essence"), new ItemStack(Items.water_bucket))
            .outputs(book.part("rebuilt_silver"))
            .line("click")
            .line("cost")
            .line("space")
            .line("power", Era.UEV.voltage)
            .end();
    }

    private static void home(GuideBook book) {
        book.page("ark.pass", book.part("home_core"))
            .inputs(new ItemStack(Items.paper))
            .outputs(book.part("home_pass"))
            .line("site")
            .line("click")
            .line("owner")
            .line("replace")
            .end();

        book.page("ark.route", book.part("home_core"))
            .operation()
            .inputs(book.part("home_pass"))
            .line("click")
            .line("map")
            .line("home")
            .line("limit")
            .end();
    }

    private static void sail(GuideBook book) {
        book.page("ark.sail", book.part("star_loom"))
            .operation()
            .line("seed")
            .line("home")
            .line("silver")
            .line("retry")
            .related(book.part("golden_realm"), book.part("seed_atlas"))
            .end();

        book.page("ark.weave", book.part("star_loom"))
            .operation()
            .inputs(book.part("moonfruit_silver"), wires())
            .line("place")
            .line("click")
            .line("cost", ArkRecipes.WIRE)
            .line("power", ArkRecipes.WEAVE)
            .related(book.part("dyson_tree"))
            .end();

        book.page("ark.fruit", book.part("dyson_tree"))
            .inputs(new ItemStack(Items.golden_apple))
            .outputs(book.part("stellar_fruit"))
            .line("when")
            .line("click")
            .line("power", ArkRecipes.GROW)
            .line("owner")
            .related(book.part("star_loom"))
            .end();
    }

    private static void pad(GuideBook book) {
        GuideBook.Builder overview = book.page("ark.layout", book.part("myriad_brain"))
            .operation();
        deck(book, overview, 0, 1);
        overview.line("view")
            .line("north")
            .line("middle")
            .line("south")
            .related(book.part("genesis_engine"))
            .end();

        for (LaunchPad berth : LaunchPad.BERTHS) {
            String name = berthName(berth);
            GuideBook.Builder location = book.page("ark." + name, book.part(name))
                .operation()
                .localLayout();
            deck(book, location, berth.x, berth.z);
            location.line("site")
                .line("neighbor")
                .line("rehearse")
                .line("launch")
                .end();
        }

        book.page("ark.power", book.part("myriad_brain"))
            .operation()
            .line("sail", ArkRecipes.TREE_SECTIONS, ArkRecipes.SECTIONS)
            .line("site")
            .line("main", ArkRecipes.IGNITION)
            .line("backup", ArkRecipes.INSTRUMENTS + ArkRecipes.PUMP)
            .related(book.part("life_ark"))
            .end();

        book.page("ark.book", book.part("myriad_brain"))
            .operation()
            .inputs(new ItemStack(Items.paper), new ItemStack(Items.shears))
            .line("click")
            .line("keep")
            .line("cancel")
            .line("next")
            .related(book.part("life_ark"))
            .end();

        book.page("ark.watch", book.part("myriad_brain"))
            .operation()
            .inputs(new ItemStack(Items.feather))
            .line("when")
            .line("sign")
            .line("deadline", ArkRecipes.SIGN_TICKS)
            .line("solo")
            .end();
    }

    private static void launch(GuideBook book) {
        book.page("ark.history", book.part("akashic_record"))
            .operation()
            .inputs(new ItemStack(Items.book))
            .line("when")
            .line("info")
            .line("click")
            .line("keep")
            .end();

        book.page("ark.budget", book.part("genesis_engine"))
            .operation()
            .line("site")
            .line("click")
            .line("power")
            .line("next")
            .related(book.part("myriad_brain"), book.part("life_ark"))
            .end();

        book.page("ark.launch", book.part("life_ark"))
            .operation()
            .inputs(new ItemStack(Items.flint))
            .line("site")
            .line("power", ArkRecipes.IGNITION)
            .line("click")
            .line("archive", ArkRecipes.SECTIONS)
            .related(book.part("myriad_brain"))
            .end();

        book.page("ark.create", book.part("cosmic_dish"))
            .operation()
            .inputs(book.part("stellar_fruit"))
            .line("when")
            .line("click")
            .line("power", ArkRecipes.CREATION)
            .line("next")
            .related(book.part("life_ark"), book.part("dyson_tree"))
            .end();

        book.page("ark.evolve", book.part("cosmic_dish"))
            .operation()
            .inputs(new ItemStack(Items.redstone))
            .line("click")
            .line("cost")
            .line("rates")
            .line("info")
            .related(book.part("akashic_record"))
            .end();

        book.page("ark.prices", book.part("cosmic_dish"))
            .operation()
            .line("steam", ArkRecipes.COST.steam)
            .line("power", ArkRecipes.COST.electricity)
            .line("storage", ArkRecipes.COST.storage)
            .line("design", ArkRecipes.COST.design)
            .end();
    }

    private static ItemStack wires() {
        ItemStack unit = ArkRecipes.wire();
        if (unit == null || unit.getItem() == null || unit.stackSize != 1) return null;
        ItemStack bundle = unit.copy();
        bundle.stackSize = ArkRecipes.WIRE;
        return bundle;
    }

    private static String berthName(LaunchPad berth) {
        String id = berth.role.id;
        return id.substring(id.indexOf(':') + 1);
    }

    /** Show the ignition layer relative to the selected block. The north gap is air, both hatches are below. */
    private static void deck(GuideBook book, GuideBook.Builder page, int originX, int originZ) {
        page.at(-originX, -originZ, book.part("life_ark"))
            .at(-originX, 1 - originZ, book.part("myriad_brain"));
        for (LaunchPad berth : LaunchPad.BERTHS) {
            page.at(berth.x - originX, berth.z - originZ, book.part(berthName(berth)));
        }
    }
}
