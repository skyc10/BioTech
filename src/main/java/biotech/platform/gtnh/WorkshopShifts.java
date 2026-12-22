package biotech.platform.gtnh;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

import biotech.core.industry.gallery.GallerySpan;
import biotech.core.industry.water.WaterLayout;
import biotech.platform.gtnh.canopy.CanopyStation;
import biotech.platform.gtnh.fabrication.FabricationStation;
import biotech.platform.gtnh.foundry.FoundryStation;
import biotech.platform.gtnh.gallery.GalleryStation;
import biotech.platform.gtnh.machine.AttendedJob;
import biotech.platform.gtnh.machine.ShiftManager;
import biotech.platform.gtnh.minerals.MineralStation;
import biotech.platform.gtnh.neural.NeuralStation;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.platform.gtnh.refinery.RefineryStation;
import biotech.platform.gtnh.street.SplitStation;
import biotech.platform.gtnh.water.WaterStation;

/** Both the service desk and its NEI directory consume the same explicit set of permitted operations. */
public final class WorkshopShifts {

    private static final Map<String, AttendedJob.Factory> TASKS;
    static {
        Map<String, AttendedJob.Factory> tasks = new LinkedHashMap<>();
        tasks.put("sunflower_array", CanopyStation::prepare);
        tasks.put("living_refinery", RefineryStation::prepare);
        tasks.put("black_ocean", RefineryStation::prepare);
        tasks.put("naquadah_vine", MineralStation::prepare);
        tasks.put("parasite_nest", MineralStation::prepare);
        tasks.put("gaia_minerals", MineralStation::prepare);
        tasks.put("world_devourer", MineralStation::prepare);
        tasks.put("abyss_stomach", MineralStation::prepare);
        tasks.put("mechanical_hive", NeuralStation::prepare);
        tasks.put("living_assembler", FabricationStation::prepare);
        tasks.put("parts_line", FabricationStation::prepare);
        tasks.put("neural_etcher", FabricationStation::prepare);
        tasks.put("neural_matrix", FabricationStation::prepare);
        tasks.put("amber_sea", FoundryStation::prepare);
        tasks.put("spine_foundry", FoundryStation::prepare);
        tasks.put("worker_nest", SplitStation::prepare);
        tasks.put("prism_bench", SplitStation::prepare);
        tasks.put("graft_bed", SplitStation::prepare);
        tasks.put("return_gallery", GalleryStation::prepare);
        tasks.put("clean_pool", WaterStation::prepare);
        tasks.put("world_kidney", WaterStation::prepare);
        TASKS = Collections.unmodifiableMap(tasks);
    }

    private WorkshopShifts() {}

    public static Set<String> stations() {
        return TASKS.keySet();
    }

    /** Replacing a linked metadata-only station in the same tick must also end its operator's shift. */
    public static boolean dependsOn(String name, int dx, int dy, int dz) {
        if (dx == 0 && dy == 0 && dz == 0) return true;
        if ("world_kidney".equals(name)) {
            for (WaterLayout.Cell cell : WaterLayout.KIDNEY) {
                if (cell.part == WaterLayout.Part.POOL && cell.x == dx && cell.y == dy && cell.z == dz) return true;
            }
        } else if ("return_gallery".equals(name)) {
            for (GallerySpan.Cell cell : GallerySpan.COLONY) {
                if (cell.part == GallerySpan.Part.COLONY && cell.x == dx && cell.y == dy && cell.z == dz) return true;
            }
        }
        return false;
    }

    static boolean request(String name, World world, int x, int y, int z, EntityPlayer actor, UUID team,
        FlytrapLedger ledger) {
        ItemStack held = actor.getHeldItem();
        return held != null && held.getItem() == Item.getItemFromBlock(Blocks.redstone_torch)
            && ShiftManager.toggle(name, world, x, y, z, actor, team, ledger, TASKS.get(name));
    }
}
