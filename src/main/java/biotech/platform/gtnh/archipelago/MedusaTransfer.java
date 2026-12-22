package biotech.platform.gtnh.archipelago;

import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.IntToLongFunction;
import java.util.function.Predicate;

import net.minecraft.item.ItemStack;

import biotech.content.gtnh.archipelago.ReefRecipes;
import biotech.core.industry.archipelago.MedusaPool;
import biotech.core.industry.archipelago.MedusaPool.Choice;
import biotech.core.industry.archipelago.MedusaPool.Plan;
import biotech.platform.gtnh.platinum.BusPlan;

/** The unselected queue participates in stale-stock checks but never has an item taken from it. */
final class MedusaTransfer {

    private final BusPlan west, east, receiver;
    private final ItemStack rod;
    final Plan plan;

    MedusaTransfer(MedusaPool pool, BusPlan west, BusPlan east, BusPlan receiver, ItemStack rod, boolean authorized) {
        this.west = west;
        this.east = east;
        this.receiver = receiver;
        this.rod = rod;
        plan = pool.plan(west.count(rod), east.count(rod), receiver.count(rod), ReefRecipes.RODS, authorized);
    }

    String status() {
        return plan.choice.name()
            .toLowerCase(Locale.ROOT);
    }

    String send(IntToLongFunction room, BooleanSupplier ready, BooleanSupplier connected,
        Predicate<MedusaPool> settle) {
        if (plan.amount == 0) return status();
        BusPlan source = plan.choice == Choice.ORDINARY ? west : east;
        if (!source.move(receiver, rod, plan.amount, room)) return "blocked";
        return BusPlan.commitChecked(ready, connected, () -> settle.test(plan.after), west, east, receiver) ? status()
            : "changed";
    }
}
