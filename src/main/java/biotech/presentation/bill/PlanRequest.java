package biotech.presentation.bill;

import java.util.Arrays;

/** A page link contains only the validated short ID and numeric query, never an inventory or player ID. */
public final class PlanRequest {

    public static final int PAGE_SIZE = 6;
    public static final int MAX_PAGES = 20;
    public final boolean set, add;
    public final String name;
    public final int quantity, page;

    public PlanRequest(String... args) {
        if (args.length < 2 || !"plan".equalsIgnoreCase(args[0])) throw new IllegalArgumentException("Expected plan");
        add = "add".equalsIgnoreCase(args[1]);
        set = add || "set".equalsIgnoreCase(args[1]);
        int first = set ? 2 : 1;
        int count = args.length - first;
        if (count < 1 || count > 3) throw new IllegalArgumentException("Expected target, quantity and page");
        BillRequest request = new BillRequest(Arrays.copyOfRange(args, first, first + Math.min(count, 2)));
        name = request.name;
        quantity = request.quantity;
        if (name == null || name.length() > 63 || quantity > 4096) throw new IllegalArgumentException("Invalid target");
        String number = count == 3 ? args[first + 2] : "1";
        if (!number.matches("[1-9][0-9]?")) throw new IllegalArgumentException("Invalid page");
        page = Integer.parseInt(number);
        if (page > MAX_PAGES) throw new IllegalArgumentException("Too many pages");
    }

    public String command(int target) {
        if (target < 1 || target > MAX_PAGES) throw new IllegalArgumentException("Invalid page");
        return "/biobill plan " + (add ? "add " : set ? "set " : "") + name + " " + quantity + " " + target;
    }
}
