package io.github.lakelandcleckner.ccapoth;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

/** Per-world item buffers for the tables (the item being worked on, gem cutting inputs). */
public class Buffers extends SavedData {
    private static final String NAME = "cc_apoth_tables";
    private final Map<Long, NonNullList<ItemStack>> map = new HashMap<>();
    private final Map<Long, String> types = new HashMap<>();

    public static Buffers get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Buffers::new, Buffers::load, null), NAME);
    }

    /**
     * The buffer at pos, created or grown to at least n slots. If the buffer belonged to another kind
     * of table (one was broken without a break event and another placed), its items are dropped first.
     */
    public NonNullList<ItemStack> slots(ServerLevel level, BlockPos pos, String type, int n) {
        String old = types.get(pos.asLong());
        if (old != null && !old.equals(type)) dropAndRemove(level, pos);
        if (!type.equals(types.get(pos.asLong()))) { types.put(pos.asLong(), type); setDirty(); }
        NonNullList<ItemStack> l = map.get(pos.asLong());
        if (l == null || l.size() < n) {
            NonNullList<ItemStack> nl = NonNullList.withSize(n, ItemStack.EMPTY);
            if (l != null) for (int i = 0; i < l.size(); i++) nl.set(i, l.get(i));
            map.put(pos.asLong(), nl);
            setDirty();
            l = nl;
        }
        return l;
    }

    public void dropAndRemove(ServerLevel level, BlockPos pos) {
        types.remove(pos.asLong());
        NonNullList<ItemStack> l = map.remove(pos.asLong());
        if (l == null) return;
        for (ItemStack s : l) {
            if (!s.isEmpty()) Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, s);
        }
        setDirty();
    }

    private static Buffers load(CompoundTag tag, HolderLookup.Provider reg) {
        Buffers b = new Buffers();
        ListTag entries = tag.getList("entries", Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag e = entries.getCompound(i);
            int size = Math.max(1, e.getInt("size"));
            NonNullList<ItemStack> l = NonNullList.withSize(size, ItemStack.EMPTY);
            ListTag items = e.getList("items", Tag.TAG_COMPOUND);
            for (int j = 0; j < items.size(); j++) {
                CompoundTag it = items.getCompound(j);
                int slot = it.getInt("Slot");
                if (slot >= 0 && slot < size) l.set(slot, ItemStack.parseOptional(reg, it.getCompound("item")));
            }
            b.map.put(e.getLong("pos"), l);
            if (e.contains("type")) b.types.put(e.getLong("pos"), e.getString("type"));
        }
        return b;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag entries = new ListTag();
        for (Map.Entry<Long, NonNullList<ItemStack>> en : map.entrySet()) {
            CompoundTag e = new CompoundTag();
            e.putLong("pos", en.getKey());
            e.putInt("size", en.getValue().size());
            String type = types.get(en.getKey());
            if (type != null) e.putString("type", type);
            ListTag items = new ListTag();
            for (int i = 0; i < en.getValue().size(); i++) {
                ItemStack s = en.getValue().get(i);
                if (s.isEmpty()) continue;
                CompoundTag it = new CompoundTag();
                it.putInt("Slot", i);
                it.put("item", s.save(reg));
                items.add(it);
            }
            e.put("items", items);
            entries.add(e);
        }
        tag.put("entries", entries);
        return tag;
    }
}
