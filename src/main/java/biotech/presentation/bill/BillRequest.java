package biotech.presentation.bill;

import java.util.Locale;

/** A null name asks for the held product. Quantities always describe new output, never recipe runs. */
public final class BillRequest {

    public final String name;
    public final int quantity;

    public BillRequest(String... args) {
        if (args.length > 2) throw new IllegalArgumentException("Expected a product and a count");
        boolean held = args.length == 0 || args.length == 1 && args[0].matches("[0-9]+");
        name = held ? null : args[0].toLowerCase(Locale.ROOT);
        if (name != null && !name.matches("[a-z][a-z0-9_]*"))
            throw new IllegalArgumentException("Expected a short product ID");
        if (args.length == (held ? 0 : 1)) {
            quantity = 1;
        } else {
            String count = args[args.length - 1];
            if (!count.matches("[0-9]+")) throw new IllegalArgumentException("Expected a count");
            quantity = Integer.parseInt(count);
            if (quantity <= 0) throw new IllegalArgumentException("Expected a positive count");
        }
    }
}
