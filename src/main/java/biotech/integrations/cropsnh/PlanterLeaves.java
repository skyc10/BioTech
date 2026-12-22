package biotech.integrations.cropsnh;

import static java.lang.invoke.MethodType.methodType;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;

import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.interfaces.IItemContainer;

/** Optional CropsNH 2.0.143 world crop. Never create seed NBT or use the permissive seed decoder. */
public final class PlanterLeaves {

    public static final String PRODUCT = "biotech:ferrofern_leaf";
    private static final String ROOT = "com.gtnewhorizon.cropsnh.";
    private static final MethodHandles.Lookup API = MethodHandles.publicLookup();

    private final TileEntity sticks;
    private final MethodHandle harvest;

    private PlanterLeaves(TileEntity sticks, MethodHandle harvest) {
        this.sticks = sticks;
        this.harvest = harvest;
    }

    public static boolean sticks(Block block) {
        return block != null && Loader.isModLoaded("cropsnh")
            && block == GameRegistry.findBlock("cropsnh", "cropSticks");
    }

    public static boolean leaf(ItemStack stack) {
        if (stack == null || stack.stackSize < 1
            || stack.hasTagCompound()
            || stack.getItem() == null
            || stack.getItemDamage() != 27
            || stack.stackSize > stack.getMaxStackSize()
            || !Loader.isModLoaded("cropsnh")) return false;
        try {
            Item found = GameRegistry.findItem("cropsnh", "materialLeaf");
            Class<?> items = Class.forName(ROOT + "api.CropsNHItemList");
            Object entry = invoke(API.findStaticGetter(items, "ferrofernLeaf", items));
            if (found != stack.getItem() || !(entry instanceof IItemContainer)) return false;
            IItemContainer container = (IItemContainer) entry;
            return container.hasBeenSet()
                && ItemStack.areItemStacksEqual(new ItemStack(found, 1, 27), container.get(1));
        } catch (ReflectiveOperationException | LinkageError | RuntimeException incompatible) {
            return false;
        }
    }

    /** Keep the item registry name in the parcel. The current world's numeric binding can change on load. */
    public static NBTTagCompound encode(ItemStack actual) {
        NBTTagCompound stack = actual.writeToNBT(new NBTTagCompound());
        stack.removeTag("id");
        stack.setString("item", Item.itemRegistry.getNameForObject(actual.getItem()));
        return stack;
    }

    public static ItemStack decode(NBTTagCompound saved) {
        if (!"cropsnh:materialLeaf".equals(saved.getString("item")) || !Loader.isModLoaded("cropsnh")) return null;
        Item item = GameRegistry.findItem("cropsnh", "materialLeaf");
        if (item == null) return null;
        NBTTagCompound stack = (NBTTagCompound) saved.copy();
        stack.setShort("id", (short) Item.getIdFromItem(item));
        ItemStack actual = ItemStack.loadItemStackFromNBT(stack);
        return leaf(actual) && saved.equals(encode(actual)) ? actual : null;
    }

    /** The caller checks permission for the plant, soil and subsoil before this adapter examines the tile. */
    public static PlanterLeaves ready(TileEntity tile) {
        if (tile == null || tile.isInvalid() || !Loader.isModLoaded("cropsnh")) return null;
        try {
            Class<?> type = Class.forName(ROOT + "tileentity.TileEntityCropSticks");
            if (tile.getClass() != type || !yes(tile, "hasCrop") || yes(tile, "isSick") || !yes(tile, "isMature"))
                return null;
            Class<?> data = Class.forName(ROOT + "api.ISeedData");
            Class<?> traits = Class.forName(ROOT + "api.ISeedStats");
            Class<?> card = Class.forName(ROOT + "api.ICropCard");
            Object seed = invoke(API.findVirtual(type, "getSeed", methodType(data)), tile);
            Object stats = invoke(API.findVirtual(data, "getStats", methodType(traits)), seed);
            if (!yes(stats, "isAnalyzed")) return null;
            Object crop = invoke(API.findVirtual(data, "getCrop", methodType(card)), seed);
            Class<?> crops = Class.forName(ROOT + "api.CropsNHCrops");
            if (crop == null || crop.getClass() != Class.forName(ROOT + "crops.material.CropFerrofern")
                || crop != invoke(API.findStaticGetter(crops, "Ferrofern", card))
                || !"cropsnh:ferrofern".equals(invoke(API.findVirtual(card, "getId", methodType(String.class)), crop))
                || !(Boolean) invoke(
                    API.findVirtual(type, "isValidSoilForCrop", methodType(boolean.class, card)),
                    tile,
                    crop)
                || !yes(tile, "areGrowthRequirementsMet")
                || !yes(tile, "canHarvest")) return null;

            // Limit this contract to one registered, plain output and at most one stack even with gain bonuses.
            // The real tile rolls its own drop count and resets its own growth exactly once, below.
            Map<?, ?> drops = (Map<?, ?>) invoke(API.findVirtual(card, "getDropTable", methodType(Map.class)), crop);
            if (drops.size() != 1) return null;
            Map.Entry<?, ?> entry = drops.entrySet()
                .iterator()
                .next();
            ItemStack one = (ItemStack) entry.getKey();
            if (!leaf(one) || one.stackSize != 1
                || !Integer.valueOf(10000)
                    .equals(entry.getValue()))
                return null;
            int gain = (Byte) invoke(API.findVirtual(traits, "getGain", methodType(byte.class)), stats);
            if (gain < 1 || gain > 31) return null;
            double rounds = (Double) invoke(
                API.findStatic(type, "getAvgDropRounds", methodType(double.class, card, int.class)),
                crop,
                gain);
            if (!(rounds > 0 && Math.ceil(rounds) * 2 <= Math.min(64, one.getMaxStackSize()))) return null;
            return new PlanterLeaves(tile, API.findVirtual(type, "harvest", methodType(ArrayList.class, double.class)));
        } catch (ReflectiveOperationException | LinkageError | RuntimeException incompatible) {
            return null;
        }
    }

    private static boolean yes(Object receiver, String name) throws ReflectiveOperationException {
        return (Boolean) invoke(API.findVirtual(receiver.getClass(), name, methodType(boolean.class)), receiver);
    }

    // Enumerating ICropCard methods also resolves registerSprites(IIconRegister), absent on a dedicated server.
    private static Object invoke(MethodHandle method, Object... args) throws ReflectiveOperationException {
        try {
            return method.invokeWithArguments(args);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new ReflectiveOperationException(failure);
        }
    }

    /** Only the actual returned items may be handed to the receiver. An empty roll is final. */
    public List<ItemStack> collect() {
        List<ItemStack> received = new ArrayList<>();
        try {
            List<?> drops = (List<?>) invoke(harvest, sticks, 1.0D);
            if (drops != null) {
                for (Object drop : drops) {
                    if (drop instanceof ItemStack && ((ItemStack) drop).stackSize > 0) received.add((ItemStack) drop);
                }
            }
            sticks.markDirty();
            return received;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException incompatible) {
            throw new IllegalStateException("CropsNH harvest failed", incompatible);
        }
    }
}
