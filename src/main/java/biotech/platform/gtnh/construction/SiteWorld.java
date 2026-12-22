package biotech.platform.gtnh.construction;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.event.ForgeEventFactory;

import biotech.content.plan.FlytrapDrawing;
import biotech.content.plan.FlytrapDrawing.Type;
import biotech.content.plan.FlytrapStrain;
import biotech.core.construction.BuildEstimate;
import biotech.core.construction.BuildOrder;
import biotech.core.construction.BuildOrder.Cell;
import biotech.core.construction.BuildOrder.Operation;
import biotech.core.construction.BuildOrder.Receipt;
import biotech.core.construction.BuildOrder.State;
import biotech.core.construction.BuildPlan;
import biotech.core.construction.BuildPlan.Step;
import biotech.core.construction.SiteBudget;
import biotech.core.structure.FlytrapShape;
import biotech.core.structure.FlytrapShape.Facing;
import biotech.core.structure.FlytrapShape.Role;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.construction.SitePorts.Snapshot;
import biotech.platform.gtnh.machine.FlytrapStructure;
import biotech.presentation.construction.NestingView;
import biotech.presentation.construction.NestingView.Advice;
import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/** A single server-thread observation. Do not retain a player, world, chunk or port between calls. */
final class SiteWorld implements BuildOrder.Site {

    private final SiteTile tile;
    private final EntityPlayerMP player;
    private final World world;
    private final Chunk chunk;
    private final SiteData data;
    final FlytrapDrawing drawing;
    final SitePorts ports;
    final Snapshot snapshot;
    FlytrapStrain mother;
    long reused;
    String issue = "";
    private final StringBuilder missing = new StringBuilder();

    SiteWorld(SiteTile tile, SiteData data, EntityPlayerMP player) {
        this.tile = tile;
        this.data = data;
        this.player = player;
        world = tile.getWorldObj();
        chunk = SiteClaims.loaded(world, data.x, data.z);
        drawing = data.drawing();
        ports = SitePorts.inspectPair(world, data.x, data.y, data.z, data.front, player, data.team);
        snapshot = ports == null ? null : ports.snapshot();
    }

    private boolean local(int x, int y, int z) {
        return y >= 0 && y < Math.min(world.getActualHeight(), 256)
            && chunk != null
            && chunk.xPosition == (x >> 4)
            && chunk.zPosition == (z >> 4)
            && x >= -30000000
            && x < 30000000
            && z >= -30000000
            && z < 30000000
            && SiteClaims.loaded(world, x, z) == chunk;
    }

    private boolean edit(int x, int y, int z) {
        return player.capabilities.allowEdit && player.canPlayerEdit(x, y, z, 1, null)
            && world.canMineBlock(player, x, y, z);
    }

    private boolean empty(int x, int y, int z) {
        return chunk.getBlock(x & 15, y, z & 15) == Blocks.air && SiteClaims.tile(chunk, x, y, z) == null;
    }

    @Override
    public Cell inspect(Step step) {
        int x = step.x, y = step.y, z = step.z;
        if (!local(x, y, z)) return problem(Cell.UNLOADED, "工地越界或未加载", step.address());
        if (!edit(x, y, z)) return problem(Cell.DENIED, "缺少放置权限", step.address());
        if (empty(x, y, z)) return Cell.EMPTY;
        Block present = chunk.getBlock(x & 15, y, z & 15);
        if (step.material.equals(Block.blockRegistry.getNameForObject(present))
            && chunk.getBlockMetadata(x & 15, y, z & 15) == 0
            && SiteClaims.tile(chunk, x, y, z) == null) return Cell.MATCH;
        return problem(Cell.BLOCKED, "占用", step.address());
    }

    private Cell problem(Cell cell, String reason, String pos) {
        if (issue.isEmpty()) issue = reason + " " + pos;
        return cell;
    }

