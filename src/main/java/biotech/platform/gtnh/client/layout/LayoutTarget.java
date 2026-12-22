package biotech.platform.gtnh.client.layout;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.util.ForgeDirection;

import biotech.content.plan.StructureKit;
import biotech.core.structure.FlytrapShape.Facing;
import biotech.platform.gtnh.Works;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Existing client crosshair hit only. A null requested front means NEI placement, with automatic origin detection. */
@SideOnly(Side.CLIENT)
final class LayoutTarget {

    final int x, y, z;
    final Facing front;

    private LayoutTarget(int x, int y, int z, Facing front) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.front = front;
    }

    static LayoutTarget read(Minecraft mc, StructureKit kit, Facing requested, boolean above) {
        MovingObjectPosition hit = mc.objectMouseOver;
        if (mc.renderViewEntity != mc.thePlayer || mc.playerController == null
            || hit == null
            || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK
            || hit.hitVec == null) return null;
        int x = hit.blockX, y = hit.blockY, z = hit.blockZ;
        int height = mc.theWorld.getActualHeight();
        if (!LayoutScan.inside(x, y, z, height)) return null;
        Vec3 eye = mc.thePlayer.getPosition(1F);
        double reach = Math.min(32, mc.playerController.getBlockReachDistance());
        if (!reachable(x, y, z, hit.hitVec, eye, reach)) return null;
        Chunk chunk = LayoutScan.cached(mc.theWorld, x, z);
        if (chunk == null) return null;
        Block block = chunk.getBlock(x & 15, y, z & 15);
        if (block == null || block == Blocks.air) return null;
        if (requested == null) {
            ItemStack anchor = Works.device(kit.device);
            if (anchor == null) return null;
            boolean body = block == Block.getBlockFromItem(anchor.getItem());
            int meta = chunk.getBlockMetadata(x & 15, y, z & 15);
            return automatic(kit, x, y, z, height, body, meta, anchor.getItemDamage());
        }
        if (above && !LayoutScan.inside(x, y + 1, z, height)) return null;
        return new LayoutTarget(x, above ? y + 1 : y, z, requested);
    }

    static boolean reachable(int x, int y, int z, Vec3 point, Vec3 eye, double reach) {
        return reach > 0 && Math.abs(point.xCoord - x - 0.5) <= 0.5001
            && Math.abs(point.yCoord - y - 0.5) <= 0.5001
            && Math.abs(point.zCoord - z - 0.5) <= 0.5001
            && eye.squareDistanceTo(point) <= (reach + 0.1) * (reach + 0.1);
    }

    static LayoutTarget automatic(StructureKit kit, int x, int y, int z, int height, boolean body, int meta,
        int expected) {
        if (body && kit == StructureKit.T02) {
            ForgeDirection direction = ForgeDirection.getOrientation(meta);
            if (direction.offsetX == 0 && direction.offsetZ == 0) return null;
            return new LayoutTarget(x, y, z, Facing.valueOf(direction.name()));
        }
        int level = body && meta == expected ? y : y + 1;
        return LayoutScan.inside(x, level, z, height) ? new LayoutTarget(x, level, z, Facing.SOUTH) : null;
    }
}
