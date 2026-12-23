package biotech.content.gtnh.guide;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import org.apache.logging.log4j.LogManager;

import biotech.core.batch.BatchRules;
import biotech.platform.gtnh.Works;
import biotech.presentation.ProcessCost;
import gregtech.api.enums.ItemList;
import gregtech.api.util.GTUtility;

/**
 * A read-only local index built from the installed pack. No recipe registration, generation of signed
 * items, player access or game mutations here. The server verifies each operation independently.
 */
public final class GuideBook {

    public enum Kind {
        PROCESS,
        OPERATION,
        TRANSFER
    }

    private final List<Page> pages = new ArrayList<>();
    private final Index machines = new Index(), uses = new Index(), results = new Index();
    private final Index components = new Index(), runs = new Index();

    private GuideBook() {}

    public static GuideBook load(BatchRules rules) {
        GuideBook book = new GuideBook();
        book.section("flytrap", b -> FlytrapPages.add(b, rules));
        book.section("platinum", MillPages::add);
        book.section("farm", FarmPages::add);
        book.section("corridor", LinePages::add);
        book.section("workshop", WorkshopPages::add);
        book.section("shore", ShorePages::add);
        book.section("infrastructure", PortPages::add);
        book.section("canopy", CanopyPages::add);
        book.section("refinery", RefineryPages::add);
        book.section("mineral", MineralPages::add);
        book.section("tide", TidePages::add);
        book.section("pulse", PulsePages::add);
        book.section("freight", FreightPages::add);
        book.section("habitat", HabitatPages::add);
        book.section("stellar", StellarPages::add);
        book.section("neural", NeuralPages::add);
        book.section("fabrication", FabricationPages::add);
        book.section("foundry", FoundryPages::add);
        book.section("window", WindowPages::add);
        book.section("split", SplitPages::add);
        book.section("cargo", CargoPages::add);
        book.section("plaque", PlaquePages::add);
        book.section("trade", TradePages::add);
        book.section("water", WaterPages::add);
        book.section("flower_rack", FlowerRackPages::add);
        book.section("gallery", GalleryPages::add);
        book.section("walkway", BambooBridgePages::add);
        book.section("ark", ArkPages::add);
        book.section("shifts", ShiftPages::add);
        book.section("kits", KitPages::add);
        LogManager.getLogger("biotech")
            .info("Indexed {} field guide pages", book.pages.size());
        return book;
    }

    private void section(String key, Consumer<GuideBook> add) {
        int start = pages.size();
        try {
            add.accept(this);
        } catch (RuntimeException | LinkageError failure) {
            // Missing optional content must not disable independent routes.
            LogManager.getLogger("biotech")
                .warn("Incomplete field guide section " + key, failure);
        }
        LogManager.getLogger("biotech")
            .debug("Field guide {} pages={}", key, pages.size() - start);
    }

    public List<Page> all() {
        return Collections.unmodifiableList(pages);
    }

    /** Put the device's own instructions first, before upstream, downstream and ingredient references. */
    public List<Page> usages(ItemStack stack) {
        Set<Page> found = new LinkedHashSet<>(machines.lookup(stack));
        found.addAll(uses.lookup(stack));
        return new ArrayList<>(found);
    }

    public List<Page> recipes(ItemStack stack) {
        return Collections.unmodifiableList(results.lookup(stack));
    }

    /** Productive processes on this station only, without transfers, instructions or other stations' uses. */
    public List<Page> processes(ItemStack stack) {
        return Collections.unmodifiableList(runs.lookup(stack));
    }

    public boolean hasProcesses(ItemStack stack) {
        return !runs.lookup(stack)
            .isEmpty();
    }

    /** A component is physically placed away from the origin in at least one model, even on another layer. */
    public boolean isComponent(ItemStack stack) {
        return !components.lookup(stack)
            .isEmpty();
    }

    /** Local diagrams first, then all other views that actually place this item and metadata. */
    public List<Page> assemblies(ItemStack stack) {
        List<Page> local = machines.lookup(stack);
        List<Page> related = components.lookup(stack);
        if (local.isEmpty()) return related.isEmpty() ? Collections.emptyList() : Collections.unmodifiableList(related);
        Set<Page> found = new LinkedHashSet<>();
        for (Page page : local) if (!page.model.isEmpty()) found.add(page);
        found.addAll(related);
        return Collections.unmodifiableList(new ArrayList<>(found));
    }

    /** Local diagrams only. A bus in another machine does not have a blueprint of its own. */
    public boolean hasAssembly(ItemStack stack) {
        for (Page page : machines.lookup(stack)) if (!page.model.isEmpty()) return true;
        return false;
    }

    public boolean hasStation(ItemStack stack) {
        if (machines.lookup(stack)
            .isEmpty()) return false;
        String key = Item.itemRegistry.getNameForObject(stack.getItem());
        return key != null && key.startsWith("biotech:");
    }

