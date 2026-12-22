package biotech.platform.gtnh.farm;

import java.util.Locale;
import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraft.world.WorldSettings.GameType;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

import biotech.content.gtnh.EdenCrop;
import biotech.content.plan.Era;
import biotech.content.plan.GardenPlan;
import biotech.core.campaign.Progression.Proof;
import biotech.core.farm.HangingGarden;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.InteractionAccess;
import biotech.platform.gtnh.Works;
import biotech.platform.gtnh.farm.EdenStation.Result;
import biotech.platform.gtnh.farm.EdenStation.Status;
import biotech.platform.gtnh.persistence.FlytrapLedger;
import cpw.mods.fml.common.eventhandler.Event;

/** One synchronous visit to the installed Eden beds. Each bed owns its own power, crops and delivery. */
public final class HangingGardens {

    private static boolean busy;

    private final World world;
    private final int x, y, z, rootZ;
    private final EntityPlayerMP player;
    private final UUID team;
    private final FlytrapLedger ledger;

    private HangingGardens(World world, int x, int y, int rootZ, int offset, EntityPlayerMP player, UUID team,
        FlytrapLedger ledger) {
        this.world = world;
        this.x = x;
        this.y = y;
        this.rootZ = rootZ;
        this.z = rootZ + offset;
        this.player = player;
        this.team = team;
        this.ledger = ledger;
    }

    public static boolean activate(String name, World world, int x, int y, int z, EntityPlayer actor, UUID team,
        FlytrapLedger ledger) {
        boolean canopy = "city_tree".equals(name);
        if (!canopy && !"hanging_gardens".equals(name)) return false;
        if (busy || !InteractionAccess.online(world, actor)) return true;
        busy = true;
        try {
            EntityPlayerMP player = (EntityPlayerMP) actor;
            HangingGardens root = new HangingGardens(world, x, y, z, 0, player, team, ledger);
            if (canopy) root.dispatch();
            else root.collect();
            return true;
        } finally {
            busy = false;
        }
    }

    /** A branch may fail without undoing an earlier delivery. Never search for or load more distant farms. */
    private void dispatch() {
        if (!ready()) {
            player.addChatMessage(tr("biotech.project.city_tree.hint"));
            return;
        }
        if (!authorizedRoot()) {
            player.addChatMessage(tr("biotech.eden.protected"));
            return;
        }
        if (!GardenPlan.unlocked(ledger.evidence(team, Era.HV.goal))) {
            player.addChatMessage(tr("biotech.gardens.unlock"));
            return;
        }
        for (int offset : new int[] { -GardenPlan.BRANCH_SPACING, GardenPlan.BRANCH_SPACING }) {
            if (!InteractionAccess.online(world, player)) break;
            if (!ready() || !authorizedRoot()) {
                player.addChatMessage(tr("biotech.eden.changed"));
                break;
            }
            HangingGardens branch = new HangingGardens(world, x, y, z, offset, player, team, ledger);
            player.addChatMessage(tr(offset < 0 ? "biotech.canopy.north" : "biotech.canopy.south"));
            if (!branch.authorized()) {
                player.addChatMessage(tr("biotech.canopy.missing"));
                continue;
            }
            PlayerInteractEvent event = ForgeEventFactory
                .onPlayerInteract(player, PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK, x, y, branch.z, 1, world);
            if (event.isCanceled() || event.useBlock == Event.Result.DENY || event.useItem == Event.Result.DENY) {
                player.addChatMessage(tr("biotech.eden.protected"));
                continue;
            }
            if (InteractionAccess.online(world, player)) branch.collect();
        }
    }