    /** Preview two halves of one crown, or all structural, empty and manual positions of a full machine. */
    void survey() {
        if (!tile.authorized(player, true)) {
            issue = "施工权限已改变";
            return;
        }
        if (data.type == Type.CHILD) {
            ForgeDirection front = data.front.getOpposite();
            int x = data.x + data.front.offsetX * 3, z = data.z + data.front.offsetZ * 3;
            if (manual(x, data.y, z, front, true)) {
                TileEntity source = SiteClaims.tile(chunk, x, data.y, z);
                if (source instanceof FlytrapTile) mother = ((FlytrapTile) source).mother(player, front);
            }
            if (mother == null) {
                issue = "前方 3 格需同主、朝内且已交货的母株";
                return;
            }
        }
        if (!available()) return;
        for (int i = 0; i < drawing.steps.size(); i++) {
            Step step = drawing.steps.get(i);
            Cell current = inspect(step);
            if (current == Cell.MATCH && data.type != Type.CHILD) reused |= 1L << i;
            else if (current != Cell.EMPTY) {
                if (issue.isEmpty()) issue = "子株需新的空位 " + step.address();
                return;
            }
        }
        if (data.type != Type.CROWN && !manual(drawing.kx, drawing.y, drawing.kz, face(), false)) return;
        if (Long.bitCount(reused) == drawing.steps.size()) issue = "没有新增位置，请切换图纸";
    }

    /** A stock reading is valid only for a free pair or this exact job and its last two matching receipts. */
    NestingView estimate() {
        return estimate(false);
    }

    String missingParts() {
        return missing.toString();
    }

    /** A panel view has already surveyed the selected drawing. Do not query the mother or the site twice. */
    NestingView estimate(boolean surveyed) {
        BuildOrder order = data.order;
        if (!data.fault.isEmpty() || order != null && (order.pending() != null || order.state() == State.REVIEW))
            return NestingView.notice(Advice.REVIEW);
        if (order != null && order.closed()) return NestingView.notice(data.released ? Advice.RESET : Advice.REVIEW);
        if (snapshot == null) return NestingView.notice(Advice.UNAVAILABLE);
        Advice advice;
        BuildEstimate bill;
        if (order == null) {
            if (snapshot.plan != null || ports.claimed()) return NestingView.notice(Advice.UNAVAILABLE);
            if (!surveyed) survey();
            if (!issue.isEmpty()) return NestingView.notice(Advice.BLOCKED);
            bill = BuildEstimate.preview(drawing.steps, reused, FlytrapDrawing.STEP_EU, snapshot.stock, data.floors());
            advice = data.type == Type.CHILD && !data.nursery ? Advice.NURSERY
                : data.cap() == 0 ? Advice.POWER : Advice.PREVIEW;
        } else {
            if (!order.last()
                .matches(receipt(snapshot))) return NestingView.notice(Advice.REVIEW);
            if (order.state() == State.INSPECTION) return NestingView.notice(Advice.INSPECT);
            if (order.state() == State.RETURNING || order.state() == State.CANCELLING)
                return NestingView.notice(Advice.RETURN);
            if (!clearForWork()) return NestingView.notice(Advice.BLOCKED);
            // Once bound, a newly appeared matching block is an obstruction, never free material.
            for (int i = 0; i < order.plan.steps.size(); i++) {
                Cell expected = i < order.cursor() || order.plan.existing(i) ? Cell.MATCH : Cell.EMPTY;
                if (inspect(order.plan.steps.get(i)) != expected) return NestingView.notice(Advice.BLOCKED);
            }
            bill = BuildEstimate.active(order, snapshot.stock);
            advice = order.state() == State.PAUSED ? Advice.PAUSED : Advice.ACTIVE;
        }
        // Claim and protection hooks ran while surveying. Discard readings if ownership or custody changed.
        Snapshot latest = ports.snapshot();
        if (latest == null || !latest.stock.equals(snapshot.stock)
            || surveyed && (latest.revision != snapshot.revision || latest.storedEU != snapshot.storedEU
                || latest.limitEU != snapshot.limitEU)
            || (order == null ? latest.plan != null || ports.claimed()
                : !order.last()
                    .matches(receipt(latest))))
            return NestingView.notice(Advice.UNAVAILABLE);
        return new NestingView(advice, data.type.key, data.floor(), bill, snapshot.stock);
    }

    private boolean available() {
        if (!overlaps()) return true;
        issue = "工地与已有设备或工单重叠";
        return false;
    }

