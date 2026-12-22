package biotech.content.gtnh.minerals;

import static net.minecraftforge.common.util.ForgeDirection.DOWN;
import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.NORTH;
import static net.minecraftforge.common.util.ForgeDirection.SOUTH;
import static net.minecraftforge.common.util.ForgeDirection.WEST;

import net.minecraft.item.ItemStack;
import net.minecraftforge.common.util.ForgeDirection;

import gregtech.api.enums.ItemList;

/** Offsets and example blocks shared by physical port checks and the NEI assembly. */
public enum MineralPort {

    STOCK(-1, 0, 0, WEST, ItemList.Hatch_Input_Bus_HV),
    MAIN(1, 0, 0, EAST, ItemList.Hatch_Output_Bus_LV),
    SALT(0, 0, -1, NORTH, ItemList.Hatch_Output_Bus_LV),
    SIDE(0, 0, 1, SOUTH, ItemList.Hatch_Output_Bus_LV),
    SUPPLY(0, 0, -1, NORTH, ItemList.Hatch_Input_HV),
    LIQUID(0, 0, 1, SOUTH, ItemList.Hatch_Output_HV),
    WASTE_IN(0, -1, 0, DOWN, ItemList.Hatch_Input_LV),
    WASTE_OUT(1, -1, 0, DOWN, ItemList.Hatch_Output_LV),
    FEED(1, 0, 0, EAST, ItemList.Machine_EV_Autoclave),
    COLLECT(-1, 0, 0, EAST, ItemList.Machine_EV_Autoclave),
    REACTOR(1, 0, 0, EAST, ItemList.Machine_LV_ChemicalReactor);

    public final int x, y, z;
    public final ForgeDirection face;
    private final ItemList example;

    MineralPort(int x, int y, int z, ForgeDirection face, ItemList example) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.face = face;
        this.example = example;
    }

    public ItemStack stack() {
        return example.hasBeenSet() ? example.get(1) : null;
    }
}
