package biotech.content.plan;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Browsing order only. A recommendation is neither a crafting ingredient nor a progression gate. */
public final class WorkshopPaths {

    public static final List<Path> ALL = Collections.unmodifiableList(
        Arrays.asList(
            new Path("seed", true, "seed_atlas", "sprout_pot", "nursery", "eden"),
            new Path(
                "salt",
                true,
                "platinum_flytrap",
                "metal_garden",
                "platinum_colony",
                "swarm_dispatcher",
                "platinum_devourer"),
            new Path("moon", true, "planet_array", "golden_realm", "star_loom", "dyson_tree"),
            new Path("launch", true, "myriad_brain", "life_ark", "cosmic_dish"),
            new Path("journal", false, "eve_habitat", "life_index", "nameplate_bench", "museum", "akashic_record"),
            new Path("orchard", false, "eden", "solar_field", "sunflower_array", "hanging_gardens", "city_tree"),
            new Path("harvest", false, "mendel_lab", "world_tree", "digester", "lunar_cathedral", "gaia_cradle"),
            new Path("adapt", false, "nameplate_bench", "mineral_gills", "platinum_flytrap", "echo_theatre"),
            new Path("build", false, "nesting_desk", "construction_terminal", "industrial_nursery"),
            new Path("facade", false, "amber_sea", "spine_foundry", "colored_window", "construction_terminal"),
            new Path("corridor", false, "root_tile", "bud_wall", "corridor_station", "honey_membrane", "ring_window"),
            new Path("retrofit", false, "tool_wall", "season_valve", "graft_beam", "molting_wall"),
            new Path("neural", false, "corridor_station", "synapse", "neuro_cad", "mechanical_hive", "all_seeing_eye"),
            new Path("process", false, "crystal_bench", "twin_lotus"),
            new Path("chips", false, "living_assembler", "parts_line", "neural_etcher", "neural_matrix"),
            new Path("fuel", false, "living_distiller", "living_refinery", "black_ocean"),
            new Path(
                "ore",
                false,
                "gaia_minerals",
                "naquadah_vine",
                "parasite_nest",
                "world_devourer",
                "abyss_stomach"),
            new Path(
                "power",
                false,
                "tidal_backplane",
                "district_port",
                "black_start",
                "storage_chamber",
                "dual_chamber",
                "tidal_lung"),
            new Path("speed", false, "platinum_flytrap", "resonance_hub", "leviathan_heart", "time_garden"),
            new Path(
                "dock",
                false,
                "sky_medusa",
                "coral_reef",
                "echo_conch",
                "twin_pearls",
                "leviathan_dock",
                "tidal_gate"),
            new Path("home", false, "home_core", "planet_array", "lunar_chamber", "gaia_cradle"),
            new Path(
                "berths",
                false,
                "world_serpent",
                "babel_vine",
                "stellar_ranch",
                "thousand_eyes",
                "eternal_corona",
                "cosmic_womb"),
            new Path(
                "charge",
                false,
                "dyson_tree",
                "corona_fall",
                "starlit_garden",
                "sky_ring",
                "cognition_sea",
                "genesis_engine"),
            new Path(
                "reserve",
                false,
                "classic_towers",
                "tidal_lung",
                "black_start",
                "genesis_engine",
                "akashic_record"),
            new Path(
                "street",
                false,
                "graft_bed",
                "worker_nest",
                "prism_bench",
                "tide_wharf",
                "watch_eye",
                "district_sign"),
            new Path(
                "loop",
                false,
                "platinum_flytrap",
                "flower_rack",
                "metal_garden",
                "platinum_colony",
                "return_gallery"),
            new Path("water", false, "clean_pool", "world_kidney", "crystal_bench")));

    private WorkshopPaths() {}

    public static final class Path {

        public final String key;
        public final boolean main;
        public final List<String> devices;

        private Path(String key, boolean main, String... devices) {
            this.key = key;
            this.main = main;
            this.devices = Collections.unmodifiableList(Arrays.asList(devices));
        }
    }
}
