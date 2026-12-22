package biotech.content.gtnh.lunar;

import java.util.UUID;
import java.util.function.Function;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import biotech.content.gtnh.WorkbenchRecipe;
import biotech.content.plan.Era;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.StoneType;
import gregtech.common.blocks.GTBlockOre;
import gregtech.common.ores.GTOreAdapter;
import gregtech.common.ores.OreInfo;

/** Exact GTNH 2.9.3 mappings. Keep the two silver samples out of GT's ore dictionary and material recipes. */
public final class LunarCatalog {

    public enum Sample {

        LOCAL("moonfruit_silver"),
        ESSENCE("lunar_essence"),
        REBUILT("rebuilt_silver");

        private final String key;
        private Item item;

        Sample(String key) {
            this.key = key;
        }

        private void register() {
            item = new Item().setMaxStackSize(1)
                .setUnlocalizedName("biotech." + key)
                .setTextureName("biotech:" + key);
            GameRegistry.registerItem(item, key);
        }

        public ItemStack stack(UUID owner) {
            if (owner == null || item == null) return null;
            ItemStack stack = new ItemStack(item);
            NBTTagCompound tag = new NBTTagCompound();
            tag.setInteger("version", 1);
            tag.setString("team", owner.toString());
            stack.setTagCompound(tag);
            return stack;
        }

        public boolean matches(ItemStack stack, UUID owner) {
            return owner != null && item != null && stack != null && ItemStack.areItemStacksEqual(stack, stack(owner));
        }
    }

    private LunarCatalog() {}

    public static void register() {
        for (Sample sample : Sample.values()) sample.register();
    }

    /** Hull_MAX is GT5U's historical ItemList name for the tier 09 UHV hull. */
    public static void recipes(Function<String, ItemStack> lookup) {
        WorkbenchRecipe.add(
            lookup.apply(Era.UHV.machine),
            "GSG",
            "PHP",
            "GEG",
            'G',
            Blocks.glass,
            'S',
            ItemList.Sensor_UHV.get(1),
            'P',
            ItemList.Electric_Pump_UHV.get(1),
            'H',
            ItemList.Hull_MAX.get(1),
            'E',
            ItemList.Emitter_UHV.get(1));
        WorkbenchRecipe.add(
            lookup.apply(Era.UEV.machine),
            "GSG",
            "PHP",
            "GEG",
            'G',
            Items.gold_ingot,
            'S',
            ItemList.Sensor_UEV.get(1),
            'P',
            ItemList.Electric_Pump_UEV.get(1),
            'H',
            ItemList.Hull_UEV.get(1),
            'E',
            ItemList.Emitter_UEV.get(1));
    }

    public static ItemStack moonstone() {
        if (!Loader.isModLoaded("GalacticraftCore")) return null;
        Block block = GameRegistry.findBlock("GalacticraftCore", "tile.moonBlock");
        if (block == null || block == Blocks.air
            || Item.getItemFromBlock(block) == null
            || !"micdoodle8.mods.galacticraft.core.blocks.BlockBasicMoon".equals(
                block.getClass()
                    .getName()))
            return null;
        return new ItemStack(block, 1, 4);
    }

    /** A silk-touched large moon ore. IOreAdapter can fall back to ordinary stone, so verify the result explicitly. */
    public static ItemStack ore() {
        if (moonstone() == null) return null;
        try (OreInfo<Materials> info = OreInfo.getNewInfo()) {
            info.material = Materials.Silver;
            info.stoneType = StoneType.Moon;
            info.isSmall = info.isNatural = false;
            ItemStack ore = GTOreAdapter.INSTANCE.getStack(info, 1);
            if (ore == null || ore.getItem() == null || ore.hasTagCompound()) return null;
            Block block = Block.getBlockFromItem(ore.getItem());
            if (!(block instanceof GTBlockOre)) return null;
            GTBlockOre gt = (GTBlockOre) block;
            int meta = ore.getItemDamage();
            return !gt.isNatural(meta) && !gt.isSmallOre(meta)
                && gt.getStoneType(meta) == StoneType.Moon
                && gt.getMaterial(meta) == Materials.Silver ? ore : null;
        }
    }

    public static ItemStack silver() {
        ItemStack ingot = Materials.Silver.getIngots(1);
        return ingot != null && ingot.getItem() != null && ingot.stackSize == 1 && !ingot.hasTagCompound() ? ingot
            : null;
    }
}
