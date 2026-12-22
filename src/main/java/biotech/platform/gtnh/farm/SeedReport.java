package biotech.platform.gtnh.farm;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;

import org.apache.logging.log4j.LogManager;

import biotech.content.gtnh.EdenCrop;
import biotech.content.plan.Era;
import biotech.content.plan.GardenPlan;
import biotech.content.plan.IntroCrops;
import biotech.core.campaign.Progression.Proof;
import biotech.core.farm.NamedLot;
import biotech.core.industry.street.SplitTap;
import biotech.integrations.cropsnh.CropEvidence;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import biotech.platform.gtnh.street.StreetPorts;
import biotech.presentation.SeedAdvice;

/** A paper check at the atlas only reads receipts and the operator's own supply. It never registers a seed. */
public final class SeedReport {

    private static final String[] CROPS = { CropEvidence.WHEAT, CropEvidence.CARROT, CropEvidence.POTATO };
    private static final Map<EntityPlayer, SplitTap> TAPS = new WeakHashMap<>();

    private SeedReport() {}

    public static boolean inspect(World world, int x, int y, int z, EntityPlayer actor, UUID team,
        FlytrapLedger ledger) {
        ItemStack paper = actor == null ? null : actor.getHeldItem();
        if (paper == null || paper.getItem() != Items.paper) return false;
        if (!InteractionAccess.online(world, actor)) return true;
        if (!TAPS.computeIfAbsent(actor, ignored -> new SplitTap())
            .accept(x, y, z, world.getTotalWorldTime())) return true;
        if (paper.getItemDamage() != 0 || paper.hasTagCompound()
            || paper.stackSize <= 0
            || paper.stackSize > paper.getMaxStackSize()) {
            actor.addChatMessage(tr("paper"));
            return true;
        }
        try {
            // With no requested sides this checks just the workstation, operator and team. No buses are inspected.
            StreetPorts visit = StreetPorts.open("seed_atlas", world, x, y, z, actor, team, ledger);
            if (visit == null) {
                actor.addChatMessage(tr("access"));
                return true;
            }
            List<ChatComponentTranslation> report = lines(
                ledger,
                team,
                actor.inventory.mainInventory,
                actor.inventory.getInventoryStackLimit());
            if (!visit.valid()) actor.addChatMessage(tr("access"));
            else report.forEach(actor::addChatMessage);
        } catch (RuntimeException failure) {
            LogManager.getLogger("biotech")
                .error("Could not read the field report at {},{},{}", x, y, z, failure);
            actor.addChatMessage(tr("unknown"));
        }
        return true;
    }

    static List<ChatComponentTranslation> lines(FlytrapLedger ledger, UUID team, ItemStack[] inventory, int limit) {
        if (ledger == null || !ledger.available() || team == null || !team.equals(ledger.resolve(team)))
            return unknown();
        SeedPack pack = SeedPack.read(inventory, limit);
        if (pack == null) return Collections.singletonList(tr("pack"));

        NamedLot first = ledger.firstLot(team);
        Proof group = ledger.evidence(team, Era.MV.goal);
        Proof delivery = ledger.evidence(team, Era.HV.goal);
        if ((first == null) != (group == null) || first != null && !first.species.equals(group.source)
            || delivery != null && !GardenPlan.unlocked(delivery)) return unknown();
        boolean grouped = group != null, delivered = delivery != null;

        List<ChatComponentTranslation> result = new ArrayList<>();
        result.add(
            tr(
                "header",
                tr(grouped ? "named" : "pending"),
                tr(delivered ? "done" : "pending"),
                pack.free(),
                EdenCrop.FREE_SLOTS));
        SeedAdvice choice = null;
        boolean found = false;
        for (String id : CROPS) {
            boolean registered = ledger.registered(team, IntroCrops.byId(id));
            boolean harvested = ledger.harvested(team, id);
            boolean named = grouped && group.source.equals(id);
            if (harvested && !registered || named && !harvested) return unknown();
            found |= named;
            SeedAdvice row = new SeedAdvice(id, registered, harvested, named, pack.count(id), EdenCrop.PLANTS);
            ChatComponentTranslation stage = tr(
                "stage." + row.stage.name()
                    .toLowerCase(Locale.ROOT));
            result.add(
                grouped ? tr("field", crop(id), stage, row.seeds, row.forBed)
                    : tr("row", crop(id), stage, row.seeds, row.forGroup, row.forBed));
            if (row.preferredTo(choice)) choice = row;
        }
        if (choice == null || grouped && !found) return unknown();
        result.add(next(choice, grouped, delivered, pack.otherSeeds()));
        return result;
    }

    private static ChatComponentTranslation next(SeedAdvice choice, boolean grouped, boolean delivered, boolean mixed) {
        SeedAdvice.Next next = choice.next(grouped, delivered, mixed);
        String key = "next." + next.name()
            .toLowerCase(Locale.ROOT);
        switch (next) {
            case FIND:
            case FOLLOW:
                return tr(key);
            case PAIR:
                return tr(key, crop(choice.species), choice.forGroup);
            case REPLANT:
                return tr(key, crop(choice.species), choice.forBed, EdenCrop.PLANTS);
            case EDEN:
                return tr(key, crop(choice.species), EdenCrop.PLANTS, EdenCrop.EU_PER_BED);
            default:
                return tr(key, crop(choice.species));
        }
    }

    private static List<ChatComponentTranslation> unknown() {
        return Collections.singletonList(tr("unknown"));
    }

    private static ChatComponentTranslation crop(String id) {
        return new ChatComponentTranslation("biotech.crop." + id.substring(id.indexOf(':') + 1));
    }

    private static ChatComponentTranslation tr(String key, Object... args) {
        return new ChatComponentTranslation("biotech.fieldbook." + key, args);
    }
}
