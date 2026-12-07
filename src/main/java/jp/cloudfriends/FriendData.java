package jp.cloudfriends;

import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** World-persistent friend UUID registry. This is local world data, not an online account service. */
public final class FriendData extends SavedData {
    private static final String KEY = "cloudfriends_data";
    private final Map<UUID, Set<UUID>> friends = new HashMap<>();

    public static FriendData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
            new Factory<>(FriendData::new, FriendData::load), KEY);
    }
    public static FriendData load(CompoundTag tag) {
        FriendData data = new FriendData();
        ListTag rows = tag.getList("friends", 10);
        for (int i = 0; i < rows.size(); i++) {
            CompoundTag row = rows.getCompound(i);
            try {
                UUID owner = UUID.fromString(row.getString("owner"));
                Set<UUID> set = data.friends.computeIfAbsent(owner, k -> new HashSet<>());
                ListTag ids = row.getList("ids", 8);
                for (int j = 0; j < ids.size(); j++) set.add(UUID.fromString(ids.getString(j)));
            } catch (IllegalArgumentException ignored) { }
        }
        return data;
    }
    @Override public CompoundTag save(CompoundTag tag) {
        ListTag rows = new ListTag();
        friends.forEach((owner, ids) -> {
            CompoundTag row = new CompoundTag(); row.putString("owner", owner.toString());
            ListTag list = new ListTag(); ids.forEach(id -> list.add(StringTag.valueOf(id.toString())));
            row.put("ids", list); rows.add(row);
        });
        tag.put("friends", rows); return tag;
    }
    public boolean add(UUID a, UUID b) {
        boolean changed = friends.computeIfAbsent(a, k -> new HashSet<>()).add(b);
        changed |= friends.computeIfAbsent(b, k -> new HashSet<>()).add(a);
        if (changed) setDirty(); return changed;
    }
    public boolean remove(UUID a, UUID b) {
        Set<UUID> aFriends = friends.get(a);
        Set<UUID> bFriends = friends.get(b);
        boolean changed = aFriends != null && aFriends.remove(b);
        changed |= bFriends != null && bFriends.remove(a);
        if (changed) setDirty(); return changed;
    }
    public Set<UUID> list(UUID owner) { return Set.copyOf(friends.getOrDefault(owner, Set.of())); }
}
