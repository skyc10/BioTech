package biotech.platform.gtnh.planet;

import java.util.UUID;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;

import biotech.content.gtnh.ark.ArkRecipes;
import biotech.content.gtnh.lunar.LunarCatalog;
import biotech.content.gtnh.lunar.LunarCatalog.Sample;
import biotech.content.plan.Era;
import biotech.core.campaign.Progression.Proof;
import biotech.integrations.cropsnh.Platina;

/** A shopping list for the next physical operation. No reservations, equipment scans or projected stock. */
final class HomeSupplies {

    private final ItemStack[] slots;

    HomeSupplies(ItemStack[] slots) {
        this.slots = slots;
    }

    static ChatComponentTranslation line(String key, Object... args) {
        return new ChatComponentTranslation("biotech.home." + key, args);
    }

    int lacking(ItemStack sample, int needed) {
        if (sample == null || sample.getItem() == null || sample.stackSize != 1) return -1;
        for (int i = 0; i < 36 && needed > 0; i++) {
            ItemStack actual = slots[i];
            if (actual != null && sample.isItemEqual(actual)
                && ItemStack.areItemStackTagsEqual(sample, actual)
                && actual.stackSize > 0
                && actual.stackSize <= Math.min(64, actual.getMaxStackSize())) {
                needed -= Math.min(needed, actual.stackSize);
            }
        }
        return needed;
    }

    private Object need(ItemStack sample) {
        int missing = lacking(sample, 1);
        return missing < 0 ? line("unknown") : missing;
    }

    int space(int count) {
        for (int i = 0; i < 36 && count > 0; i++) if (slots[i] == null) count--;
        return count;
    }

    ChatComponentTranslation study() {
        return line("study", need(LunarCatalog.moonstone()), need(LunarCatalog.ore()));
    }

    ChatComponentTranslation next(UUID project, Era paid, Proof sail, boolean seed, boolean booked, boolean port) {
        if (paid == null) return line(
            "grow",
            need(LunarCatalog.silver()),
            need(Platina.findLeaf()),
            need(new ItemStack(Items.water_bucket)),
            space(2),
            Era.UHV.voltage);
        if (paid == Era.UHV) return line(
            "rebuild",
            need(Sample.LOCAL.stack(project)),
            need(Sample.ESSENCE.stack(project)),
            need(new ItemStack(Items.water_bucket)),
            space(1),
            Era.UEV.voltage);
        if (paid == Era.MAX) return line("done");
        if (!seed) return line("seed");
        if (paid == Era.UEV) {
            int wires = lacking(ArkRecipes.wire(), ArkRecipes.WIRE);
            return line(
                "weave",
                need(Sample.LOCAL.stack(project)),
                wires < 0 ? line("unknown") : wires,
                ArkRecipes.WEAVE);
        }
        if (paid == Era.UXV) return line("create", need(ArkRecipes.fruit(project, sail.receipt)), ArkRecipes.CREATION);
        if (port) return line("harbour");
        return line(
            booked ? "ignite" : "reserve",
            need(new ItemStack(booked ? Items.flint : Items.paper)),
            ArkRecipes.IGNITION,
            ArkRecipes.INSTRUMENTS + ArkRecipes.PUMP);
    }
}
