package biotech.presentation.bill;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** One direct recipe, no inventory references. Every alternative recipe starts with the same available stock. */
public final class BatchBill {

    public final long batches, output, fluid, energy;
    public final List<Line> lines;

    public static final class Line {

        public final long required, missing;

        private Line(long required, long missing) {
            this.required = required;
            this.missing = missing;
        }
    }

    /** Rows are consumables only. accepts[row][slot] is decided by the actual recipe provider. */
    public BatchBill(int requested, int perBatch, long baseEnergy, int liquid, long[] units, int[] stock,
        boolean[][] accepts) {
        if (requested <= 0 || perBatch <= 0
            || baseEnergy < 0
            || liquid < 0
            || units.length == 0
            || units.length != accepts.length) throw new IllegalArgumentException("Invalid recipe");
        batches = 1L + (requested - 1L) / perBatch;
        output = batches * perBatch;
        energy = Math.multiplyExact(batches, baseEnergy);
        fluid = batches * liquid;
        for (int count : stock) if (count < 0) throw new IllegalArgumentException("Negative stock");
        Allocation allocation = new Allocation(stock, accepts);
        List<Line> result = new ArrayList<>();
        for (int row = 0; row < units.length; row++) {
            if (units[row] <= 0 || accepts[row].length != stock.length)
                throw new IllegalArgumentException("Invalid ingredient");
            long required = Math.multiplyExact(units[row], batches);
            long missing = required;
            while (missing > 0) {
                int found = allocation
                    .claim(row, (int) Math.min(missing, Integer.MAX_VALUE), new boolean[stock.length]);
                if (found == 0) break;
                missing -= found;
            }
            result.add(new Line(required, missing));
        }
        lines = Collections.unmodifiableList(result);
    }

    /** A wildcard can give a slot back to an exact input if another slot can replace it. No double counting. */
    private static final class Allocation {

        private final int[] free;
        private final boolean[][] accepts;
        private final int[][] used;

        Allocation(int[] stock, boolean[][] accepts) {
            free = stock.clone();
            this.accepts = accepts;
            used = new int[accepts.length][stock.length];
        }

        int claim(int row, int limit, boolean[] visited) {
            for (int slot = 0; slot < free.length; ++slot) {
                if (visited[slot] || !accepts[row][slot]) continue;
                visited[slot] = true;
                int count = Math.min(free[slot], limit);
                if (count > 0) {
                    free[slot] -= count;
                } else {
                    for (int other = 0; other < used.length; ++other) {
                        if (other == row || used[other][slot] == 0) continue;
                        count = claim(other, Math.min(used[other][slot], limit), visited);
                        if (count > 0) {
                            used[other][slot] -= count;
                            break;
                        }
                    }
                }
                if (count > 0) {
                    used[row][slot] += count;
                    return count;
                }
            }
            return 0;
        }
    }
}
