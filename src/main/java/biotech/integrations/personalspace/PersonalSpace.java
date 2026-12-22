package biotech.integrations.personalspace;

import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;

import cpw.mods.fml.common.Loader;

/** PersonalSpace 1.0.42 registers a server configuration for each world, without a dimension owner. */
public final class PersonalSpace {

    private static final String WORLD = "me.eigenraven.personalspace.world.";

    private PersonalSpace() {}

    /** Read the live provider and the matching server registry entry without loading or creating a dimension. */
    public static boolean matches(World world) {
        if (!(world instanceof WorldServer) || world.isRemote
            || world.provider == null
            || world.provider.worldObj != world
            || DimensionManager.getWorld(world.provider.dimensionId) != world
            || !(WORLD + "PersonalWorldProvider").equals(
                world.provider.getClass()
                    .getName()))
            return false;
        try {
            if (!Loader.isModLoaded("personalspace")) return false;
            Class<?> type = Class.forName(WORLD + "DimensionConfig");
            Object registered = type.getMethod("getForDimension", int.class, boolean.class)
                .invoke(null, world.provider.dimensionId, false);
            return type.isInstance(registered) && registered == world.provider.getClass()
                .getMethod("getConfig")
                .invoke(world.provider);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException incompatible) {
            return false;
        }
    }
}
