package biotech.platform.gtnh.client;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

import net.minecraft.util.IIcon;
import net.minecraftforge.client.event.TextureStitchEvent;

import biotech.content.plan.ProjectCatalog;
import biotech.content.plan.ProjectCatalog.Part;
import biotech.content.plan.ProjectCatalog.Style;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** All atlas registration stays on the client and is repeated on resource pack changes. */
@SideOnly(Side.CLIENT)
public final class WorkIcons {

    private static final Map<String, IIcon[]> SPRITES = new HashMap<>();
    private final ProjectCatalog catalog;

    public WorkIcons(ProjectCatalog catalog) {
        this.catalog = catalog;
    }

    @SubscribeEvent
    public void stitch(TextureStitchEvent.Pre event) {
        if (event == null || event.map == null || event.map.getTextureType() != 0) return;
        SPRITES.clear();
        Map<String, IIcon> housing = new HashMap<>();
        Function<String, IIcon> register = key -> event.map.registerIcon("biotech:housing/" + key);
        for (Part part : catalog.parts()) {
            IIcon front = event.map.registerIcon(part.texture());
            String top = part.style == Style.CONSOLE && !part.marker() ? lid(part.name) : null;
            if (top == null) {
                SPRITES.put(part.id, new IIcon[] { front });
                continue;
            }

            // Vanilla face order is down, up, north, south, west, east. Both signs keep the original atlas ID.
            IIcon base = housing.computeIfAbsent("base", register);
            IIcon cap = housing.computeIfAbsent(top, register);
            IIcon side = housing.computeIfAbsent(part.bank, register);
            SPRITES.put(part.id, new IIcon[] { base, cap, front, front, side, side });
        }
    }

    public static IIcon sprite(Part part) {
        return sprite(part, 3);
    }

    public static IIcon sprite(Part part, int side) {
        IIcon[] faces = part == null ? null : SPRITES.get(part.id);
        if (faces == null) return null;
        if (faces.length == 1) return faces[0];
        return side >= 0 && side < faces.length && faces[side] != null ? faces[side] : faces[3];
    }

    /** Each lid occurs at most once per side-panel family. Unknown stations keep their original art. */
    private static String lid(String key) {
        switch (key) {
            case "nursery":
            case "eden":
            case "parasite_nest":
            case "starlit_garden":
            case "bud_wall":
                return "nursery";
            case "naquadah_vine":
            case "world_tree":
            case "city_tree":
            case "gaia_cradle":
            case "root_tile":
                return "veins";
            case "seed_atlas":
            case "mendel_lab":
            case "lunar_chamber":
            case "planet_array":
            case "classic_towers":
            case "graft_bed":
            case "world_kidney":
                return "specimen";
            case "nameplate_bench":
            case "nesting_desk":
            case "amber_sea":
            case "spine_foundry":
            case "molting_wall":
                return "press";
            case "eve_habitat":
            case "echo_theatre":
            case "all_seeing_eye":
            case "home_core":
            case "thousand_eyes":
            case "ring_window":
                return "visor";
            case "living_distiller":
            case "living_refinery":
            case "platinum_devourer":
            case "black_ocean":
            case "honey_membrane":
                return "vats";
            case "mineral_gills":
            case "metal_garden":
            case "gaia_minerals":
            case "world_devourer":
                return "sieve";
            case "mechanical_hive":
            case "cognition_sea":
            case "worker_nest":
                return "hive";
            case "synapse":
            case "swarm_dispatcher":
            case "myriad_brain":
            case "district_port":
            case "district_sign":
                return "circuit";
            case "life_index":
            case "neuro_cad":
            case "neural_matrix":
            case "akashic_record":
            case "tool_wall":
                return "blueprint";
            case "museum":
            case "living_assembler":
            case "parts_line":
            case "season_valve":
                return "bearing";
            case "hanging_gardens":
            case "tidal_lung":
            case "twin_pearls":
            case "dual_chamber":
                return "tanks";
            case "neural_etcher":
            case "leviathan_heart":
            case "genesis_engine":
            case "black_start":
                return "coil";
            case "coral_reef":
            case "echo_conch":
            case "corona_fall":
            case "stellar_ranch":
            case "tide_wharf":
                return "reef";
            case "solar_field":
            case "sunflower_array":
            case "golden_realm":
            case "dyson_tree":
            case "eternal_corona":
            case "flower_rack":
                return "mirror";
            case "lunar_cathedral":
            case "colored_window":
            case "tidal_gate":
            case "cosmic_womb":
            case "prism_bench":
                return "prism";
            case "sky_medusa":
            case "leviathan_dock":
            case "life_ark":
            case "graft_beam":
                return "berth";
            case "sky_ring":
            case "time_garden":
            case "world_serpent":
            case "watch_eye":
                return "orrery";
            case "star_loom":
            case "babel_vine":
            case "return_gallery":
                return "spool";
            case "sprout_pot":
            case "digester":
            case "platinum_colony":
            case "abyss_stomach":
            case "cosmic_dish":
            case "storage_chamber":
            case "clean_pool":
                return "dish";
            default:
                return null;
        }
    }
}
