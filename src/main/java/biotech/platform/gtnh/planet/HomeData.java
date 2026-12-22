package biotech.platform.gtnh.planet;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.WorldSavedData;
import net.minecraft.world.storage.MapStorage;

import biotech.content.gtnh.lunar.LunarProgram;
import biotech.core.planet.HomeRoute;
import biotech.core.planet.HomeRoute.Pass;
import biotech.core.planet.HomeRoute.Site;

/** Shared across dimensions, isolated from production. A merger never exposes the losing team's old positions. */
public final class HomeData extends WorldSavedData {

    private final Map<UUID, Pass> passes = new LinkedHashMap<>();
    private HomeRoute route;
    private UUID team;
    private NBTTagCompound retained;

    public HomeData(String name) {
        super(name);
    }

    static String key(UUID project, UUID team) {
        return "biotech_home_" + project + "_" + team;
    }

    /** A read never creates a world entry. The caller has already selected the paid branch. */
    static HomeData find(MapStorage storage, UUID project, UUID team) {
        String id = key(project, team);
        WorldSavedData value = storage.loadData(HomeData.class, id);
        // A foreign record under this exact key is occupied, never a free spot for a fresh route.
        if (value != null && !(value instanceof HomeData)) return new HomeData(id);
        return (HomeData) value;
    }

    HomeRoute route(UUID project, UUID active, String home, long studied, long now) {
        return route != null && team.equals(active) && route.matches(project, home, studied, now) ? route : null;
    }

    Pass latest(UUID actor) {
        return passes.get(actor);
    }

    /** No callbacks between this update and the paper replacement on the server thread. */
    static boolean issue(MapStorage storage, UUID project, long studied, Pass next) {
        Site site = next.destination;
        if (!valid(site) || site.at < studied || studied < 0) return false;
        HomeData data = find(storage, project, next.team);
        boolean fresh = data == null;
        if (fresh) {
            data = new HomeData(key(project, next.team));
            data.route = new HomeRoute(project, studied, site);
            data.team = next.team;
        }
        HomeRoute current = data.route(project, next.team, site.home, studied, site.at);
        if (current == null || !current.replace(data.latest(next.traveller), next)) return false;
        data.passes.put(next.traveller, next);
        if (fresh) storage.setData(data.mapName, data);
        data.markDirty();
        return true;
    }

    private static boolean valid(Site site) {
        return site.home.startsWith(LunarProgram.SITE) && LunarProgram.known(site.home)
            && site.x >= -30000000
            && site.x < 30000000
            && site.y >= 0
            && site.y < 256
            && site.z >= -30000000
            && site.z < 30000000;
    }

    private static NBTTagCompound position(Site site) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("x", site.x);
        tag.setInteger("y", site.y);
        tag.setInteger("z", site.z);
        tag.setLong("at", site.at);
        return tag;
    }

    private static Site read(String home, NBTTagCompound tag) {
        Site site = new Site(home, tag.getInteger("x"), tag.getInteger("y"), tag.getInteger("z"), tag.getLong("at"));
        if (!valid(site)) throw new IllegalArgumentException("Invalid home location");
        return site;
    }

    private NBTTagCompound save() {
        NBTTagCompound root = new NBTTagCompound();
        root.setInteger("version", HomeRoute.VERSION);
        root.setString("project", route.project.toString());
        root.setString("team", team.toString());
        root.setString("home", route.first.home);
        root.setLong("studied", route.studiedAt);
        root.setTag("first", position(route.first));
        NBTTagCompound users = new NBTTagCompound();
        for (Pass pass : passes.values()) {
            NBTTagCompound point = position(pass.destination);
            point.setString("token", pass.token.toString());
            users.setTag(pass.traveller.toString(), point);
        }
        root.setInteger("count", passes.size());
        root.setTag("users", users);
        return root;
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        passes.clear();
        setDirty(false);
        try {
            UUID project = UUID.fromString(tag.getString("project"));
            team = UUID.fromString(tag.getString("team"));
            String home = tag.getString("home");
            route = new HomeRoute(project, tag.getLong("studied"), read(home, tag.getCompoundTag("first")));
            NBTTagCompound users = tag.getCompoundTag("users");
            for (String id : users.func_150296_c()) {
                UUID actor = UUID.fromString(id);
                NBTTagCompound row = users.getCompoundTag(id);
                Pass pass = new Pass(team, actor, UUID.fromString(row.getString("token")), read(home, row));
                if (!route.valid(pass)) throw new IllegalArgumentException("Invalid return record");
                passes.put(actor, pass);
            }
            if (passes.isEmpty() || !mapName.equals(key(project, team)) || !tag.equals(save()))
                throw new IllegalArgumentException("Unknown home data format");
            retained = null;
        } catch (RuntimeException incompatible) {
            // Preserve a future or malformed file exactly. A new ticket must never overwrite it.
            route = null;
            team = null;
            passes.clear();
            retained = (NBTTagCompound) tag.copy();
        }
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        NBTTagCompound root = retained == null ? save() : (NBTTagCompound) retained.copy();
        for (String field : root.func_150296_c()) tag.setTag(field, root.getTag(field));
    }
}
