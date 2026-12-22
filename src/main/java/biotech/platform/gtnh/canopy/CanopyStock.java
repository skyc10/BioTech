package biotech.platform.gtnh.canopy;

import static biotech.platform.gtnh.canopy.CanopyStation.message;
import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.WEST;

import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraftforge.common.util.ForgeDirection;

import biotech.content.gtnh.canopy.CanopyRecipes;
import biotech.content.plan.CanopyPlan.Shelf;
import biotech.integrations.cropsnh.CropEvidence;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.util.GTUtility;

/** Replenish an authorized receiving bus from the 27 ordinary backpack slots. No hotbar or extra slots. */
final class CanopyStock {

    private final CanopyStation site;
    private final InventoryPlayer inventory;
    private final ItemStack[] slots;
    private final int hand;
    private final ItemStack sample;
    private final Shelf shelf;
    private final ForgeDirection face;

    private CanopyStock(CanopyStation site, Shelf shelf) {
        this.site = site;
        this.shelf = shelf;
        inventory = site.owner.inventory;
        slots = inventory.mainInventory;
        hand = inventory.currentItem;
        sample = slots[hand].copy();
        face = shelf == Shelf.WHEAT ? EAST : WEST;
    }

    static ChatComponentTranslation deposit(CanopyStation site) {
        Shelf shelf = CanopyRecipes.shelf(site.owner.getHeldItem());
        if (shelf == null) return message("sample");
        if (shelf == Shelf.WHEAT && !site.harvested(CropEvidence.WHEAT)) return message("wheat");
        return new CanopyStock(site, shelf).send();
    }

    private MTEHatchInputBus receiver() {
        if (shelf == Shelf.WHEAT && !site.part(2, 0, 0, "digester")) return null;
        MTEHatchInputBus bus = site.port(face.offsetX, face, MTEHatchInputBus.class);
        if (bus == null || bus.mRecipeMap != null || !bus.allowSelectCircuit()) return null;
        ItemStack ghost = bus.getStackInSlot(bus.getCircuitSlot());
        if (!ItemStack.areItemStacksEqual(ghost, GTUtility.getIntegratedCircuit(shelf.selector))) return null;
        // A shelf is for one exact variety. Ignore the ghost slot, reject mixed or protected contents.
        for (int i = 0; i < bus.getSizeInventory(); i++) {
            if (!slot(bus, i)) continue;
            ItemStack item = bus.getStackInSlot(i);
            if (item != null && (!sample.isItemEqual(item) || CanopyRecipes.shelf(item) != shelf
                || item.stackSize > bus.getStackSizeLimit(i, item))) return null;
        }
        return bus;
    }

    private boolean connected(MTEHatchInputBus bus) {
        return site.current() && receiver() == bus
            && inventory == site.owner.inventory
            && slots == inventory.mainInventory
            && inventory.currentItem == hand
            && ItemStack.areItemStacksEqual(sample, site.owner.getHeldItem())
            && (shelf != Shelf.WHEAT || site.harvested(CropEvidence.WHEAT));
    }

    private static boolean slot(MTEHatchInputBus bus, int index) {
        return index != bus.getCircuitSlot() && bus.isValidSlot(index);
    }

    private ChatComponentTranslation send() {
        MTEHatchInputBus bus = receiver();
        if (bus == null) return message(shelf == Shelf.WHEAT ? "east" : "west", shelf.selector);
        CanopyCargo cargo = new CanopyCargo(shelf, sample, inventory, bus, i -> slot(bus, i));
        if (cargo.amount == 0)
            return cargo.stored >= shelf.target ? message("full", shelf.target) : message("reserve", sample.stackSize);
        ItemStack lot = sample.copy();
        lot.stackSize = cargo.amount;
        int target = seat(bus, lot);
        if (target < 0) return message("blocked");
        boolean accepted = cargo.send(
            target,
            () -> connected(bus) && seat(bus, lot) == target,
            () -> connected(bus) && bus.getBaseMetaTileEntity()
                .canExtractItem(target, bus.getStackInSlot(target), face.ordinal()));
        return accepted ? message("sent", cargo.amount, cargo.stored + cargo.amount, sample.stackSize)
            : message("changed");
    }

    /** A single accepted slot avoids bypassing GT's one-stack filter with a multi-slot insertion. */
    private int seat(MTEHatchInputBus bus, ItemStack lot) {
        for (int pass = 0; pass <= 1; pass++) {
            for (int i = 0; i < bus.getSizeInventory(); i++) {
                if (!slot(bus, i)) continue;
                ItemStack current = bus.getStackInSlot(i);
                if ((current == null) != (pass == 1)) continue;
                int occupied = current == null ? 0 : current.stackSize;
                if (bus.getStackSizeLimit(i, lot) - occupied >= lot.stackSize && bus.getBaseMetaTileEntity()
                    .canInsertItem(i, lot, face.ordinal())) return i;
            }
        }
        return -1;
    }
}
