package biotech.integrations.serverutilities;

import java.lang.reflect.Method;
import java.util.UUID;

import cpw.mods.fml.common.Loader;

/** ServerUtilities 2.5.12. Check claim policy before any world read, without firing simulated player events. */
public final class StudyClaims {

    private StudyClaims() {}

    public static boolean allowed(UUID viewer, int dimension, int chunkX, int chunkZ) {
        if (!Loader.isModLoaded("serverutilities")) return true;
        try {
            Object world = Class.forName("serverutils.ServerUtilitiesConfig")
                .getField("world")
                .get(null);
            if (!world.getClass()
                .getField("chunk_claiming")
                .getBoolean(world)) return true;
            Class<?> claims = Class.forName("serverutils.data.ClaimedChunks");
            if (!Boolean.TRUE.equals(
                claims.getMethod("isActive")
                    .invoke(null)))
                return false;
            Class<?> position = Class.forName("serverutils.lib.math.ChunkDimPos");
            Object key = position.getConstructor(int.class, int.class, int.class)
                .newInstance(chunkX, chunkZ, dimension);
            Object manager = claims.getField("instance")
                .get(null);
            Object claim = claims.getMethod("getChunk", position)
                .invoke(manager, key);
            if (claim == null) return true;
            Class<?> chunk = claim.getClass();
            if (!Boolean.FALSE.equals(
                chunk.getMethod("isInvalid")
                    .invoke(claim)))
                return false;

            // blockBlockEditing / blockBlockInteractions read a block before consulting the claim.
            // Instead require both team status checks directly, even for an operator with a bypass permission.
            Class<?> universe = Class.forName("serverutils.lib.data.Universe");
            Object player = universe.getMethod("getPlayer", UUID.class)
                .invoke(
                    universe.getMethod("get")
                        .invoke(null),
                    viewer);
            if (player == null) return false;
            Object team = chunk.getMethod("getTeam")
                .invoke(claim);
            Object data = chunk.getMethod("getData")
                .invoke(claim);
            Method status = team.getClass()
                .getMethod(
                    "hasStatus",
                    Class.forName("serverutils.lib.data.ForgePlayer"),
                    Class.forName("serverutils.lib.EnumTeamStatus"));
            Object edit = data.getClass()
                .getMethod("getEditBlocksStatus")
                .invoke(data);
            Object interact = data.getClass()
                .getMethod("getInteractWithBlocksStatus")
                .invoke(data);
            return Boolean.TRUE.equals(status.invoke(team, player, edit))
                && Boolean.TRUE.equals(status.invoke(team, player, interact));
        } catch (ReflectiveOperationException | LinkageError | RuntimeException incompatible) {
            return false;
        }
    }
}