    private boolean overlaps() {
        for (TileEntity other : chunk.chunkTileEntityMap.values()) {
            if (other != tile && other instanceof SiteTile
                && !other.isInvalid()
                && ((SiteTile) other).overlaps(drawing)) return true;
        }
        // Never install a cell into another loaded flytrap's maintenance or air volume. A controller can sit
        // across the chunk line even though every paid position of this site is local.
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            Chunk neighbour = SiteClaims.loaded(world, data.x + 16 * dx, data.z + 16 * dz);
            if (neighbour == null) continue;
            for (TileEntity machine : neighbour.chunkTileEntityMap.values()) {
                if (!(machine instanceof FlytrapTile) || machine.isInvalid()
                    || Math.abs(machine.yCoord - drawing.y) > 4) continue;
                ForgeDirection front = ForgeDirection.getOrientation(machine.getBlockMetadata());
                if (front == ForgeDirection.UNKNOWN || front.offsetY != 0) continue;
                if (machine.xCoord == drawing.kx && machine.yCoord == drawing.y
                    && machine.zCoord == drawing.kz
                    && front == face()
                    && ((FlytrapTile) machine).siteOwner(player, front)) continue;
                int cx = machine.xCoord - front.offsetX * 2, cz = machine.zCoord - front.offsetZ * 2;
                // An existing plant may sit beside the terminal, outside the new drawing. Never bind its bus
                // or its substation as our own pair of ports, even if the facing and owner also match.
                if (machine.yCoord == data.y) {
                    ForgeDirection side = data.front.getRotation(ForgeDirection.UP);
                    for (int sign = -1; sign <= 1; sign += 2) {
                        if (Math.abs(data.x + sign * side.offsetX - cx) <= 2
                            && Math.abs(data.z + sign * side.offsetZ - cz) <= 2) return true;
                    }
                }
                if (Math.abs(drawing.centerX - cx) > 4 || Math.abs(drawing.centerZ - cz) > 4) continue;
                if (drawing.overlaps(
                    new FlytrapDrawing(Type.SHELL, Facing.valueOf(front.name()), cx, machine.yCoord, cz))) return true;
            }
        }
        return false;
    }

    /** Snapshot of allowed observations only. An unknown inventory is never treated as proof of available stock. */
    int[] projection() {
        int[] cells = new int[125 * 4];
        int n = 0;
        Map<String, Long> available = new HashMap<>();
        boolean known = snapshot != null && (data.order == null ? snapshot.plan == null
            : data.order.last()
                .matches(receipt(snapshot)));
        if (known) {
            snapshot.stock.forEach((key, amount) -> available.put(key, Math.max(0, amount - data.floor())));
            if (data.order != null) data.order.escrow()
                .forEach((key, amount) -> available.merge(key, amount, Long::sum));
        }
        for (int i = 0; i < drawing.steps.size(); i++) {
            Step step = drawing.steps.get(i);
            Cell current = inspect(step);
            if (current == Cell.UNLOADED || current == Cell.DENIED) return new int[0];
            boolean accounted = data.order == null ? data.type != Type.CHILD
                : data.order.plan.existing(i) || i < data.order.cursor();
            int kind;
            if (current == Cell.MATCH && accounted) kind = 0;
            else if (current != Cell.EMPTY || data.order != null && accounted) kind = 10;
            else if (known && available.merge(step.material, -1L, Long::sum) < 0) kind = 11;
            else kind = FlytrapDrawing.FRAME.equals(step.material) ? 1
                : FlytrapDrawing.GLASS.equals(step.material) ? 2 : 3;
            cells[n++] = step.x;
            cells[n++] = step.y;
            cells[n++] = step.z;
            cells[n++] = kind;
        }
        if (data.type != Type.CROWN) for (FlytrapShape.Cell cell : FlytrapShape.cells(drawing.facing)) {
            if (FlytrapDrawing.material(cell.role) != null) continue;
            int x = drawing.kx + cell.dx, y = drawing.y + cell.dy, z = drawing.kz + cell.dz;
            if (!local(x, y, z) || !edit(x, y, z)) return new int[0];
            boolean air = empty(x, y, z);
            if (cell.role == Role.AIR && air) continue;
            int kind = air ? manualMark(cell.role) : 10;
            if (!air && !drawing.requiresAir(cell.role, data.order == null)) {
                TileEntity entity = SiteClaims.tile(chunk, x, y, z);
                if (fitted(entity, cell.role, face())) {
                    kind = 0;
                    if (entity instanceof IGregTechTileEntity
                        && ((IGregTechTileEntity) entity).getFrontFacing() != recommendedFront(cell.role, face()))
                        kind = manualMark(cell.role);
                }
            }
            cells[n++] = x;
            cells[n++] = y;
            cells[n++] = z;
            cells[n++] = kind;
        }
        return Arrays.copyOf(cells, n);
    }

    private static int manualMark(Role role) {
        switch (role) {
            case CONTROLLER:
                return 4;
            case INPUT:
                return 5;
            case LEAF:
                return 6;
            case OUTPUT:
                return 7;
            case ENERGY:
                return 8;
            case MAINTENANCE:
                return 9;
            default:
                return 10;
        }
    }

    /** A wiring suggestion relative to K, independent of the terminal. It never gates inspection or production. */
    static ForgeDirection recommendedFront(Role role, ForgeDirection controller) {
        switch (role) {
            case INPUT:
                return controller.getOpposite();
            case LEAF:
            case OUTPUT:
                return controller;
            case ENERGY:
                return controller.getRotation(ForgeDirection.UP);
            case MAINTENANCE:
                return controller.getRotation(ForgeDirection.DOWN);
            default:
                throw new IllegalArgumentException("Expected a manual hatch");
        }
    }

    private ForgeDirection face() {
        return ForgeDirection.valueOf(drawing.facing.name());
    }

    private boolean fitted(TileEntity entity, Role role, ForgeDirection front) {
        if (role == Role.CONTROLLER)
            return entity instanceof FlytrapTile && ((FlytrapTile) entity).siteOwner(player, front);
        return entity instanceof IGregTechTileEntity && player.getUniqueID()
            .equals(((IGregTechTileEntity) entity).getOwnerUuid())
            && !SitePorts.locked(world, entity.xCoord, entity.yCoord, entity.zCoord)
            && FlytrapStructure.matchesHatch(entity, role);
    }

    private boolean manual(int kx, int y, int kz, ForgeDirection front, boolean complete) {
        // The separate, already commissioned mother is always checked as complete, even in a child preview.
        boolean preview = !complete && data.order == null;
        for (FlytrapShape.Cell cell : FlytrapShape.cells(Facing.valueOf(front.name()))) {
            boolean structural = FlytrapDrawing.material(cell.role) != null;
            if (structural && !complete) continue;
            int wx = kx + cell.dx, wy = y + cell.dy, wz = kz + cell.dz;
            if (!local(wx, wy, wz) || !edit(wx, wy, wz)) {
                issue = "边界或权限 " + wx + "," + wy + "," + wz;
                return false;
            }
            if (structural) continue;
            boolean air = empty(wx, wy, wz);
            if (air && (!complete || cell.role == Role.AIR)) {
                if (!complete && cell.role != Role.AIR) missing.append(cell.role.symbol);
                continue;
            }
            boolean vacant = drawing.requiresAir(cell.role, preview);
            if (!vacant && !air && fitted(SiteClaims.tile(chunk, wx, wy, wz), cell.role, front)) continue;
            issue = (vacant ? "需留空" : "核对 " + cell.role.symbol) + " " + wx + "," + wy + "," + wz;
            return false;
        }
        return true;
    }

    /** The order checks each paid step. Its reserved air and hand-fitted cells can change between payments too. */
    private boolean clearForWork() {
        return available() && (data.type == Type.CROWN || manual(drawing.kx, drawing.y, drawing.kz, face(), false));
    }

    /** No new charge is ever made by acceptance. A sample is only a sample, even after its light show. */
    boolean verify(boolean apply) {
        if (!tile.authorized(player, true) || !available()) return false;
        for (Step step : drawing.steps) {
            if (inspect(step) != Cell.MATCH) {
                issue = "复查 " + step.address();
                return false;
            }
        }
        if (data.type == Type.CROWN) return true;
        if (!manual(drawing.kx, drawing.y, drawing.kz, face(), true)) return false;
        TileEntity controller = SiteClaims.tile(chunk, drawing.kx, drawing.y, drawing.kz);
        if (!(controller instanceof FlytrapTile)
            || !((FlytrapTile) controller).commissionSite(player, face(), data.strain, data.job, apply)) {
            issue = data.type == Type.CHILD ? "核对供电、维护和子株空仓，勿装旧器官" : "核对供电、维护与主控方向";
            return false;
        }
        return true;
    }

    BuildPlan quote() {
        if (!issue.isEmpty() || (data.type == Type.CHILD && !data.nursery)
            || snapshot == null
            || snapshot.plan != null
            || data.cap() < FlytrapDrawing.STEP_EU
            || snapshot.limitEU < FlytrapDrawing.STEP_EU) return null;
        return data.plan(drawing, snapshot.store, snapshot.network, reused, mother);
    }

    Receipt receipt(Snapshot s) {
        if (s == null || s.plan == null
            || data.order == null
            || !data.order.plan.store.equals(s.store)
            || !data.order.plan.network.equals(s.network)) return null;
        return new Receipt(
            s.plan,
            s.sequence,
            Operation.valueOf(s.action.toUpperCase(Locale.ROOT)),
            s.items,
            s.eu,
            s.x,
            s.y,
            s.z);
    }

    @Override
    public Receipt read() {
        return ports == null ? null : receipt(ports.snapshot());
    }

    @Override
    public SiteBudget.Stock stock() {
        return SiteBudget.Stock.total(snapshot.store, snapshot.stock, data.order.plan.floors, Collections.emptyMap());
    }

    @Override
    public SiteBudget.Power power() {
        if (snapshot.storedEU < FlytrapDrawing.STEP_EU) return SiteBudget.Power.unavailable(SiteBudget.Reason.NO_POWER);
        return SiteBudget.Power.fixed(snapshot.limitEU, data.cap());
    }

    @Override
    public void checkpoint() {
        tile.markDirty();
    }

    @Override
    public boolean apply(Receipt intent) {
        if (!tile.authorized(player, false) || !intent.job.equals(data.job)) return false;
        switch (intent.action) {
            case TAKE:
                return clearForWork() && ports.take(intent.job, intent.sequence, intent.items, snapshot.revision);
            case REFUND:
                return ports.refund(intent.job, intent.sequence, intent.items);
            case PAY:
                Step step = data.order.next();
                if (!clearForWork() || inspect(step) != Cell.EMPTY) return false;
                return ports
                    .pay(intent.job, intent.sequence, intent.eu, intent.x, intent.y, intent.z, () -> place(step));
            default:
                return false;
        }
    }

    /** Stage a plain white-listed block without neighbour updates. Only roll back our own unchanged placement. */
    private boolean place(Step step) {
        if (!tile.authorized(player, false) || inspect(step) != Cell.EMPTY
            || world.captureBlockSnapshots
            || world.restoringBlockSnapshots) return false;
        int x = step.x, y = step.y, z = step.z;
        Block selected = GameRegistry.findBlock("biotech", step.material.substring("biotech:".length()));
        if (selected == null || selected == Blocks.air
            || selected.hasTileEntity(0)
            || !player.canPlayerEdit(x, y, z, 1, new ItemStack(selected))
            || !world.checkNoEntityCollision(AxisAlignedBB.getBoundingBox(x, y, z, x + 1, y + 1, z + 1))) {
            issue = "位置受阻 " + step.address();
            return false;
        }
        BlockSnapshot before = BlockSnapshot.getBlockSnapshot(world, x, y, z, 2);
        if (before.getReplacedBlock() != Blocks.air || !world.setBlock(x, y, z, selected, 0, 0)) return false;
        boolean denied = ForgeEventFactory.onPlayerBlockPlace(player, before, ForgeDirection.UP)
            .isCanceled() || !tile.authorized(player, false)
            || !edit(x, y, z);
        if (SiteClaims.loaded(world, x, z) != chunk || chunk.getBlock(x & 15, y, z & 15) != selected
            || chunk.getBlockMetadata(x & 15, y, z & 15) != 0
            || SiteClaims.tile(chunk, x, y, z) != null) {
            throw new IllegalStateException("Placement changed during the protection event");
        }
        if (denied) {
            world.restoringBlockSnapshots = true;
            try {
                if (!before.restore(true, false) || !empty(x, y, z))
                    throw new IllegalStateException("Unconfirmed rollback");
            } finally {
                world.restoringBlockSnapshots = false;
            }
            issue = "领地或事件拒绝 " + step.address();
            return false;
        }
        // All three structural materials are inert. Don't probe unloaded neighbours beyond the site boundary.
        world.markBlockForUpdate(x, y, z);
        return true;
    }
}
