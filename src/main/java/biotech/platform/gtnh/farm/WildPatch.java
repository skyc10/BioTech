package biotech.platform.gtnh.farm;

import java.util.Random;

import net.minecraft.block.material.Material;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraftforge.common.BiomeDictionary;
import net.minecraftforge.common.util.ForgeDirection;

import biotech.platform.gtnh.farm.WildPlant.Habitat;
import cpw.mods.fml.common.IWorldGenerator;

/** One local cluster per successful population. No retrogen, underground ore search or terrain loads. */
final class WildPatch implements IWorldGenerator {

    private final WildPlant plant;

    WildPatch(WildPlant plant) {
        this.plant = plant;
    }

    @Override
    public void generate(Random random, int chunkX, int chunkZ, World w, IChunkProvider generator,
        IChunkProvider provider) {
        if (w.provider.dimensionId != 0) return;
        // FML resets every generator to the same chunk seed. Keep the four rolls independent.
        Habitat h = plant.habitat;
        random = new Random(random.nextLong() ^ plant.species.hashCode());
        if (random.nextInt(3) != 0) return;
        int ox = chunkX * 16 + 8, oz = chunkZ * 16 + 8;
        for (int n = 0; n < 16; n++) {
            int x = ox + 2 + random.nextInt(12), z = oz + 2 + random.nextInt(12);
            if (!w.blockExists(x, 64, z)) continue;
            BiomeGenBase biome = w.getBiomeGenForCoords(x, z);
            int top = w.getHeightValue(x, z);
            if (h == Habitat.CAVE) {
                for (int y = Math.min(56, top - 5); y >= 10; y--) {
                    if (w.getBlock(x, y, z)
                        .getMaterial() != Material.water) continue;
                    if (cluster(w, random, x, y + 1, z)) return;
                    break;
                }
            } else if (h == Habitat.WOOD) {
                if (!BiomeDictionary.isBiomeOfType(biome, BiomeDictionary.Type.FOREST)) continue;
                for (int y = Math.min(top, 253); y > Math.max(top - 16, 1); y--) {
                    if (!w.getBlock(x, y, z)
                        .isWood(w, x, y, z)) continue;
                    boolean canopy = false;
                    for (int j = y + 1; j <= Math.min(y + 8, 255); j++) {
                        if (w.getBlock(x, j, z)
                            .isLeaves(w, x, j, z)) {
                            canopy = true;
                            break;
                        }
                    }
                    if (!canopy) continue;
                    int first = random.nextInt(4), count = 0;
                    for (int i = 0; i < 4 && count < 2; i++) {
                        int face = (first + i) % 4;
                        ForgeDirection d = ForgeDirection.getOrientation(2 + face);
                        if (place(w, x + d.offsetX, y, z + d.offsetZ, face << 2, count)) count++;
                    }
                    if (count > 0) return;
                }
            } else {
                if (h == Habitat.COAST && !BiomeDictionary.isBiomeOfType(biome, BiomeDictionary.Type.BEACH)
                    && !BiomeDictionary.isBiomeOfType(biome, BiomeDictionary.Type.OCEAN)) continue;
                if (h == Habitat.BANK && biome.getFloatRainfall() < 0.4F
                    && !BiomeDictionary.isBiomeOfType(biome, BiomeDictionary.Type.RIVER)) continue;
                if (cluster(w, random, x, top, z)) return;
            }
        }
    }

    private boolean cluster(World w, Random random, int x, int y, int z) {
        int count = 0;
        for (int n = 0; n < 10 && count < 3; n++) {
            int i = x + random.nextInt(5) - 2, k = z + random.nextInt(5) - 2;
            if (!w.blockExists(i, 64, k)) continue;
            int j = plant.luminous ? y - random.nextInt(2) : w.getHeightValue(i, k);
            if (place(w, i, j, k, 0, count)) count++;
        }
        return count > 0;
    }

    private boolean place(World w, int x, int y, int z, int meta, int count) {
        if (y < 2 || y > 254 || !w.blockExists(x, y, z) || !w.isAirBlock(x, y, z) || !plant.support(w, x, y, z, meta))
            return false;
        if (plant.habitat == Habitat.BANK && w.getBlock(x, y - 1, z) == Blocks.farmland) return false;
        if (plant.luminous && (w.getBlock(x, y - 1, z) != Blocks.stone || w.canBlockSeeTheSky(x, y, z)
            || w.getBlockLightValue(x, y, z) > 12)) return false;
        return plant.wet(w, x, y, z) && w.setBlock(x, y, z, plant, meta | (count == 0 ? 3 : count), 2);
    }
}
