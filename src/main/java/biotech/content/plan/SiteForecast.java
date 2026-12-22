package biotech.content.plan;

import static biotech.content.plan.FlytrapDrawing.FRAME;
import static biotech.content.plan.FlytrapDrawing.GLASS;
import static biotech.content.plan.FlytrapDrawing.STEM;
import static biotech.content.plan.FlytrapDrawing.STEP_EU;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import biotech.content.plan.FlytrapDrawing.Type;
import biotech.core.construction.BuildEstimate;
import biotech.core.construction.BuildPlan.Step;
import biotech.core.structure.FlytrapShape;
import biotech.core.structure.FlytrapShape.Facing;
import biotech.presentation.construction.NestingView;
import biotech.presentation.construction.NestingView.Advice;
import biotech.presentation.construction.SitePreview;
import biotech.presentation.construction.SitePreview.Line;

/** Read-only projection of an authorized construction estimate. The current pack is the minimum physical unit. */
public final class SiteForecast {

    private SiteForecast() {}

    public static SitePreview describe(FlytrapDrawing drawing, Facing front, boolean nursery, boolean automatic,
        NestingView reading, int cursor, long reused, long storedEU, long portLimit, int cap, String manual,
        String issue) {
        List<Line> now = new ArrayList<>(), next = new ArrayList<>(), keep = new ArrayList<>();
        String type = lower(drawing.type);
        Line state = new Line("state." + lower(reading.advice));
        BuildEstimate bill = reading.estimate;
        if (bill == null) {
            for (List<Line> lines : Arrays.asList(now, next, keep)) {
                lines.add(state);
                if (!issue.isEmpty()) lines.add(new Line("issue", issue));
                if (drawing.type == Type.CHILD && !nursery) lines.add(new Line("state.nursery"));
                lines.add(new Line("no_estimate"));
            }
            return new SitePreview(now, next, keep, "");
        }

        List<Step> work = new ArrayList<>();
        for (int i = cursor; i < drawing.steps.size(); i++)
            if ((reused & (1L << i)) == 0) work.add(drawing.steps.get(i));
        if (work.isEmpty() || work.size() != bill.remaining || !reading.drawing.equals(drawing.type.key))
            throw new IllegalArgumentException("Mismatched construction estimate");
        int first = work.get(0).pack;
        Map<String, Long> need = new LinkedHashMap<>();
        for (Step step : work) {
            if (step.pack != first) break;
            need.merge(step.material, 1L, Long::sum);
        }
        boolean held = !bill.held.isEmpty();
        Map<String, Long> missing = held ? Collections.emptyMap() : bill.nextTopUp;
        int units = need.values()
            .stream()
            .mapToInt(Long::intValue)
            .sum();
        long rate = Math.min(cap, portLimit);
        long packEU = units * STEP_EU;
        int through = stocked(work, held, reading);
        boolean configured = reading.advice != Advice.NURSERY && rate >= STEP_EU;
        now.add(new Line("pack", first, units, packEU));
        now.add(parts("stock", reading.stock));
        now.add(new Line("floor", reading.floor));
        now.add(parts(held ? "held" : "take", need));
        now.add(parts("buy_pack", missing));
        now.add(new Line("stocked", through, through * STEP_EU));
        now.add(new Line("supply", storedEU, rate, STEP_EU));
        now.add(new Line("charge", Math.max(0, packEU - storedEU)));
        String check;
        if (!configured) check = reading.advice == Advice.NURSERY ? "preview_only" : "underpowered";
        else if (!missing.isEmpty()) check = "shortage";
        else check = storedEU < packEU ? "top_up" : "covered";
        now.add(new Line(check));
        now.add(state);
        now.add(new Line(automatic ? "auto" : "manual"));

        next.add(new Line("gain", units, packEU));
        next.add(new Line("installed", bill.placed, bill.reused, bill.remaining));
        next.add(parts("outstanding", bill.outstanding));
        next.add(parts("buy_all", bill.topUp));
        next.add(new Line("cost", bill.remainingEU, Math.max(0, bill.remainingEU - storedEU)));
        next.add(bottleneck(bill.topUp));
        next.add(new Line("outcome." + type));
        next.add(new Line("require." + type));
        next.add(fittings(drawing, manual));
        next.add(new Line("no_rate"));
        next.add(state);

        int dx = east(front), dz = south(front);
        int x = drawing.centerX + 5 * dx, z = drawing.centerZ + 5 * dz;
        keep.add(new Line("keep." + type));
        keep.add(new Line("north"));
        keep.add(new Line("terminal", x, drawing.y, z));
        keep.add(new Line("bus", x - dz, z + dx));
        keep.add(new Line("energy", x + dz, z - dx));
        if (drawing.type == Type.CHILD) {
            keep.add(new Line("parent", x + 3 * dx, z + 3 * dz));
            keep.add(new Line("parent_note"));
        } else keep.add(new Line("reuse", bill.reused));
        if (drawing.type == Type.CROWN) {
            keep.add(new Line("sample", drawing.centerX, drawing.centerZ));
            keep.add(new Line("sample_note"));
        } else {
            keep.add(new Line("target." + lower(drawing.facing), drawing.kx, drawing.kz));
            keep.add(fittings(drawing, manual));
        }
        keep.add(new Line("separate"));
        keep.add(new Line("project"));
        return new SitePreview(now, next, keep, diagram(drawing, x, z, dx, dz));
    }

