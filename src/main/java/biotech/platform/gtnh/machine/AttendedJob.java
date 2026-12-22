package biotech.platform.gtnh.machine;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.world.WorldServer;

import biotech.platform.gtnh.persistence.FlytrapLedger;

/** A short, opt-in, local shift. No inventory or future output is owned by the shift. */
public interface AttendedJob {

    enum Step {
        /** One actual, fully committed hand-off. */
        SENT,
        /** Retry after an ordinary production wait, without promising any stock. */
        WAIT,
        /** Supply target reached. */
        DONE,
        /** Physical identity, permissions or a confirmed setting changed. Stop without retrying. */
        STOP
    }

    /** Called on the logical server while the operator is present and empty-handed. */
    Step tryOnce();

    @FunctionalInterface
    interface Factory {

        /** Read-only inspection made while the operator is holding ordinary redstone torches. */
        AttendedJob prepare(String name, WorldServer world, int x, int y, int z, EntityPlayerMP owner, UUID team,
            FlytrapLedger ledger);
    }
}
