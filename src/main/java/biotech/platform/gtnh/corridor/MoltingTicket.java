package biotech.platform.gtnh.corridor;

import java.lang.ref.WeakReference;

import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;

import biotech.content.gtnh.corridor.CorridorParts;

/** A short-lived inspection. Never retain a server session, tile or chunk while waiting for the paper click. */
final class MoltingTicket {

    private final WeakReference<Object> connection;
    private final Object station;
    private final long revision, tick;
    private final Inventory[] ports;
    private final ItemStack filter, returnFilter;

    MoltingTicket(Object connection, Object station, long revision, long tick, ItemStack filter, ItemStack returnFilter,
        IInventory... ports) {
        this.connection = new WeakReference<>(connection);
        this.station = station;
        this.revision = revision;
        this.tick = tick;
        this.filter = ItemStack.copyItemStack(filter);
        this.returnFilter = ItemStack.copyItemStack(returnFilter);
        this.ports = new Inventory[ports.length];
        for (int i = 0; i < ports.length; ++i) this.ports[i] = new Inventory(ports[i]);
    }

    boolean current(Object connection, Object station, long revision, long tick, ItemStack filter,
        ItemStack returnFilter, IInventory... ports) {
        if (connection == null || connection != this.connection.get()
            || station != this.station
            || revision != this.revision
            || tick < this.tick
            || tick - this.tick >= CorridorParts.CONFIRM_TICKS
            || !ItemStack.areItemStacksEqual(this.filter, filter)
            || !ItemStack.areItemStacksEqual(this.returnFilter, returnFilter)
            || ports.length != this.ports.length) return false;
        for (int i = 0; i < ports.length; ++i) if (!this.ports[i].same(ports[i])) return false;
        return true;
    }

    private static final class Inventory {

        private final WeakReference<IInventory> source;
        private final ItemStack[] slots;

        Inventory(IInventory bus) {
            source = new WeakReference<>(bus);
            slots = new ItemStack[bus.getSizeInventory()];
            for (int i = 0; i < slots.length; ++i) slots[i] = ItemStack.copyItemStack(bus.getStackInSlot(i));
        }

        boolean same(IInventory bus) {
            if (bus == null || bus != source.get() || bus.getSizeInventory() != slots.length) return false;
            for (int i = 0; i < slots.length; ++i) {
                if (!ItemStack.areItemStacksEqual(slots[i], bus.getStackInSlot(i))) return false;
            }
            return true;
        }
    }
}
