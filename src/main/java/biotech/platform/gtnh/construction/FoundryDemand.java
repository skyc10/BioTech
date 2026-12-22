package biotech.platform.gtnh.construction;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.common.util.ForgeDirection;

import biotech.presentation.construction.NestingView;
import biotech.presentation.construction.NestingView.Advice;

/** A read-only bridge to the nesting desk's shopping list. The delivery bus must be immediately west of this tile. */
public final class FoundryDemand {

    private FoundryDemand() {}

    public static long revision(SiteTile site, EntityPlayerMP owner) {
        return site == null ? -1 : site.supplyRevision(owner);
    }

    public static NestingView preview(SiteTile site, EntityPlayerMP owner) {
        if (site == null || !site.authorized(owner, true)
            || site.protectedOrder()
            || (site.getBlockMetadata() & 7) != ForgeDirection.SOUTH.ordinal()) return null;
        NestingView bill = site.estimate(owner);
        if (bill.estimate == null || bill.advice != Advice.PREVIEW && bill.advice != Advice.POWER
            || site.protectedOrder()
            || !site.authorized(owner, true)) return null;
        return bill;
    }
}