    private void collect() {
        if (!ready()) {
            player.addChatMessage(tr("biotech.project.hanging_gardens.hint"));
            return;
        }
        if (!authorized()) {
            player.addChatMessage(tr("biotech.eden.protected"));
            return;
        }
        Proof delivery = ledger.evidence(team, Era.HV.goal);
        if (!GardenPlan.unlocked(delivery)) {
            player.addChatMessage(tr("biotech.gardens.unlock"));
            return;
        }
        HangingGarden garden = GardenPlan.survey(delivery, installed(y), installed(y + GardenPlan.UPPER.rise));
        if (garden.layer(GardenPlan.LOWER.bed.id) == null) {
            player.addChatMessage(tr("biotech.gardens.base"));
            return;
        }
        for (GardenPlan level : GardenPlan.values()) {
            if (garden.layer(level.bed.id) == null || level.bed.slots != EdenCrop.PLANTS) continue;
            if (!InteractionAccess.online(world, player)) break;
            if (!ready()) {
                report(level, tr("biotech.eden.player"));
                break;
            }
            int height = y + level.rise;
            if (!linked() || !installed(height)) {
                report(level, tr("biotech.eden.changed"));
                break;
            }
            PlayerInteractEvent event = ForgeEventFactory
                .onPlayerInteract(player, PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK, x + 1, height, z, 1, world);
            if (event.isCanceled() || event.useBlock == Event.Result.DENY || event.useItem == Event.Result.DENY) {
                report(level, tr("biotech.eden.protected"));
                continue;
            }
            Result result = EdenStation.harvest(world, x + 1, height, z, player, team, ledger, this::linked);
            if (result.status == Status.DELIVERED) {
                String species = result.species.substring(result.species.indexOf(':') + 1);
                report(level, tr("biotech.eden.delivered", tr("biotech.crop." + species), result.quantity));
            } else {
                report(
                    level,
                    tr(
                        "biotech.eden." + result.status.name()
                            .toLowerCase(Locale.ROOT)));
                if (result.status == Status.CHANGED || result.status == Status.PLAYER) break;
            }
        }
    }

    private boolean ready() {
        return player.theItemInWorldManager.getGameType() == GameType.SURVIVAL && !player.capabilities.isCreativeMode
            && !player.isSneaking()
            && player.openContainer == player.inventoryContainer
            && player.inventory.getItemStack() == null
            && player.inventory.currentItem >= 0
            && player.inventory.currentItem < 9
            && player.inventory.mainInventory.length >= 36
            && player.inventory.mainInventory[player.inventory.currentItem] == null
            && player.getHeldItem() == null;
    }

    private boolean reachable(int targetZ) {
        double reach = Math.min(8, player.theItemInWorldManager.getBlockReachDistance());
        return reach > 0 && player.getDistanceSq(x + 0.5, y + 0.5, targetZ + 0.5) <= reach * reach;
    }

    private boolean authorizedRoot() {
        return reachable(rootZ) && console(x, y, rootZ, GardenPlan.CANOPY) && member();
    }

    private boolean member() {
        return team != null && team.equals(FlytrapTile.teamOf(player))
            && ledger != null
            && ledger.available()
            && ledger == FlytrapLedger.get(world)
            && team.equals(ledger.resolve(team));
    }

    private boolean authorized() {
        return (z == rootZ ? member() : authorizedRoot()) && reachable(z) && console(x, y, z, GardenPlan.STATION);
    }

    /** Recheck after each set of Forge callbacks, including the link to the base during the upper harvest. */
    private boolean linked() {
        return InteractionAccess.online(world, player) && ready()
            && authorized()
            && GardenPlan.unlocked(ledger.evidence(team, Era.HV.goal))
            && installed(y);
    }

    private boolean installed(int height) {
        return console(x + 1, height, z, Era.HV.machine);
    }

    private boolean console(int bx, int by, int bz, String id) {
        if (by <= 0 || by >= world.getActualHeight() - 1 || !InteractionAccess.editable(world, player, bx, by, bz))
            return false;
        ItemStack station = Works.stack(id);
        return station != null && world.getBlock(bx, by, bz) == Block.getBlockFromItem(station.getItem())
            && world.getBlockMetadata(bx, by, bz) == station.getItemDamage();
    }

    private void report(GardenPlan level, ChatComponentTranslation message) {
        player
            .addChatMessage(tr(level == GardenPlan.LOWER ? "biotech.gardens.lower" : "biotech.gardens.upper", message));
    }

    private static ChatComponentTranslation tr(String key, Object... args) {
        return new ChatComponentTranslation(key, args);
    }
}
