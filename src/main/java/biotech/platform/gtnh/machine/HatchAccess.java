package biotech.platform.gtnh.machine;

import biotech.platform.gtnh.construction.SitePorts;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/** A disabled hatch or construction endpoint cannot also serve an ordinary machine. Check again on cached use. */
public final class HatchAccess {

    private HatchAccess() {}

    public static boolean available(IGregTechTileEntity hatch) {
        return hatch != null && hatch.canAccessData()
            && hatch.isAllowedToWork()
            && !SitePorts.locked(hatch.getWorld(), hatch.getXCoord(), hatch.getYCoord(), hatch.getZCoord());
    }
}
