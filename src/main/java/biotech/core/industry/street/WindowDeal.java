package biotech.core.industry.street;

import java.util.UUID;
import java.util.function.BooleanSupplier;

/** One local request. The only settlement authority is a fresh, explicitly accepted quote for this instance. */
public final class WindowDeal {

    public static final int MAX = 64, LIFETIME = 2400, CONSENT = 200;
    public final UUID buyer;
    public final int demand, unit;
    public final long opened;
    private long seen;
    private int remaining, revision;
    private boolean closed, settling;
    private Offer signed;

    public WindowDeal(UUID buyer, int windows, int payment, long now) {
        if (buyer == null || windows < 1
            || windows > MAX
            || payment < 1
            || payment > MAX
            || payment % windows != 0
            || now < 0) throw new IllegalArgumentException("Invalid window request");
        this.buyer = buyer;
        demand = remaining = windows;
        unit = payment / windows;
        opened = seen = now;
    }

    public int remaining() {
        return remaining;
    }

    /** The original deadline also applies to a partially filled request. */
    public int left(long now) {
        if (closed || now < seen || now - opened >= LIFETIME) return 0;
        return LIFETIME - (int) (now - opened);
    }

    public boolean active(long now) {
        if (left(now) == 0) {
            close();
            return false;
        }
        seen = now;
        if (signed != null && now - signed.tick >= CONSENT) withdraw();
        return true;
    }

    public void close() {
        closed = true;
        signed = null;
    }

    public void withdraw() {
        if (settling) close();
        signed = null;
        revision++;
    }

    /** Counts only. The platform retains separate references to the original owners and physical ports. */
    public static final class Stock {

        private final int payment, windowRoom, stock, goldRoom;

        public Stock(int payment, int windowRoom, int stock, int goldRoom) {
            this.payment = payment;
            this.windowRoom = windowRoom;
            this.stock = stock;
            this.goldRoom = goldRoom;
        }

        private boolean same(Stock current) {
            return current != null && current.payment == payment
                && current.windowRoom == windowRoom
                && current.stock == stock
                && current.goldRoom == goldRoom;
        }
    }

    public static final class Review {

        private final WindowDeal order;
        private final int revision;
        private final Stock stock;
        public final UUID seller;
        public final int maximum;
        public final long tick;

        private Review(WindowDeal order, UUID seller, Stock stock, long tick) {
            this.order = order;
            this.seller = seller;
            this.stock = stock;
            this.tick = tick;
            revision = order.revision;
            int capacity = Math.min(stock.stock, stock.goldRoom / order.unit);
            maximum = Math.min(Math.min(order.remaining, stock.windowRoom), capacity);
        }
    }

    public static final class Offer {

        public final UUID seller;
        public final int windows, payment;
        public final long tick;
        private final Stock stock;

        private Offer(Review review, int windows, long tick) {
            seller = review.seller;
            this.windows = windows;
            payment = windows * review.order.unit;
            this.tick = tick;
            stock = review.stock;
        }
    }

    public Review review(UUID seller, Stock stock, long now) {
        if (settling || !active(now)
            || signed != null
            || seller == null
            || stock == null
            || stock.payment != remaining * unit
            || stock.windowRoom < 0
            || stock.stock < 0
            || stock.goldRoom < 0) return null;
        return new Review(this, seller, stock, now);
    }

    public Offer sign(Review review, UUID seller, int windows, Stock current, long now) {
        if (settling || !active(now)
            || signed != null
            || review == null
            || review.order != this
            || review.revision != revision
            || !review.seller.equals(seller)
            || now <= review.tick
            || now - review.tick >= CONSENT
            || windows < 1
            || windows > review.maximum
            || !review.stock.same(current)) return null;
        signed = new Offer(review, windows, now);
        return signed;
    }

    public Offer offer() {
        return signed;
    }

    /** Read-only guard for both sides of the physical transfer. The inventories change during that transfer. */
    public boolean authorizes(Offer offer) {
        return settling && !closed && offer != null && signed == offer;
    }

    /** Only the buyer may confirm. A failed or uncertain physical commit always ends this order. */
    public boolean confirm(Offer offer, UUID actor, Stock current, long now, BooleanSupplier transfer) {
        if (settling || !active(now)
            || !buyer.equals(actor)
            || offer == null
            || signed != offer
            || now <= offer.tick
            || transfer == null) return false;
        if (!offer.stock.same(current)) {
            withdraw();
            return false;
        }
        settling = true;
        boolean paid = false;
        try {
            paid = transfer.getAsBoolean() && authorizes(offer);
            if (!paid) return false;
            remaining -= offer.windows;
            return true;
        } finally {
            settling = false;
            withdraw();
            if (!paid || remaining == 0) close();
        }
    }
}
