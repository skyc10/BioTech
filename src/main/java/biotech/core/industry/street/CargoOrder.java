package biotech.core.industry.street;

/** A request for one local handoff. No stock, credit or claim on a future transfer is held here. */
public final class CargoOrder {

    public static final int LIMIT = 64, MAX_ORDERS = 4;
    public static final int DUE = 1200, GRACE = 1200;

    public enum Goods {
        GLASS,
        REINFORCED,
        PLATE,
        WINDOW
    }

    public enum Status {
        GATHER,
        BLOCKED,
        FULL,
        PARTIAL
    }

    public final Goods goods;
    public final int target;
    public final long start;
    private long seen;
    private boolean closed;

    public CargoOrder(Goods goods, int target, long now) {
        if (goods == null || target < 1 || target > LIMIT || now < 0)
            throw new IllegalArgumentException("Invalid cargo request");
        this.goods = goods;
        this.target = target;
        start = seen = now;
    }

    /** A clock rollback or a missed window permanently voids this request. */
    public boolean active(long now) {
        if (!closed && now >= seen && now - start < DUE + GRACE) {
            seen = now;
            return true;
        }
        closed = true;
        return false;
    }

    /** After the due tick a single smaller delivery is allowed, including when the receiver is nearly full. */
    public Quote quote(long now, int stock, int room) {
        if (!active(now) || stock < 0 || room < 0) return null;
        int elapsed = (int) (now - start);
        boolean late = elapsed >= DUE;
        int amount = Math.min(target, Math.min(stock, room));
        Status status;
        if (amount == target) status = Status.FULL;
        else if (late && amount > 0) status = Status.PARTIAL;
        else if (room == 0 || (!late && room < target)) status = Status.BLOCKED;
        else status = Status.GATHER;
        int offered = late || amount == target ? amount : 0;
        return new Quote(status, stock, room, late, (late ? DUE + GRACE : DUE) - elapsed, offered);
    }

    /** An attempted commit, even if its outcome is uncertain, may never be replayed as a new transfer. */
    public boolean claim(Quote quote, long now) {
        if (quote == null || quote.source() != this || quote.at != now || quote.amount <= 0 || !active(now))
            return false;
        closed = true;
        return true;
    }

    public final class Quote {

        public final Status status;
        public final int stock, room, remaining, amount;
        public final boolean late;
        private final long at = seen;

        private Quote(Status status, int stock, int room, boolean late, int remaining, int amount) {
            this.status = status;
            this.stock = stock;
            this.room = room;
            this.late = late;
            this.remaining = remaining;
            this.amount = amount;
        }

        private CargoOrder source() {
            return CargoOrder.this;
        }
    }
}
