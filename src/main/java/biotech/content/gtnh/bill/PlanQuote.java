package biotech.content.gtnh.bill;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.oredict.OreDictionary;

import biotech.content.gtnh.bill.BillBook.Product;
import biotech.content.gtnh.bill.RecipeBill.Ingredient;
import biotech.content.plan.KitExtension;
import biotech.content.plan.StructureKit;
import biotech.presentation.bill.BillPlan;

/** Per-request adapter. Build only reachable recipes and never infer a manufacturing route from a GT ore example. */
public final class PlanQuote {

    public static final class Part {

        public final Product product;
        public final Ingredient ingredient;
        public final boolean gregTech;
        private final boolean[] accepts;
        private boolean table;

        private Part(Product product, Ingredient ingredient, boolean[] accepts) {
            this.product = product;
            this.ingredient = ingredient;
            this.accepts = accepts;
            ItemStack example = ingredient.example();
            String id = example == null ? null : Item.itemRegistry.getNameForObject(example.getItem());
            gregTech = id != null && id.startsWith("gregtech:");
        }

        public boolean workbench() {
            return table;
        }

        /** Merge equivalent rows only if this inventory really has the same substitutes for both. */
        private boolean same(Product target, Ingredient other, boolean[] slots) {
            if (product != target || !Arrays.equals(accepts, slots)) return false;
            if (!Objects.equals(ingredient.ore(), other.ore())) return false;
            return ingredient.ore() != null || ingredient.example()
                .isItemEqual(other.example());
        }
    }

    public final BillPlan<Part> bill;
    private final Map<String, FluidStack> liquids = new LinkedHashMap<>();

    public PlanQuote(BillBook book, Product product, StructureKit kit, int quantity, List<ItemStack> stock) {
        this(book, product, kit, null, quantity, stock);
    }

    /** Existing hardware stays installed. Only new placement parts compete for slots in the player's bag. */
    public PlanQuote(BillBook book, KitExtension extension, int quantity, List<ItemStack> stock) {
        this(book, null, extension.kit, extension, quantity, stock);
    }

    private PlanQuote(BillBook book, Product product, StructureKit kit, KitExtension extension, int quantity,
        List<ItemStack> stock) {
        if ((product == null) == (kit == null) || stock.size() > 36 || quantity <= 0)
            throw new IllegalArgumentException("Expected one target");
        Source source = new Source(book, stock);
        Map<Part, Long> targets = new LinkedHashMap<>();
        if (kit == null) {
            targets.put(source.part(Ingredient.placement(product.example())), (long) quantity);
        } else {
            hardware(kit, extension, quantity).forEach((piece, count) -> {
                Part target = source.part(Ingredient.placement(BillStructures.sample(kit, piece)));
                targets.merge(target, count, Math::addExact);
            });
        }
        bill = new BillPlan<>(targets, kit != null, source.counts, source::resolve, part -> part.accepts);
    }

    static Map<StructureKit.Piece, Long> hardware(StructureKit kit, KitExtension extension, int quantity) {
        if (kit == null || quantity <= 0 || quantity > 4096 || extension != null && kit != extension.kit)
            throw new IllegalArgumentException("Invalid placement request");
        Map<StructureKit.Piece, Long> targets = new LinkedHashMap<>();
        if (extension != null) {
            extension.parts()
                .forEach((part, units) -> targets.put(part, Math.multiplyExact((long) units, quantity)));
        } else {
            for (StructureKit.Section section : kit.sections()) {
                if (!section.optional) section.parts()
                    .forEach(
                        (part, units) -> targets
                            .merge(part, Math.multiplyExact((long) units, quantity), Math::addExact));
            }
        }
        return targets;
    }

    public FluidStack fluid(String key) {
        return liquids.get(key)
            .copy();
    }

    private final class Source {

        private final BillBook book;
        private final List<ItemStack> stock;
        private final List<Part> parts = new ArrayList<>();
        private final int[] counts;

        private Source(BillBook book, List<ItemStack> stock) {
            this.book = book;
            this.stock = stock;
            counts = new int[stock.size()];
            for (int i = 0; i < counts.length; ++i) {
                ItemStack stack = stock.get(i);
                if (RecipeBill.plain(stack)) counts[i] = stack.stackSize;
            }
        }

        private Part part(Ingredient ingredient) {
            ItemStack item = ingredient.example();
            Product product = null;
            if (ingredient.ore() == null) {
                if (item == null || item.getItem() == null || item.hasTagCompound())
                    throw new IllegalArgumentException("Invalid input sample");
                if (item.getItemDamage() != OreDictionary.WILDCARD_VALUE) {
                    item.stackSize = 1;
                    product = book.held(item);
                }
            }
            // Manufacture only the exact registered variant. GT substitutes remain terminal purchasing choices.
            if (product != null) ingredient = Ingredient.placement(item);
            boolean[] matches = new boolean[counts.length];
            for (int i = 0; i < counts.length; ++i) matches[i] = counts[i] > 0 && ingredient.accepts(stock.get(i));
            for (Part part : parts) if (part.same(product, ingredient, matches)) return part;
            Part part = new Part(product, ingredient, matches);
            parts.add(part);
            return part;
        }

        private BillPlan.Recipe<Part> resolve(Part target) {
            Product product = target.product;
            if (product == null) return null;
            RecipeBill direct = product.table(1, Collections.emptyList());
            target.table = direct != null;
            if (direct == null) direct = product.assembler(1, Collections.emptyList());
            if (direct == null) return null;
            Map<Part, Long> ingredients = new LinkedHashMap<>();
            for (int i = 0; i < direct.ingredients.size(); ++i) {
                Part input = part(direct.ingredients.get(i));
                ingredients.merge(input, direct.totals.lines.get(i).required, Math::addExact);
            }
            String fluid = null;
            if (direct.fluid != null) {
                fluid = direct.fluid.getFluid()
                    .getName();
                liquids.putIfAbsent(fluid, direct.fluid.copy());
            }
            return new BillPlan.Recipe<>(
                direct.totals.output,
                direct.totals.energy,
                fluid,
                direct.totals.fluid,
                ingredients);
        }
    }
}