    static boolean exists(ItemStack item) {
        return item != null && item.getItem() != null && item.stackSize > 0;
    }

    ItemStack part(String name) {
        return Works.device(name);
    }

    ItemStack fluid(FluidStack fluid) {
        return fluid == null || fluid.getFluid() == null || fluid.amount <= 0 ? null
            : GTUtility.getFluidDisplayStack(fluid.copy(), true);
    }

    Builder page(String id, ItemStack machine) {
        return new Builder(id, machine);
    }

    /** Only item identity and metadata select a guide. Team NBT and mutable stack counts are never lookup keys. */
    private static final class Index {

        private final Map<Item, Map<Integer, List<Page>>> entries = new IdentityHashMap<>();

        void include(ItemStack stack, Page page) {
            if (!exists(stack)) return;
            List<Page> list = entries.computeIfAbsent(stack.getItem(), ignored -> new HashMap<>())
                .computeIfAbsent(stack.getItemDamage(), ignored -> new ArrayList<>());
            if (list.isEmpty() || list.get(list.size() - 1) != page) list.add(page);
        }

        List<Page> lookup(ItemStack stack) {
            if (stack == null || stack.getItem() == null) return Collections.emptyList();
            Map<Integer, List<Page>> variants = entries.get(stack.getItem());
            return variants == null ? Collections.emptyList()
                : variants.getOrDefault(stack.getItemDamage(), Collections.emptyList());
        }
    }

    public static final class Text {

        public final String key;
        private final Object[] values;

        private Text(String key, Object[] values) {
            this.key = key;
            this.values = values.clone();
        }

        public Object[] arguments() {
            return values.clone();
        }
    }

    /** A block relative to the device being inspected. East, up and south match the game's positive axes. */
    public static final class Place {

        public final int east, up, south;
        private final ItemStack sample;

        private Place(int east, int up, int south, ItemStack sample) {
            this.east = east;
            this.up = up;
            this.south = south;
            this.sample = ItemStack.copyItemStack(sample);
        }

        public ItemStack stack() {
            return sample.copy();
        }
    }

    public static final class Page {

        public final String id;
        public final Kind kind;
        /** The GT cycle on a transfer page belongs to the receiving machine, never the handoff. */
        public final ProcessCost cost;
        private final String titleKey;
        public final List<Text> lines;
        public final List<Place> layout, model;
        private final ItemStack station, circuit;
        private final List<ItemStack> inputs, outputs, links;
        private final int[] chances;

        private Page(Builder builder) {
            id = builder.id + builder.variant;
            titleKey = "biotech.route." + builder.id + ".title";
            station = builder.machine.copy();
            circuit = ItemStack.copyItemStack(builder.circuit);
            kind = builder.kind;
            cost = builder.cost;
            lines = Collections.unmodifiableList(new ArrayList<>(builder.lines));
            layout = Collections.unmodifiableList(new ArrayList<>(builder.layout));
            model = Collections.unmodifiableList(new ArrayList<>(builder.model));
            inputs = copies(builder.inputs);
            outputs = copies(builder.outputs);
            links = copies(builder.related);
            chances = builder.chances.clone();
        }

        private static List<ItemStack> copies(List<ItemStack> stacks) {
            List<ItemStack> owned = new ArrayList<>(stacks.size());
            for (ItemStack stack : stacks) if (exists(stack)) owned.add(stack.copy());
            return owned;
        }

        public String titleKey() {
            return titleKey;
        }

        public ItemStack station() {
            return station.copy();
        }

        /** The GT configuration dial isn't an ingredient or a product. */
        public ItemStack circuit() {
            return ItemStack.copyItemStack(circuit);
        }

        public List<ItemStack> inputs() {
            return copies(inputs);
        }

        public List<ItemStack> outputs() {
            return copies(outputs);
        }

        public List<ItemStack> links() {
            return copies(links);
        }

        public int chance(int slot) {
            return chances.length == 0 ? 10_000 : chances[slot];
        }
    }

    final class Builder {

        private final String id;
        private final ItemStack machine;
        private String variant = "";
        private ItemStack circuit;
        private final List<ItemStack> inputs = new ArrayList<>(), outputs = new ArrayList<>(),
            related = new ArrayList<>();
        private final List<Text> lines = new ArrayList<>();
        private final List<Place> layout = new ArrayList<>(), model = new ArrayList<>();
        private boolean localLayout;
        private Kind kind = Kind.PROCESS;
        private ProcessCost cost;
        private int[] chances = new int[0];

        private Builder(String id, ItemStack machine) {
            this.id = id;
            this.machine = machine;
        }

        /** Stations can share translated instructions without sharing their navigation ID. */
        Builder variant(String suffix) {
            variant = "." + suffix;
            return this;
        }