    private static String lower(Enum<?> value) {
        return value.name()
            .toLowerCase(Locale.ROOT);
    }

    private static Line fittings(FlytrapDrawing drawing, String missing) {
        if (drawing.type == Type.CROWN) return new Line("sample_only");
        return missing.isEmpty() ? new Line("fitted") : new Line("manual_parts", missing);
    }

    private static Line parts(String key, Map<String, Long> counts) {
        return new Line(
            key,
            counts.getOrDefault(FRAME, 0L),
            counts.getOrDefault(GLASS, 0L),
            counts.getOrDefault(STEM, 0L));
    }

    private static Line bottleneck(Map<String, Long> missing) {
        if (missing.isEmpty()) return new Line("no_shortage");
        if (missing.size() == 1) {
            if (missing.containsKey(FRAME)) return new Line("only_frame", missing.get(FRAME));
            if (missing.containsKey(GLASS)) return new Line("only_glass", missing.get(GLASS));
            if (missing.containsKey(STEM)) return new Line("only_stem", missing.get(STEM));
        }
        return new Line("unknown_time");
    }

    /**
     * Count the leading complete packages covered by the current inventory, including stock already held.
     * Each prefix uses the same floor accounting as the live shopping list. Never jump over a missing package.
     */
    private static int stocked(List<Step> work, boolean held, NestingView reading) {
        Map<String, Long> floors = new LinkedHashMap<>();
        for (String id : new String[] { FRAME, GLASS, STEM }) floors.put(id, (long) reading.floor);
        int inCustody = 0, end = 0;
        while (end < work.size()) {
            int pack = work.get(end).pack;
            int start = end;
            while (end < work.size() && work.get(end).pack == pack) ++end;
            if (start == 0 && held) inCustody = end;
            else if (!BuildEstimate.preview(work.subList(inCustody, end), 0, STEP_EU, reading.stock, floors).topUp
                .isEmpty()) return start;
        }
        return end;
    }

    private static int east(Facing face) {
        return face == Facing.EAST ? 1 : face == Facing.WEST ? -1 : 0;
    }

    private static int south(Facing face) {
        return face == Facing.SOUTH ? 1 : face == Facing.NORTH ? -1 : 0;
    }

    /** The child panel shows a reserved reference bay for the mother, never a promise of present output. */
    private static String diagram(FlytrapDrawing drawing, int x, int z, int dx, int dz) {
        char[] board = new char[SitePreview.SIZE * SitePreview.SIZE];
        Arrays.fill(board, ' ');
        mark(board, 0, 0, 'T');
        mark(board, -dz, dx, 'B');
        mark(board, dz, -dx, 'P');
        if (drawing.type == Type.CROWN) {
            for (Step step : drawing.steps)
                mark(board, step.x - x, step.z - z, FRAME.equals(step.material) ? 'F' : 'G');
        } else {
            for (FlytrapShape.Cell cell : FlytrapShape.cells(drawing.facing)) {
                if (cell.dy == 0) mark(board, drawing.kx + cell.dx - x, drawing.kz + cell.dz - z, cell.role.symbol);
            }
            if (drawing.type == Type.CHILD) {
                for (int a = -2; a <= 2; ++a) for (int b = -2; b <= 2; ++b)
                    mark(board, 5 * dx + a, 5 * dz + b, a == -2 * dx && b == -2 * dz ? 'A' : '+');
            }
        }
        return new String(board);
    }

    private static void mark(char[] board, int x, int z, char symbol) {
        int index = (z + SitePreview.RADIUS) * SitePreview.SIZE + x + SitePreview.RADIUS;
        if (Math.abs(x) > SitePreview.RADIUS || Math.abs(z) > SitePreview.RADIUS || board[index] != ' ')
            throw new IllegalArgumentException("Overlapping construction diagram");
        board[index] = symbol;
    }
}
