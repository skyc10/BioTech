package biotech.platform.gtnh;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.util.FakePlayer;

import biotech.integrations.serverutilities.StudyClaims;

/** Shared server-side checks for live sessions and each individual block touched by a station. */
public final class InteractionAccess {

    private InteractionAccess() {}

    private static boolean present(World world, EntityPlayer player) {
        return world instanceof WorldServer && !world.isRemote
            && world.provider != null
            && !world.captureBlockSnapshots
            && !world.restoringBlockSnapshots
            && player instanceof EntityPlayerMP
            && !(player instanceof FakePlayer)
            && player.worldObj == world
            && player.dimension == world.provider.dimensionId
            && player.isEntityAlive();
    }

    /** Test claim policy before inspecting a neighbour. Never ask a chunk provider to load missing terrain. */
    public static boolean editable(World world, EntityPlayer player, int x, int y, int z) {
        return present(world, player) && player.capabilities.allowEdit
            && StudyClaims.allowed(player.getUniqueID(), player.dimension, x >> 4, z >> 4)
            && world.blockExists(x, y, z)
            && world.canMineBlock(player, x, y, z)
            && player.canPlayerEdit(x, y, z, 1, player.getHeldItem());
    }

    /** Entity.equals compares only a reusable numeric ID. Require the exact session on both lists. */
    public static boolean online(World world, EntityPlayer player) {
        if (!present(world, player)) return false;
        EntityPlayerMP actor = (EntityPlayerMP) player;
        MinecraftServer server = MinecraftServer.getServer();
        return server != null && server.getConfigurationManager() != null
            && DimensionManager.getWorld(world.provider.dimensionId) == world
            && actor.theItemInWorldManager != null
            && actor.theItemInWorldManager.theWorld == world
            && actor.theItemInWorldManager.thisPlayerMP == actor
            && actor.playerNetServerHandler != null
            && actor.playerNetServerHandler.playerEntity == actor
            && world.playerEntities.stream()
                .anyMatch(online -> online == actor)
            && server.getConfigurationManager().playerEntityList.stream()
                .anyMatch(online -> online == actor);
    }
}
