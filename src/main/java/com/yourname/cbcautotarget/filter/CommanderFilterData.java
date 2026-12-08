package com.yourname.cbcautotarget.filter;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

public class CommanderFilterData {


    private static final String NBT_FRIENDLY_LIST = "FriendlyCommanderIds";

    public static final int MAX_FRIENDLY_SIZE = 50;

    public static final int MAX_KEY_LENGTH = 64;

    private final LinkedHashSet<String> friendlyIds = new LinkedHashSet<>();

    public Set<String> getFriendlyIds() { return Collections.unmodifiableSet(friendlyIds); }

    public static String normalize(String id) {
        return id == null ? "" : id.trim().toUpperCase(java.util.Locale.ROOT);
    }

    public boolean addFriendly(String id) {
        String n = normalize(id);
        if (n.isEmpty() || n.length() > MAX_KEY_LENGTH) return false;
        if (friendlyIds.size() >= MAX_FRIENDLY_SIZE) return false;
        return friendlyIds.add(n);
    }

    public boolean removeFriendly(String id) { return friendlyIds.remove(normalize(id)); }

    public void replaceFriendlyIds(java.util.Collection<String> ids) {
        friendlyIds.clear();
        for (String id : ids) {
            String n = normalize(id);
            if (!n.isEmpty() && n.length() <= MAX_KEY_LENGTH && friendlyIds.size() < MAX_FRIENDLY_SIZE) friendlyIds.add(n);
        }
    }

    public boolean isFriendly(String commanderAllianceKey) {
        String n = normalize(commanderAllianceKey);
        if (n.isEmpty()) return false;
        boolean result = friendlyIds.contains(n);
        return result;
    }

    public void saveToNBT(CompoundTag tag) {
        ListTag list = new ListTag();
        for (String id : friendlyIds) list.add(StringTag.valueOf(id));
        tag.put(NBT_FRIENDLY_LIST, list);
    }

    public void loadFromNBT(CompoundTag tag) {
        friendlyIds.clear();
        if (!tag.contains(NBT_FRIENDLY_LIST, Tag.TAG_LIST)) {
            return;
        }
        ListTag list = tag.getList(NBT_FRIENDLY_LIST, Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) {
            String n = normalize(list.getString(i));
            if (!n.isEmpty() && n.length() <= MAX_KEY_LENGTH && friendlyIds.size() < MAX_FRIENDLY_SIZE) friendlyIds.add(n);
        }
    }
}
