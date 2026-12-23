package biotech.integrations.cropsnh;

import net.minecraftforge.common.BiomeDictionary.Type;

import biotech.platform.gtnh.farm.Ambervine;
import biotech.platform.gtnh.farm.LanternMoss;
import biotech.platform.gtnh.farm.SaltReed;
import biotech.platform.gtnh.farm.Silverthread;

/** Kept as the integration entrypoint used by BioTech's post-init hook. */
public final class SilverthreadCard {

    private SilverthreadCard() {}

    public static void install() {
        WildCropCard.install(Silverthread.plant, Type.RIVER, Type.WET);
        WildCropCard.install(Ambervine.plant, Type.FOREST);
        WildCropCard.install(LanternMoss.plant, Type.WET);
        WildCropCard.install(SaltReed.plant, Type.BEACH);

    }
}
