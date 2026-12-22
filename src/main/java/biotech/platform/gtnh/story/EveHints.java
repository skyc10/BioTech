package biotech.platform.gtnh.story;

import java.util.EnumSet;
import java.util.UUID;
import java.util.function.Predicate;

import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.event.ClickEvent;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;
import net.minecraftforge.common.util.Constants.NBT;

import biotech.content.plan.Era;

/** Optional public tips. No reader, team account or project state is stored in this player's preferences. */
final class EveHints {

    static final String KEY = "biotech_eve_hints";
    private static final String PREFIX = "biotech.hints.";
    private static final int VERSION = 1;
    private static final int INTERVAL = 20 * 10;

    enum Setting {

        STATUS,
        ON,
        OFF;

        static Setting parse(String... args) {
            if (args.length == 0 || !"hints".equalsIgnoreCase(args[0])) return null;
            if (args.length == 1) return STATUS;
            if (args.length == 2 && "on".equalsIgnoreCase(args[1])) return ON;
            if (args.length == 2 && "off".equalsIgnoreCase(args[1])) return OFF;
            throw new WrongUsageException(PREFIX + "usage");
        }
    }

    private final UUID owner;
    private boolean enabled = true;
    private long last = -1;

    private EveHints(UUID owner) {
        this.owner = owner;
    }

    /** A missing key is a .11 save or a new player. Leave malformed and newer data untouched. */
    private static EveHints read(NBTTagCompound root, UUID owner) {
        if (owner == null || (root.hasKey(EntityPlayer.PERSISTED_NBT_TAG)
            && !root.hasKey(EntityPlayer.PERSISTED_NBT_TAG, NBT.TAG_COMPOUND))) return null;
        NBTTagCompound persisted = root.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        EveHints result = new EveHints(owner);
        if (!persisted.hasKey(KEY)) return result;
        NBTTagCompound tag = persisted.getCompoundTag(KEY);
        result.enabled = tag.getBoolean("enabled");
        result.last = tag.getLong("last");
        return result.last >= -1 && tag.equals(result.encode()) ? result : null;
    }

    private NBTTagCompound encode() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("version", VERSION);
        tag.setString("owner", owner.toString());
        tag.setBoolean("enabled", enabled);
        tag.setLong("last", last);
        return tag;
    }

    private void save(NBTTagCompound root) {
        NBTTagCompound persisted = root.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        persisted.setTag(KEY, encode());
        root.setTag(EntityPlayer.PERSISTED_NBT_TAG, persisted);
    }

    static IChatComponent configure(NBTTagCompound root, UUID owner, Setting setting) {
        EveHints hints = read(root, owner);
        if (hints == null) return new ChatComponentTranslation(PREFIX + "unavailable");
        if (setting != Setting.STATUS) {
            hints.enabled = setting == Setting.ON;
            hints.save(root);
        }
        return new ChatComponentTranslation(PREFIX + (hints.enabled ? "on" : "off"));
    }

    static boolean welcome(NBTTagCompound root, UUID owner, long now) {
        EveHints hints = read(root, owner);
        if (hints == null || !hints.enabled || hints.last >= 0 || now < 0) return false;
        hints.last = now;
        hints.save(root);
        return true;
    }

    /** The ledger already de-duplicates first receipts. Coalesce each tick batch and never queue missed tips. */
    static String milestone(NBTTagCompound root, UUID owner, long now, EnumSet<Era> cues, Predicate<Era> earned) {
        EveHints hints = read(root, owner);
        if (hints == null || !hints.enabled
            || now < 0
            || (hints.last >= 0 && now >= hints.last && now - hints.last < INTERVAL)) return null;
        if (cues.stream()
            .noneMatch(earned)) return null;
        hints.last = now;
        hints.save(root);
        // Only suggest an early task if it is the first missing receipt. Let the guide resolve later branches.
        if (earned.test(Era.ULV)) {
            if (!earned.test(Era.LV)) return "harvest";
            if (!earned.test(Era.MV)) return "group";
            if (!earned.test(Era.HV)) return "plant";
        }
        return "progress";
    }

    static IChatComponent message(String key) {
        return new ChatComponentTranslation(PREFIX + key).appendText(" ")
            .appendSibling(link("guide", "/biobook path", EnumChatFormatting.AQUA))
            .appendText(" ")
            .appendSibling(link("english", "/biobook path en", EnumChatFormatting.GREEN))
            .appendText(" ")
            .appendSibling(link("mute", "/biobook hints off", EnumChatFormatting.GRAY));
    }

    private static IChatComponent link(String key, String command, EnumChatFormatting color) {
        IChatComponent text = new ChatComponentTranslation(PREFIX + key);
        text.getChatStyle()
            .setColor(color)
            .setUnderlined(true)
            .setChatClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command));
        return text;
    }
}
