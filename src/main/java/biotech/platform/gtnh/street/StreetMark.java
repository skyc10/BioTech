package biotech.platform.gtnh.street;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;

import biotech.content.plan.ProjectCatalog;
import biotech.core.industry.street.StreetVisit;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.persistence.FlytrapLedger;

/** The plaque presents the caller's own receipts. A receipt never authorizes another movement. */
public final class StreetMark {

    private StreetMark() {}

    /** Invoked once on a successful, fully committed transaction. No writable inventory is retained. */
    static void record(StreetPorts ports) {
        try {
            if (!InteractionAccess.online(ports.world, ports.actor)
                || !ports.team.equals(FlytrapTile.teamOf(ports.actor))) return;
            List<StreetNotes.Move> moves = new ArrayList<>(2);
            for (StreetPorts.Transfer item : ports.transfers()) {
                moves.add(new StreetNotes.Move(item.from, item.to, item.sample, item.amount));
            }
            StreetNotes notes = StreetNotes.append(
                ports.actor.getEntityData(),
                ports.actor.getUniqueID(),
                ports.team,
                ports.world.provider.dimensionId,
                ports.x,
                ports.y,
                ports.z,
                ports.world.getTotalWorldTime(),
                ports.name,
                moves);
            if (notes != null && notes.unlocked) ports.actor.addChatMessage(tr("open"));
        } catch (RuntimeException | LinkageError unavailable) {
            // Do not roll back a settled order or tell the player to send a second batch on a chat failure.
        }
    }

    public static boolean activate(String name, World world, int x, int y, int z, EntityPlayer actor, UUID team,
        FlytrapLedger ledger) {
        if (!"district_sign".equals(name)) return false;
        if (!InteractionAccess.online(world, actor)) return true;
        try {
            StreetPorts plaque = StreetPorts.open(name, world, x, y, z, actor, team, ledger);
            if (plaque == null || !plaque.valid()) {
                actor.addChatMessage(tr("denied"));
                return true;
            }
            ItemStack held = actor.getHeldItem();
            if (held != null && (held.getItem() != Items.book || held.getItemDamage() != 0)) {
                actor.addChatMessage(new ChatComponentTranslation("biotech.project.district_sign.hint"));
                return true;
            }
            StreetNotes notes = StreetNotes.read(actor.getEntityData(), actor.getUniqueID(), team);
            for (ChatComponentTranslation line : summary(notes, held != null)) actor.addChatMessage(line);
        } catch (RuntimeException | LinkageError unavailable) {
            actor.addChatMessage(tr("unavailable"));
        }
        return true;
    }

    static List<ChatComponentTranslation> summary(StreetNotes notes, boolean dispatch) {
        List<ChatComponentTranslation> lines = new ArrayList<>();
        if (notes == null) lines.add(tr("unavailable"));
        else if (notes.latest == null) lines.add(tr("empty"));
        else if (dispatch || notes.completed == null) {
            for (StreetVisit entry : notes.latestTransfers) {
                lines.add(tr("ship", label(entry), entry.x, entry.y, entry.z, material(entry), entry.amount));
                lines.add(place(entry));
            }
            if (notes.completed == null) lines.add(tr("wait"));
        } else {
            StreetVisit from = notes.completed.first, to = notes.completed.second;
            lines.add(tr("link", label(from), material(from), from.amount, label(to), to.amount));
            lines.add(place(from));
            lines.add(tr("spot", from.x, from.y, from.z, to.x, to.y, to.z, to.tick - from.tick));
            lines.add(tr("scope"));
        }
        return lines;
    }

    private static ChatComponentTranslation label(StreetVisit v) {
        return new ChatComponentTranslation("tile.biotech." + v.station + ".name");
    }

    /** Do not reconstruct items from disk or invoke another mod's display methods. */
    private static Object material(StreetVisit v) {
        if ("minecraft:glass".equals(v.item) && v.meta == 0) return new ChatComponentTranslation("tile.glass.name");
        if ("minecraft:glass_pane".equals(v.item) && v.meta == 0)
            return new ChatComponentTranslation("tile.thinGlass.name");
        if (v.item.startsWith("biotech:")) {
            ProjectCatalog.Part part = Works.catalog()
                .variants(v.item.substring("biotech:".length()))
                .get(v.meta);
            if (part != null) return new ChatComponentTranslation("tile.biotech." + part.name + ".name");
        }
        return v.item + " #" + v.meta;
    }

    private static ChatComponentTranslation place(StreetVisit v) {
        return tr("place", v.dimension, v.busX, v.y, v.busZ);
    }

    private static ChatComponentTranslation tr(String key, Object... args) {
        return new ChatComponentTranslation("biotech.sign." + key, args);
    }
}
