package biotech.integrations.cropsnh;

import static net.minecraftforge.common.util.Constants.NBT.TAG_BYTE;
import static net.minecraftforge.common.util.Constants.NBT.TAG_STRING;

import java.util.Objects;
import java.util.regex.Pattern;

import net.minecraft.item.Item;
import net.minecraft.item.ItemSeedFood;
import net.minecraft.item.ItemSeeds;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import cpw.mods.fml.common.Loader;

/**
 * Identifies displayed specimens. Possession alone never proves a harvest, creates a seed or grants a reward.
 * The four pairs follow the registered crop cards in CropsNH 2.0.143. Plain items also work without that mod.
 */
public final class CropEvidence {

    public static final String SILVERTHREAD = "biotech:silverthread";
    public static final String SILVERTHREAD_CARD = "cropsnh:silverthread";
    public static final String AMBERVINE = "biotech:ambervine";
    public static final String AMBERVINE_CARD = "cropsnh:ambervine";
    public static final String LANTERN_MOSS = "biotech:lantern_moss";
    public static final String LANTERN_MOSS_CARD = "cropsnh:lantern_moss";
    public static final String SALT_REED = "biotech:salt_reed";
    public static final String SALT_REED_CARD = "cropsnh:salt_reed";
    public static final String WHEAT = "biotech:wheat";
    public static final String CARROT = "biotech:carrot";
    public static final String POTATO = "biotech:potato";
    public static final String PLATINA = "biotech:platina";
    private static final Pattern CARD = Pattern.compile("cropsnh:[a-zA-Z0-9_./-]+");

    private CropEvidence() {}

    /** Only public information. Unanalyzed seeds have neither a visible species nor visible traits. */
    public static final class Sample {

        public final String species;
        public final boolean scanned;
        public final int gr, ga, re;

