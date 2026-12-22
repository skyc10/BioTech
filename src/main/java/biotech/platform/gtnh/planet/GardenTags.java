package biotech.platform.gtnh.planet;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.common.util.Constants.NBT;

import biotech.core.batch.WorkOrder.Stage;
import biotech.core.planet.PlanetArchive;
import biotech.core.planet.PlanetRecipe;
import biotech.core.planet.StarGarden;
import biotech.core.planet.StarGarden.Chamber;
import biotech.core.planet.StarGarden.Target;
import biotech.core.planet.StarPlan;

final class GardenTags {

    private GardenTags() {}

    static NBTTagCompound save(StarGarden garden) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("version", StarGarden.VERSION);
        tag.setBoolean("scheduled", garden.plan() != null);
        if (garden.plan() != null) tag.setTag("plan", savePlan(garden.plan()));
        NBTTagList targets = new NBTTagList();
        for (Target t : garden.targets()) {
            NBTTagCompound row = new NBTTagCompound();
            row.setString("output", t.output);
            row.setLong("low", t.low);
            row.setLong("high", t.high);
            row.setBoolean("critical", t.critical);
            row.setBoolean("refill", t.refill);
            row.setLong("delivered", t.delivered);
            row.setLong("gardenDelivered", t.gardenDelivered);
            targets.appendTag(row);
        }
        tag.setInteger("targetCount", targets.tagCount());
        tag.setTag("targets", targets);
        NBTTagList chambers = new NBTTagList();
        for (Chamber c : garden.chambers()) {
            NBTTagCompound row = new NBTTagCompound();
            row.setString("id", c.id.toString());
            row.setTag("routes", ArchiveTags.strings(c.routes));
            row.setInteger("routeCount", c.routes.size());
            row.setString(
                "stage",
                c.order == null ? "biotech:idle" : c.progress == c.paid.ticks ? Stage.OUTPUT.id : Stage.RUNNING.id);
            row.setString("order", ArchiveTags.text(c.order));
            row.setBoolean("scheduled", c.scheduled);
            row.setInteger("progress", c.progress);
            row.setInteger("remaining", c.remaining);
            row.setInteger("transferred", c.paid == null ? 0 : c.paid.amount - c.remaining);
            if (c.paid != null) row.setTag("paid", receipt(c.paid));
            chambers.appendTag(row);
        }
        tag.setInteger("chamberCount", chambers.tagCount());
        tag.setTag("chambers", chambers);
        return tag;
    }

    private static NBTTagCompound savePlan(StarPlan plan) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("preset", plan.preset);
        tag.setString("primary", plan.primary);
        tag.setString("target", plan.target);
        tag.setString("powerCompanion", ArchiveTags.text(plan.powerCompanion));
        tag.setString("speedCompanion", ArchiveTags.text(plan.speedCompanion));
        tag.setString("active", ArchiveTags.text(plan.active));
        return tag;
    }

    private static StarPlan readPlan(NBTTagCompound tag) {
        return new StarPlan(
            tag.getString("preset"),
            tag.getString("primary"),
            tag.getString("target"),
            ArchiveTags.optional(tag, "powerCompanion"),
            ArchiveTags.optional(tag, "speedCompanion"),
            ArchiveTags.optional(tag, "active"));
    }

    private static NBTTagCompound receipt(PlanetRecipe recipe) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("id", recipe.id);
        tag.setString("planet", recipe.planet);
        tag.setString("origin", recipe.origin);
        tag.setString("mineral", ArchiveTags.text(recipe.mineral));
        tag.setString("input", recipe.input);
        tag.setString("output", recipe.output);
        tag.setInteger("cost", recipe.cost);
        tag.setInteger("ticks", recipe.ticks);
        tag.setLong("power", recipe.power);
        tag.setInteger("amount", recipe.amount);
        return tag;
    }

    /** Never synthesize a receipt from NBT numbers. A trusted historical rule may change costs, never identities. */
    private static PlanetRecipe paid(NBTTagCompound tag, PlanetRecipe current, Collection<PlanetRecipe> revisions) {
        if (current == null) throw new IllegalArgumentException("Absent charged recipe");
        if (receipt(current).equals(tag)) return current;
        for (PlanetRecipe old : revisions) {
            if (current.id.equals(old.id) && current.input.equals(old.input)
                && current.output.equals(old.output)
                && current.planet.equals(old.planet)
                && current.origin.equals(old.origin)
                && Objects.equals(current.mineral, old.mineral)
                && receipt(old).equals(tag)) return old;
        }
        throw new IllegalArgumentException("Unverified charged recipe");
    }

    static StarGarden read(PlanetArchive archive, NBTTagCompound tag, Collection<PlanetRecipe> definitions,
        Collection<PlanetRecipe> revisions, Predicate<String> known) {
        Map<String, PlanetRecipe> recipes = new HashMap<>();
        Map<String, PlanetRecipe> products = new HashMap<>();
        for (PlanetRecipe recipe : definitions) {
            validate(recipe, known);
            recipes.put(recipe.id, recipe);
            products.put(recipe.output, recipe);
        }
        List<Target> targets = new ArrayList<>();
        NBTTagList stock = tag.getTagList("targets", NBT.TAG_COMPOUND);
        for (int i = 0; i < stock.tagCount(); ++i) {
            NBTTagCompound row = stock.getCompoundTagAt(i);
            String output = row.getString("output");
            if (!products.containsKey(output)) throw new IllegalArgumentException("Unmapped chamber product");
            Target target = new Target(
                output,
                row.getLong("low"),
                row.getLong("high"),
                row.getBoolean("critical"),
                row.getBoolean("refill"),
                row.getLong("delivered"),
                row.getLong("gardenDelivered"));
            if ((target.delivered > 0 && !products.get(output)
                .unlocked(archive)) || (target.gardenDelivered > 0 && !archive.supports(PlanetArchive.GARDEN))) {
                throw new IllegalArgumentException("Unverified delivery");
            }
            targets.add(target);
        }

        List<Chamber> chambers = new ArrayList<>();
        NBTTagList slots = tag.getTagList("chambers", NBT.TAG_COMPOUND);
        for (int i = 0; i < slots.tagCount(); ++i) {
            NBTTagCompound row = slots.getCompoundTagAt(i);
            List<String> routes = ArchiveTags.strings(row, "routes");
            for (String id : routes) {
                PlanetRecipe route = recipes.get(id);
                if (route == null || !route.unlocked(archive)) throw new IllegalArgumentException("Locked route");
            }
            boolean scheduled = row.getBoolean("scheduled");
            if ((scheduled || routes.size() > 1) && !archive.supports(PlanetArchive.GARDEN)) {
                throw new IllegalArgumentException("Missing garden upgrade");
            }
            UUID order = ArchiveTags.uuid(row, "order");
            NBTTagCompound charge = row.getCompoundTag("paid");
            PlanetRecipe paid = order == null ? null : paid(charge, recipes.get(charge.getString("id")), revisions);
            chambers.add(
                new Chamber(
                    ArchiveTags.uuid(row, "id"),
                    routes,
                    order,
                    paid,
                    scheduled,
                    row.getInteger("progress"),
                    row.getInteger("remaining")));
        }

        StarGarden result = StarGarden
            .restore(tag.getInteger("version"), archive.team, archive, definitions, null, targets, chambers);
        Target soil = result.target(PlanetRecipe.SOIL_POD);
        boolean localPod = archive.first(PlanetArchive.LOCAL_POD, PlanetArchive.MOON) != null;
        if (localPod != (soil != null && soil.delivered > 0)) {
            throw new IllegalArgumentException("Local delivery disagrees with archive");
        }
        for (PlanetArchive.Event event : archive.history()) {
            if (!PlanetArchive.STAY_HOME.equals(event.id)) continue;
            boolean traced = false;
            for (Target t : targets) {
                if (t.gardenDelivered > 0 && event.subject.equals(products.get(t.output).planet)) traced = true;
            }
            if (!traced) throw new IllegalArgumentException("Missing garden supply");
        }
        if (tag.getBoolean("scheduled")) {
            StarPlan plan = readPlan(tag.getCompoundTag("plan"));
            if (!result.plan(plan)) throw new IllegalArgumentException("Unavailable star plan");
        }
        return result;
    }

    private static void validate(PlanetRecipe recipe, Predicate<String> known) {
        if (recipe == null) throw new IllegalArgumentException("Unmapped chamber rule");
        ArchiveTags.require(known, recipe.planet);
        ArchiveTags.require(known, recipe.origin);
        ArchiveTags.require(known, recipe.input);
        ArchiveTags.require(known, recipe.output);
        if (recipe.mineral != null) ArchiveTags.require(known, recipe.mineral);
    }
}
