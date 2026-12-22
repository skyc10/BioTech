package biotech.platform.gtnh.street;

import java.util.function.Predicate;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.street.SplitMaterials;
import biotech.core.industry.street.SplitTap;
import biotech.platform.gtnh.machine.ShiftManager;

/** Retain the approved hardware and one item identity, never a visit, a stack or an unsettled move. */
final class SplitWatch {

    private final Predicate<StreetPorts> anchor;
    private Item item;
    private int meta;

    SplitWatch(Predicate<StreetPorts> anchor) {
        this.anchor = anchor;
    }

    /** An initially empty feed may wait for its first eligible material. A changed grade needs a new shift. */
    boolean accepts(ItemStack sample) {
        if (!SplitMaterials.plain(sample)) return false;
        if (item == null) {
            item = sample.getItem();
            meta = sample.getItemDamage();
        }
        return sample.getItem() == item && sample.getItemDamage() == meta;
    }

    boolean current(StreetPorts visit) {
        return visit != null && anchor.test(visit)
            && visit.actor.getHeldItem() == null
            && ShiftManager.current(visit.world, visit.x, visit.y, visit.z, visit.actor);
    }

    /** A second visit on this tick would be absent from the plaque. Defer without using a successful hand-off. */
    static boolean ready(StreetPorts visit, SplitTap tap) {
        long tick = visit.world.getTotalWorldTime();
        if (tap != null && !tap.ready(visit.x, visit.y, visit.z, tick)) return false;
        StreetNotes notes = StreetNotes.read(visit.actor.getEntityData(), visit.actor.getUniqueID(), visit.team);
        return separate(notes, visit.world.provider.dimensionId, tick);
    }

    static boolean separate(StreetNotes notes, int dimension, long tick) {
        return notes == null || notes.latest == null || notes.latest.dimension != dimension || notes.latest.tick < tick;
    }
}