        private Sample(String species, boolean scanned, int gr, int ga, int re) {
            this.species = species;
            this.scanned = scanned;
            this.gr = gr;
            this.ga = ga;
            this.re = re;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Sample)) return false;
            Sample sample = (Sample) other;
            return Objects.equals(species, sample.species) && scanned == sample.scanned
                && gr == sample.gr
                && ga == sample.ga
                && re == sample.re;
        }

        @Override
        public int hashCode() {
            return Objects.hash(species, scanned, gr, ga, re);
        }
    }

    public static String seed(ItemStack one) {
        if (one == null || one.stackSize != 1) return null;
        Sample sample = sample(one, false);
        return sample == null ? null : sample.species;
    }

    /** A nursery inspects positive inventory stacks without copying arbitrary NBT or touching their counts. */
    public static Sample sample(ItemStack stack) {
        return sample(stack, true);
    }

    /** A damaged or unrecognized seed must not disappear behind a different, valid group during naming. */
    public static boolean seedCarrier(ItemStack stack) {
        if (stack == null || stack.getItem() == null) return false;
        if (stack.getItem() instanceof ItemSeeds || stack.getItem() instanceof ItemSeedFood) return true;
        String item = Item.itemRegistry.getNameForObject(stack.getItem());
        return "biotech:silverthread_seed".equals(item) || "biotech:ambervine_seed".equals(item)
            || "biotech:lantern_moss_seed".equals(item)
            || "biotech:salt_reed_seed".equals(item)
            || "cropsnh:genericSeed".equals(item)
            || "minecraft:wheat_seeds".equals(item)
            || "minecraft:carrot".equals(item)
            || "minecraft:potato".equals(item);
    }

    public static Sample sample(ItemStack stack, boolean allowHidden) {
        String item = registeredName(stack);
        if (item == null) return null;
        if ("cropsnh:genericSeed".equals(item)) {
            if (stack.getItemDamage() != 0) return null;
            Sample data = traits(stack.getTagCompound());
            if (data == null || (!allowHidden && data.species == null)) return null;
            return Loader.isModLoaded("cropsnh") ? data : null;
        }
        String species = stack.hasTagCompound() ? null : plain(stack, item, true);
        return species == null ? null : new Sample(species, false, 0, 0, 0);
    }

    public static String produce(ItemStack one) {
        if (one == null || one.stackSize != 1) return null;
        String item = registeredName(one);
        if (item == null || one.hasTagCompound()) return null;
        if ("cropsnh:materialLeaf".equals(item)) {
            return ItemStack.areItemStacksEqual(one, Platina.findLeaf()) ? PLATINA : null;
        }
        return plain(one, item, false);
    }

    private static String registeredName(ItemStack stack) {
        if (stack == null || stack.stackSize < 1 || stack.getItem() == null) return null;
        return Item.itemRegistry.getNameForObject(stack.getItem());
    }

    private static String plain(ItemStack one, String item, boolean seed) {
        switch (item) {
            case "minecraft:wheat_seeds":
                return seed && one.getItemDamage() == 0 ? WHEAT : null;
            case "minecraft:wheat":
                return !seed && one.getItemDamage() == 0 ? WHEAT : null;
            case "minecraft:carrot":
                return one.getItemDamage() == 0 ? CARROT : null;
            case "minecraft:potato":
                return one.getItemDamage() == 0 ? POTATO : null;
            default:
                return null;
        }
    }

    /** The field guide is independent of the four original machine and milestone species. */
    public static Sample display(ItemStack stack) {
        if (!"cropsnh:genericSeed".equals(registeredName(stack)) || stack.getItemDamage() != 0
            || !Loader.isModLoaded("cropsnh")) return null;
        return decode(stack.getTagCompound(), true);
    }

    // NHCropCard.writeNBT + SeedStats.writeToNBT. Preserve the game's identification requirement.
    // Do not call SeedData's permissive decoder, which can substitute carrot for an unknown crop.
    static Sample traits(NBTTagCompound tag) {
        return decode(tag, false);
    }

    static Sample decode(NBTTagCompound tag, boolean display) {
        if (tag == null || tag.func_150296_c()
            .size() != 5
            || !tag.hasKey("crop", TAG_STRING)
            || !tag.hasKey("scan", TAG_BYTE)
            || !stat(tag, "gr")
            || !stat(tag, "ga")
            || !stat(tag, "re")) {
            return null;
        }
        String crop = tag.getString("crop");
        if (tag.getByte("scan") == 0) {
            // Count all anonymous cards together. Even the number of hidden species must not be disclosed.
            if (crop.length() > 128 || !CARD.matcher(crop)
                .matches()) return null;
            return new Sample(null, false, 0, 0, 0);
        }
        if (tag.getByte("scan") != 1) return null;
        String species = display ? displayedSpecies(crop) : species(crop);
        if (species == null) return null;
        return new Sample(species, true, tag.getByte("gr"), tag.getByte("ga"), tag.getByte("re"));
    }

    private static String species(String crop) {
        switch (crop) {
            case "cropsnh:wheat":
                return WHEAT;
            case "cropsnh:carrot":
                return CARROT;
            case "cropsnh:potato":
                return POTATO;
            case "cropsnh:platina":
                return PLATINA;
            default:
                return null;
        }
    }

    private static String displayedSpecies(String crop) {
        if (SILVERTHREAD_CARD.equals(crop)) return SILVERTHREAD;
        if (AMBERVINE_CARD.equals(crop)) return AMBERVINE;
        if (LANTERN_MOSS_CARD.equals(crop)) return LANTERN_MOSS;
        if (SALT_REED_CARD.equals(crop)) return SALT_REED;
        String reference = FieldSpecimen.card(crop);
        return reference == null ? species(crop) : reference;
    }

    private static boolean stat(NBTTagCompound tag, String key) {
        return tag.hasKey(key, TAG_BYTE) && tag.getByte(key) >= 1 && tag.getByte(key) <= 31;
    }
}
