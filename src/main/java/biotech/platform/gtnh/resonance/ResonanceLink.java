package biotech.platform.gtnh.resonance;

import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtnewhorizon.gtnhlib.teams.Team;
import com.gtnewhorizon.gtnhlib.teams.TeamManager;

import biotech.content.gtnh.resonance.ResonanceParts;
import biotech.core.structure.ResonanceShape;
import biotech.platform.gtnh.FlytrapTile;
import biotech.platform.gtnh.machine.HatchAccess;
import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;

/** A player switches on these particular physical endpoints. Removal or replacement requires explicit rearming. */
final class ResonanceLink {

    final FlytrapTile processor;
    final MTEHatchEnergy hatch;
    private final ResonanceTile hub;
    private final UUID team;

    private ResonanceLink(ResonanceTile hub, UUID team, FlytrapTile processor, MTEHatchEnergy hatch) {
        this.hub = hub;
        this.team = team;
        this.processor = processor;
        this.hatch = hatch;
    }

    static ResonanceLink connect(ResonanceTile hub, UUID team) {
        World world = hub.getWorldObj();
        int x = hub.xCoord, z = hub.zCoord;
        int top = hub.yCoord + ResonanceShape.PROCESSOR.dy, bottom = hub.yCoord + ResonanceShape.INLET.dy;
        if (!world.blockExists(x, top, z) || !world.blockExists(x, bottom, z)) return null;
        TileEntity controller = world.getTileEntity(x, top, z);
        TileEntity source = world.getTileEntity(x, bottom, z);
        if (!(controller instanceof FlytrapTile) || !(source instanceof IGregTechTileEntity) || source.isInvalid())
            return null;
        IGregTechTileEntity host = (IGregTechTileEntity) source;
        if (!host.canAccessData()) return null;
        IMetaTileEntity meta = host.getMetaTileEntity();
        if (meta == null || meta.getClass() != MTEHatchEnergy.class || meta.getBaseMetaTileEntity() != host)
            return null;
        ResonanceLink link = new ResonanceLink(hub, team, (FlytrapTile) controller, (MTEHatchEnergy) meta);
        return link.live(team) ? link : null;
    }

    boolean live(UUID owner) {
        return team.equals(owner) && ResonanceShape.firstMismatch(this::matches) == null;
    }

    private boolean matches(ResonanceShape part) {
        World world = hub.getWorldObj();
        int x = hub.xCoord, y = hub.yCoord + part.dy, z = hub.zCoord;
        if (!world.blockExists(x, y, z)) return false;
        Block block = world.getBlock(x, y, z);
        switch (part) {
            case PROCESSOR:
                return !processor.isInvalid() && processor.getWorldObj() == world
                    && world.getTileEntity(x, y, z) == processor;
            case BUD:
                return block == ResonanceModule.bud && world.getBlockMetadata(x, y, z) == 0;
            case HUB:
                return block == ResonanceModule.hub && !hub.isInvalid() && world.getTileEntity(x, y, z) == hub;
            case ROOT:
                return block == ResonanceModule.root && world.getBlockMetadata(x, y, z) == 0;
            case INLET:
                IGregTechTileEntity host = hatch.getBaseMetaTileEntity();
                if (block != GregTechAPI.sBlockMachines || host == null
                    || world.getTileEntity(x, y, z) != host
                    || host.getWorld() != world
                    || host.getXCoord() != x
                    || host.getYCoord() != y
                    || host.getZCoord() != z
                    || !HatchAccess.available(host)
                    || hatch.getMachineCraftingIcon() != null
                    || host.getMetaTileEntity() != hatch
                    || !hatch.isValid()
                    || host.getFrontFacing() != ForgeDirection.DOWN
                    || host.getInputVoltage() != ResonanceParts.VOLTAGE
                    || host.getInputAmperage() != 2) return false;
                UUID player = host.getOwnerUuid();
                Team owner = player == null ? null : TeamManager.getTeamByPlayer(player);
                return owner != null && team.equals(owner.getTeamId())
                    && (owner.isOwner(player) || owner.isOfficer(player) || owner.isMember(player));
            default:
                return false;
        }
    }
}
