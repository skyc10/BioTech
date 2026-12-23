package biotech.integrations.cropsnh;

import java.awt.Color;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.common.BiomeDictionary.Type;

import com.gtnewhorizon.cropsnh.api.ICropStickTile;
import com.gtnewhorizon.cropsnh.crops.abstracts.NHCropCard;
import com.gtnewhorizon.cropsnh.farming.registries.CropRegistry;
import com.gtnewhorizon.cropsnh.farming.requirements.growth.MaxLightLevelGrowthRequirement;
import com.gtnewhorizon.cropsnh.farming.requirements.growth.MinLightLevelGrowthRequirement;

import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.farm.FieldNotes;
import biotech.platform.gtnh.farm.WildPlant;

/** One native CropsNH card per first-chapter plant. The card never owns growth or inventory state. */
public final class WildCropCard extends NHCropCard {

    private final WildPlant plant;

    private WildCropCard(WildPlant plant, Type... liked) {
        super(
            plant.slug,
            new Color(
                plant.habitat == WildPlant.Habitat.WOOD ? 0x664327
                    : plant.habitat == WildPlant.Habitat.COAST ? 0x94763b : 0x336755),
            new Color(plant.luminous ? 0x62efde : plant.habitat == WildPlant.Habitat.WOOD ? 0xffae38 : 0xd5f3ed));
        this.plant = plant;
        if (plant.luminous) addGrowthRequirement(new MaxLightLevelGrowthRequirement(12));
        else if (plant.habitat != WildPlant.Habitat.BANK)
            addGrowthRequirement(new MinLightLevelGrowthRequirement(plant.matureLight));
        addAlternateSeed(new ItemStack(plant.seed));
        addDrop(new ItemStack(plant.product, plant.productCount), 10000);
        addLikedBiomes(liked);
    }

    @Override
    public String getCreator() {
        return "BioTech";
    }

    @Override
    public String getUnlocalizedName() {
        return "tile.biotech." + plant.slug + ".name";
    }

    @Override
    protected String getBaseTexturePath() {
        return "biotech:crops/" + plant.slug + (plant.habitat == WildPlant.Habitat.WOOD ? "_rack/" : "/");
    }

    @Override
    public int getGrowthDuration() {
        return plant.slug.equals("lantern_moss") ? 700 : 900;
    }

    @Override
    public boolean onRightClick(ICropStickTile tile, EntityPlayer player) {
        if (player.getHeldItem() != null || !tile.getSeed()
            .getStats()
            .isAnalyzed()) return false;
        if (!(tile instanceof TileEntity)) return false;
        TileEntity te = (TileEntity) tile;
        if (!InteractionAccess.online(te.getWorldObj(), player)
            || !InteractionAccess.editable(te.getWorldObj(), player, te.xCoord, te.yCoord, te.zCoord)
            || player.getDistanceSq(te.xCoord + 0.5, te.yCoord + 0.5, te.zCoord + 0.5) > 64
            || player.openContainer != player.inventoryContainer) return true;
        FieldNotes.note(player, plant.species, FieldNotes.RACK);
        if (!tile.isMature()) return false;
        if (tile.doPlayerHarvest(player, false)) FieldNotes.note(player, plant.species, FieldNotes.CYCLE);
        return true;
    }

    public static void install(WildPlant plant, Type... liked) {
        CropRegistry.instance.register(new WildCropCard(plant, liked));
    }
}
