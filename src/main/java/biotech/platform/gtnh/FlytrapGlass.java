package biotech.platform.gtnh;

import net.minecraft.block.BlockBreakable;
import net.minecraft.block.material.Material;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

final class FlytrapGlass extends BlockBreakable {

    FlytrapGlass() {
        super("biotech:flytrap_glass", Material.glass, false);
        setStepSound(soundTypeGlass);
    }

    @Override
    public boolean renderAsNormalBlock() {
        return false;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public int getRenderBlockPass() {
        return 1;
    }
}
