package biotech.platform.gtnh.corridor;

import java.util.function.BooleanSupplier;

import biotech.platform.gtnh.platinum.BusPlan;

/** Single server callback. Write only detached ordinary GT plans and settle the station last. */
final class CorridorExchange {

    private CorridorExchange() {}

    static boolean commit(BooleanSupplier connected, BooleanSupplier settle, BusPlan... plans) {
        return BusPlan.commitChecked(connected, connected, settle, plans);
    }
}
