package biotech.platform.gtnh;

import java.time.Instant;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatAllowedCharacters;
import net.minecraft.util.ChatComponentTranslation;

import biotech.content.gtnh.SifterOrgans;
import biotech.content.plan.SifterGrowth;
import biotech.core.progress.MachineRegistry.Plate;
import biotech.integrations.cropsnh.CropEvidence;
import biotech.integrations.cropsnh.CropEvidence.Sample;
import biotech.platform.gtnh.persistence.FlytrapLedger;

/** Stateless team readers. Works checks the actual block and reach before dispatching on the server. */
final class RecordsStation {

    private static final String[] CROPS = { CropEvidence.WHEAT, CropEvidence.CARROT, CropEvidence.POTATO,
        CropEvidence.PLATINA };

    private RecordsStation() {}

    static boolean activate(String name, EntityPlayer player, UUID team, FlytrapLedger ledger) {
        if (!"nameplate_bench".equals(name) && !"museum".equals(name) && !"life_index".equals(name)) return false;
        if (player == null || !InteractionAccess.online(player.worldObj, player)) return true;
        if (team == null || !team.equals(FlytrapTile.teamOf(player))) {
            player.addChatMessage(new ChatComponentTranslation("biotech.project.offline"));
            return true;
        }
        inspect(name, ledger, team, player.getHeldItem(), player::addChatMessage);
        return true;
    }

    static void inspect(String name, FlytrapLedger ledger, UUID team, ItemStack held,
        Consumer<ChatComponentTranslation> send) {
        if (ledger == null || !ledger.available() || team == null || !team.equals(ledger.resolve(team))) {
            send.accept(new ChatComponentTranslation("biotech.project.offline"));
        } else if ("life_index".equals(name)) {
            index(ledger, team, held, send);
        } else {
            UUID id = held == null ? ledger.veteran(team) : carried(held);
            send.accept(history(ledger, team, id, "museum".equals(name)));
        }
    }

    private static UUID carried(ItemStack stack) {
        // accepts checks type, quantity, tag type and canonical UUID spelling. Never trust a carried name.
        if (!stack.hasTagCompound() || !stack.getTagCompound()
            .hasKey(SifterOrgans.PLATE_KEY) || !SifterOrgans.accepts(stack)) return null;
        return UUID.fromString(
            stack.getTagCompound()
                .getString(SifterOrgans.PLATE_KEY));
    }

    static ChatComponentTranslation history(FlytrapLedger ledger, UUID team, UUID id, boolean museum) {
        Plate plate = ledger.ownedPlate(team, id);
        if (plate == null) return message("missing");
        String name = ChatAllowedCharacters.filerAllowedCharacters(plate.name);
        if (name.length() > 64) name = name.substring(0, 64);
        long work = plate.units();
        ChatComponentTranslation entry;
        if (museum) {
            entry = message(
                "museum",
                name,
                plate.locations()
                    .size() - 1,
                message(plate.host() == null ? "detached" : "bound"),
                plate.lastSequence());
            entry.appendSibling(message("processed", work));
        } else {
            entry = message(
                "plate",
                name,
                Instant.ofEpochMilli(plate.firstSeen)
                    .toString(),
                work);
        }
        // A history lookup cannot verify a live controller. Quote only what this plate would give if fitted.
        int speed = SifterGrowth.bonusPercent(work);
        int remaining = SifterGrowth.nextUnits(work);
        entry.appendSibling(remaining == 0 ? message("sifter.max", speed) : message("sifter.next", speed, remaining));
        return entry;
    }

    private static void index(FlytrapLedger ledger, UUID team, ItemStack held,
        Consumer<ChatComponentTranslation> send) {
        if (held == null) {
            send.accept(message("total", ledger.species(team)));
            for (String crop : CROPS) send.accept(status(ledger, team, crop));
        } else {
            Sample sample = CropEvidence.sample(held, false);
            send.accept(sample == null ? message("unidentified") : status(ledger, team, sample.species));
        }
    }

    private static ChatComponentTranslation status(FlytrapLedger ledger, UUID team, String crop) {
        String key;
        if (ledger.harvested(team, crop)) key = "harvested";
        else if (!ledger.canHarvest(team, crop)) key = "unknown";
        // HarvestEvents verifies the three vanilla crops only. Never suggest harvesting Platina in a field.
        else key = CropEvidence.PLATINA.equals(crop) ? "specimen" : "awaiting";
        return message(key, Works.cropName(crop));
    }

    private static ChatComponentTranslation message(String key, Object... args) {
        return new ChatComponentTranslation("biotech.records." + key, args);
    }
}