        Builder inputs(ItemStack... stacks) {
            Collections.addAll(inputs, stacks);
            return this;
        }

        Builder outputs(ItemStack... stacks) {
            Collections.addAll(outputs, stacks);
            return this;
        }

        Builder probabilities(int[] perTenThousand) {
            chances = perTenThousand.clone();
            return this;
        }

        Builder baseCost(String key, long power, int ticks) {
            cost = ProcessCost.recipe(power, ticks);
            return line(key, power, ticks);
        }

        Builder assemblyCost(String key, long power, int ticks) {
            cost = ProcessCost.assembly(power, ticks);
            return line(key, power, ticks);
        }

        Builder timeFirstCost(int ticks, long power) {
            cost = ProcessCost.recipe(power, ticks);
            return line("cost", ticks, power);
        }

        Builder totalCost(long power, int ticks) {
            cost = ProcessCost.recipe(power, ticks);
            return line("cost", power, ticks, cost.energy);
        }

        Builder sifterCost(long power, int ticks, int units) {
            cost = ProcessCost.sifter(power, ticks, units, chances);
            return line("power", power, ticks, cost.energy);
        }

        Builder circuit(int setting) {
            if (setting < 1 || setting > 24 || circuit != null)
                throw new IllegalArgumentException("Invalid circuit on " + id);
            circuit = ItemList.Circuit_Integrated.getWithDamage(1, setting);
            return this;
        }

        Builder at(int east, int south, ItemStack component) {
            for (Place prior : layout) {
                if (Math.abs(prior.east - east) > 4 || Math.abs(prior.south - south) > 4)
                    throw new IllegalArgumentException("Invalid footprint " + id);
            }
            voxel(east, 0, south, component);
            layout.add(model.get(model.size() - 1));
            return this;
        }

        /** Extend the clickable plan into a full model without repeating the blocks already on that plan. */
        Builder voxel(int east, int up, int south, ItemStack component) {
            for (Place prior : model) {
                if (prior.east == east && prior.up == up && prior.south == south)
                    throw new IllegalArgumentException("Duplicate block on " + id);
            }
            model.add(new Place(east, up, south, component));
            return this;
        }

        /** Keep secondary views out of ordinary route usages. Assembly lookup still includes every perspective. */
        Builder localLayout() {
            localLayout = true;
            return this;
        }

        Builder related(ItemStack... stacks) {
            Collections.addAll(related, stacks);
            return this;
        }

        Builder line(String key, Object... args) {
            lines.add(new Text("biotech.route." + id + "." + key, args));
            return this;
        }

        Builder operation() {
            kind = Kind.OPERATION;
            return this;
        }

        Builder transfer() {
            kind = Kind.TRANSFER;
            return this;
        }

        void end() {
            if (inputs.size() > 6 || outputs.size() > 9
                || cost != null && (kind == Kind.OPERATION || outputs.isEmpty()
                    || kind == Kind.TRANSFER && cost.basis != ProcessCost.Basis.RECIPE)
                || !model.isEmpty() && (kind != Kind.OPERATION || !inputs.isEmpty()
                    || !outputs.isEmpty()
                    || circuit != null
                    || layout.stream()
                        .noneMatch(p -> p.east == 0 && p.south == 0))
                || lines.isEmpty()
                || lines.size() > 4
                || (chances.length != 0 && chances.length != outputs.size()))
                throw new IllegalArgumentException("Invalid route dimensions " + id);
            if (!exists(machine) || model.stream()
                .anyMatch(p -> !exists(p.sample))
                || !inputs.stream()
                    .allMatch(GuideBook::exists)
                || !outputs.stream()
                    .allMatch(GuideBook::exists)) {
                LogManager.getLogger("biotech")
                    .warn("Skipped field guide page with unavailable material: {}", id);
                return;
            }
            for (Place place : layout) {
                if (place.east == 0 && place.south == 0 && !machine.isItemEqual(place.sample))
                    throw new IllegalArgumentException("Station origin mismatch " + id);
            }
            Page page = new Page(this);
            pages.add(page);
            machines.include(page.station, page);
            uses.include(page.circuit, page);
            for (Place place : page.model) {
                if (!localLayout) uses.include(place.sample, page);
                if (place.east != 0 || place.up != 0 || place.south != 0) components.include(place.sample, page);
            }
            for (ItemStack input : page.inputs) uses.include(input, page);
            for (ItemStack device : page.links) uses.include(device, page);
            if (kind == Kind.PROCESS && !page.outputs.isEmpty()) runs.include(page.station, page);
            // Same-item transfer is never a way to make that item. It can still have a visible destination.
            if (kind != Kind.TRANSFER) for (ItemStack output : page.outputs) results.include(output, page);
        }
    }
}
