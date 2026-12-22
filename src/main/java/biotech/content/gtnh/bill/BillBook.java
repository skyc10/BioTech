package biotech.content.gtnh.bill;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.CraftingManager;
import net.minecraft.item.crafting.IRecipe;

import biotech.content.gtnh.WorkbenchRecipe;
import biotech.content.plan.Era;
import biotech.content.plan.ProjectCatalog;
import biotech.content.plan.ProjectCatalog.Part;
import biotech.platform.gtnh.BioTech;
import biotech.platform.gtnh.MakeIndex;
import biotech.platform.gtnh.Works;
import biotech.presentation.MakeHint;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTRecipe;

/** Server-local lookup. Use the same unambiguous product channels as MakeIndex, then retain their real inputs. */
public final class BillBook {

    private static final String PREFIX = BioTech.ID + ":";
    private final Map<Item, Map<Integer, Product>> items = new IdentityHashMap<>();
    private final Map<String, Product> names = new TreeMap<>();

    public BillBook() {
        this(
            Works.catalog(),
            MakeIndex.read()::find,
            CraftingManager.getInstance()
                .getRecipeList(),
            RecipeMaps.assemblerRecipes.getAllRecipes());
    }

    BillBook(ProjectCatalog catalog, Function<ItemStack, MakeHint> hints, Iterable<? extends IRecipe> tables,
        Iterable<GTRecipe> assemblers) {
        for (IRecipe recipe : tables) {
            if (!(recipe instanceof WorkbenchRecipe)) continue;
            ItemStack output = recipe.getRecipeOutput();
            Product product = index(catalog, hints, output);
            if (product != null && product.hint.crafted == output.stackSize) product.table = (WorkbenchRecipe) recipe;
        }
        for (GTRecipe recipe : assemblers) {
            if (!recipe.mEnabled || recipe.mFakeRecipe || recipe.mHidden || recipe.mOutputs.length != 1) continue;
            ItemStack output = recipe.mOutputs[0];
            Product product = index(catalog, hints, output);
            if (product != null && product.hint.assembled == output.stackSize) product.assembler = recipe;
        }
    }

    private Product index(ProjectCatalog catalog, Function<ItemStack, MakeHint> hints, ItemStack output) {
        MakeHint hint = hints.apply(output);
        if (hint == null || output.stackSize <= 0 || output.hasTagCompound()) return null;
        String id = Item.itemRegistry.getNameForObject(output.getItem());
        if (id == null || !id.startsWith(PREFIX)) return null;
        String bank = id.substring(PREFIX.length());
        Map<Integer, Part> variants = catalog.variants(bank);
        int meta = output.getItemDamage();
        Part part = variants.get(meta);
        if (part == null && (!variants.isEmpty() || meta != 0)) return null;
        if (part != null && part.marker()) return null;
        String name = part == null ? bank : part.name;
        Product product = items.computeIfAbsent(output.getItem(), key -> new HashMap<>())
            .computeIfAbsent(meta, key -> new Product(name, output, hint));
        names.put(name, product);
        return product;
    }

    public List<String> options(boolean tiersOnly) {
        List<String> options = new ArrayList<>();
        for (Era era : Era.values())
            if (names.containsKey(era.machine.substring(PREFIX.length()))) options.add(era.label);
        if (!tiersOnly) options.addAll(names.keySet());
        return options;
    }

    public Product named(String name) {
        String normalized = name.toLowerCase(Locale.ROOT);
        Era era = Era.byKey(PREFIX + normalized);
        return names.get(era == null ? normalized : era.machine.substring(PREFIX.length()));
    }

    /** A held product is an identity key only. Do not query another mod's sample for data, labels or recipes. */
    public Product held(ItemStack stack) {
        if (stack == null || stack.stackSize <= 0) return null;
        Map<Integer, Product> variants = items.get(stack.getItem());
        return variants == null ? null : variants.get(stack.getItemDamage());
    }

    public static final class Product {

        public final String name, translation;
        public final MakeHint hint;
        private final ItemStack identity;
        private WorkbenchRecipe table;
        private GTRecipe assembler;

        private Product(String name, ItemStack output, MakeHint hint) {
            this.name = name;
            translation = output.getUnlocalizedName() + ".name";
            this.hint = hint;
            identity = output.copy();
        }

        private boolean current(ItemStack item, int amount) {
            return item != null && item.stackSize == amount && !item.hasTagCompound() && identity.isItemEqual(item);
        }

        /** The plan starts from a product identity, independent of either manufacturing channel's batch size. */
        ItemStack example() {
            ItemStack item = identity.copy();
            item.stackSize = 1;
            return item;
        }

        public RecipeBill table(int quantity, List<ItemStack> stock) {
            return table != null && current(table.getRecipeOutput(), hint.crafted)
                ? RecipeBill.table(table, hint, quantity, stock)
                : null;
        }

        public RecipeBill assembler(int quantity, List<ItemStack> stock) {
            return assembler != null && assembler.mOutputs.length == 1 && current(assembler.mOutputs[0], hint.assembled)
                ? RecipeBill.assembler(assembler, hint, quantity, stock)
                : null;
        }
    }
}
