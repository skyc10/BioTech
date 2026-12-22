package biotech.platform.gtnh.street;

import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.NORTH;
import static net.minecraftforge.common.util.ForgeDirection.SOUTH;
import static net.minecraftforge.common.util.ForgeDirection.WEST;

import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.persistence.FlytrapLedger;

/** One party at a district plaque. Keep only the binding between visits and reopen both parties at settlement. */
public final class WindowPorts {

    /** No held item, stock, inventory wrapper or strong reference to a player, world or tile survives in an offer. */
    public static final class Binding {

        private final boolean buyer;
        private final Predicate<StreetPorts> anchor;

        private Binding(boolean buyer, StreetPorts ports) {
            this.buyer = buyer;
            anchor = ports.anchor();
        }
    }

    private final StreetPorts ports;
    private final boolean buyer;
    private final int stock, room;
    private boolean used;

    private WindowPorts(StreetPorts ports, boolean buyer, int stock, int room) {
        this.ports = ports;
        this.buyer = buyer;
        this.stock = stock;
        this.room = room;
    }

    static ItemStack window() {
        return Works.stack("biotech:ring_window");
    }

    static ItemStack ingot() {
        return new ItemStack(Items.gold_ingot);
    }

    public static WindowPorts open(boolean buyer, World world, int x, int y, int z, EntityPlayer actor, UUID team,
        FlytrapLedger ledger) {
        ForgeDirection source = buyer ? SOUTH : WEST;
        ForgeDirection target = buyer ? EAST : NORTH;
        StreetPorts ports = StreetPorts.open("district_sign", world, x, y, z, actor, team, ledger, source, target);
        if (ports == null) return null;
        ItemStack give = buyer ? ingot() : window();
        ItemStack take = buyer ? window() : ingot();
        if (!pure(ports.contents(source), give) || !pure(ports.contents(target), take)) return null;
        return new WindowPorts(ports, buyer, ports.count(source, give), ports.room(target, take));
    }

    private static boolean pure(ItemStack[] stacks, ItemStack sample) {
        if (stacks.length == 0 || !PortBatch.plain(sample)) return false;
        for (ItemStack stack : stacks)
            if (stack != null && (!PortBatch.plain(stack) || !sample.isItemEqual(stack))) return false;
        return true;
    }

    public int stock() {
        return used ? 0 : stock;
    }

    public int room() {
        return used ? 0 : room;
    }

    public Binding binding() {
        return new Binding(buyer, ports);
    }

    public boolean same(Binding previous) {
        return !used && previous != null && previous.buyer == buyer && previous.anchor.test(ports);
    }

    public boolean valid() {
        return !used && ports.valid();
    }

    /** Both visits are single-use. The caller must provide a read-only order check for before and after the write. */
    public static boolean settle(WindowPorts buyer, WindowPorts seller, int windows, int gold,
        BooleanSupplier authorized) {
        if (buyer == null || seller == null || !buyer.buyer || seller.buyer || buyer.used || seller.used) return false;
        buyer.used = seller.used = true;
        return windows > 0 && gold > 0
            && windows <= buyer.room
            && windows <= seller.stock
            && gold <= seller.room
            && gold <= buyer.stock
            && buyer.ports.exchange(seller.ports, windows, gold, authorized);
    }

    static boolean exchange(PortBatch buyer, PortBatch seller, ItemStack window, ItemStack ingot, int windows, int gold,
        BooleanSupplier authorized) {
        if (buyer == null || seller == null
            || authorized == null
            || windows <= 0
            || gold <= 0
            || !pure(buyer.contents(SOUTH), ingot)
            || !pure(buyer.contents(EAST), window)
            || !pure(seller.contents(WEST), window)
            || !pure(seller.contents(NORTH), ingot)
            || window.isItemEqual(ingot)) return false;
        PortBatch joint = PortBatch.join(buyer, seller);
        return joint != null && joint.move(WEST, EAST, window, windows)
            && joint.move(SOUTH, NORTH, ingot, gold)
            && joint.commit(authorized);
    }
}
