package io.github.lakelandcleckner.ccapoth;

import dan200.computercraft.api.detail.VanillaDetailRegistries;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.api.peripheral.IPeripheral;
import dev.shadowsoffire.apotheosis.Apoth;
import dev.shadowsoffire.apotheosis.affix.AffixHelper;
import dev.shadowsoffire.apotheosis.affix.AffixInstance;
import dev.shadowsoffire.apotheosis.loot.LootRarity;
import dev.shadowsoffire.apotheosis.socket.gem.Purity;
import dev.shadowsoffire.placebo.reload.DynamicHolder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.AttributeTooltipContext;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

/** Shared parts of the four table peripherals: the inventory methods and item descriptions. */
public abstract class TablePeripheral implements IPeripheral {
    protected final ServerLevel level;
    protected final BlockPos pos;
    protected final Block block;

    protected TablePeripheral(ServerLevel level, BlockPos pos) {
        this.level = level;
        this.pos = pos.immutable();
        this.block = level.getBlockState(pos).getBlock();
    }

    /** Built fresh per call so it always reflects the world. */
    protected abstract TableInventory inventory();

    @Override
    public Object getTarget() {
        return inventory();
    }

    @Override
    public boolean equals(IPeripheral other) {
        return other != null && other.getClass() == getClass()
            && ((TablePeripheral) other).pos.equals(pos) && ((TablePeripheral) other).level == level;
    }

    protected void checkValid() throws LuaException {
        if (level.getBlockState(pos).getBlock() != block) throw new LuaException("Table is gone");
    }

    protected NonNullList<ItemStack> buffer(int n) {
        return Buffers.get(level).slots(level, pos, getType(), n);
    }

    protected void bufferChanged() {
        Buffers.get(level).setDirty();
    }

    protected ServerPlayer player(String name) throws LuaException {
        if (name == null || name.isEmpty()) throw new LuaException("Player name required");
        ServerPlayer p = level.getServer().getPlayerList().getPlayerByName(name);
        if (p == null) throw new LuaException("Player '" + name + "' is not online");
        return p;
    }

    protected static Map<String, Object> fail(String reason) {
        Map<String, Object> m = new HashMap<>();
        m.put("ok", false);
        m.put("error", reason);
        return m;
    }

    // ---------------------------------------------------------------- inventory methods

    @LuaFunction(mainThread = true)
    public final int size() throws LuaException {
        checkValid();
        return inventory().getSlots();
    }

    @LuaFunction(mainThread = true)
    public final Map<Integer, Object> list() throws LuaException {
        checkValid();
        TableInventory inv = inventory();
        Map<Integer, Object> out = new HashMap<>();
        for (int i = 0; i < inv.getSlots(); i++) {
            ItemStack s = inv.getStackInSlot(i);
            if (s.isEmpty()) continue;
            Map<String, Object> m = new HashMap<>(VanillaDetailRegistries.ITEM_STACK.getBasicDetails(s));
            out.put(i + 1, m);
        }
        return out;
    }

    /** Slot names in order, e.g. {"item", "lapis"}. */
    @LuaFunction(mainThread = true)
    public final Map<Integer, Object> getSlotNames() throws LuaException {
        checkValid();
        TableInventory inv = inventory();
        Map<Integer, Object> out = new HashMap<>();
        for (int i = 0; i < inv.getSlots(); i++) out.put(i + 1, inv.def(i).name());
        return out;
    }

    @LuaFunction(mainThread = true)
    public final Map<String, Object> getItemDetail(int slot) throws LuaException {
        checkValid();
        TableInventory inv = inventory();
        if (slot < 1 || slot > inv.getSlots()) throw new LuaException("Slot out of range");
        return describe(inv.getStackInSlot(slot - 1), null);
    }

    @LuaFunction(mainThread = true)
    public final int pushItems(IComputerAccess computer, String toName, int fromSlot, Optional<Integer> limit, Optional<Integer> toSlot) throws LuaException {
        checkValid();
        TableInventory from = inventory();
        IItemHandler to = handlerOf(computer, toName);
        if (fromSlot < 1 || fromSlot > from.getSlots()) throw new LuaException("From slot out of range");
        return move(from, fromSlot - 1, to, toSlot.orElse(0) - 1, limit.orElse(Integer.MAX_VALUE));
    }

    @LuaFunction(mainThread = true)
    public final int pullItems(IComputerAccess computer, String fromName, int fromSlot, Optional<Integer> limit, Optional<Integer> toSlot) throws LuaException {
        checkValid();
        TableInventory to = inventory();
        IItemHandler from = handlerOf(computer, fromName);
        if (fromSlot < 1 || fromSlot > from.getSlots()) throw new LuaException("From slot out of range");
        return move(from, fromSlot - 1, to, toSlot.orElse(0) - 1, limit.orElse(Integer.MAX_VALUE));
    }

    private static IItemHandler handlerOf(IComputerAccess computer, String name) throws LuaException {
        IPeripheral p = computer.getAvailablePeripheral(name);
        if (p == null) throw new LuaException("No peripheral named '" + name + "'");
        Object t = p.getTarget();
        if (t instanceof BlockEntity be && be.getLevel() instanceof ServerLevel sl && !be.isRemoved()) {
            IItemHandler h = sl.getCapability(Capabilities.ItemHandler.BLOCK, be.getBlockPos(), be.getBlockState(), be, null);
            if (h != null) return h;
        }
        if (t instanceof IItemHandler h) return h;
        if (t instanceof Container c) return new InvWrapper(c);
        throw new LuaException("'" + name + "' is not an inventory");
    }

    private static int move(IItemHandler from, int fromSlot, IItemHandler to, int toSlot, int limit) throws LuaException {
        if (toSlot >= to.getSlots()) throw new LuaException("To slot out of range");
        if (limit <= 0) return 0;
        ItemStack avail = from.extractItem(fromSlot, limit, true);
        if (avail.isEmpty()) return 0;
        ItemStack rest = avail.copy();
        if (toSlot >= 0) {
            rest = to.insertItem(toSlot, rest, true);
        } else {
            for (int i = 0; i < to.getSlots() && !rest.isEmpty(); i++) rest = to.insertItem(i, rest, true);
        }
        int n = avail.getCount() - rest.getCount();
        if (n <= 0) return 0;
        ItemStack moving = from.extractItem(fromSlot, n, false);
        ItemStack left = moving;
        if (toSlot >= 0) {
            left = to.insertItem(toSlot, left, false);
        } else {
            for (int i = 0; i < to.getSlots() && !left.isEmpty(); i++) left = to.insertItem(i, left, false);
        }
        if (!left.isEmpty()) from.insertItem(fromSlot, left, false); // put back anything that didn't fit
        return moving.getCount() - left.getCount();
    }

    // ---------------------------------------------------------------- descriptions

    /** CC's normal item detail plus Apotheosis data (rarity, affixes with text, sockets, gem, purity). */
    protected Map<String, Object> describe(ItemStack s, Player player) {
        if (s == null || s.isEmpty()) return null;
        Map<String, Object> m = new HashMap<>(VanillaDetailRegistries.ITEM_STACK.getDetails(s));
        try {
            DynamicHolder<LootRarity> r = AffixHelper.getRarity(s);
            if (r != null && r.isBound()) m.put("rarity", r.getId().toString());
        } catch (Throwable ignored) {}
        try {
            List<AffixInstance> affixes = new ArrayList<>(AffixHelper.getAffixes(s).values());
            affixes.sort(Comparator.comparing(a -> a.affix().getId()));
            if (!affixes.isEmpty()) m.put("affixes", describeAffixes(affixes, player));
        } catch (Throwable ignored) {}
        try {
            Integer sockets = s.get(Apoth.Components.SOCKETS);
            if (sockets != null) m.put("sockets", sockets);
            DynamicHolder<?> gem = s.get(Apoth.Components.GEM);
            if (gem != null && gem.isBound()) m.put("gem", gem.getId().toString());
            Purity purity = s.get(Apoth.Components.PURITY);
            if (purity != null) m.put("purity", purity.getSerializedName());
        } catch (Throwable ignored) {}
        return m;
    }

    protected Map<Integer, Object> describeAffixes(List<AffixInstance> affixes, Player player) {
        Map<Integer, Object> out = new HashMap<>();
        int i = 1;
        for (AffixInstance inst : affixes) {
            Map<String, Object> a = new HashMap<>();
            a.put("id", inst.affix().getId().toString());
            a.put("roll", inst.level());
            try { a.put("name", inst.getName(true).getString()); } catch (Throwable ignored) {}
            try {
                AttributeTooltipContext ctx = AttributeTooltipContext.of(player, Item.TooltipContext.of(level), TooltipFlag.NORMAL);
                a.put("description", inst.getDescription(ctx).getString());
            } catch (Throwable ignored) {}
            out.put(i++, a);
        }
        return out;
    }

    protected static Map<Integer, Object> describeEnchants(List<EnchantmentInstance> list) {
        Map<Integer, Object> out = new HashMap<>();
        int i = 1;
        for (EnchantmentInstance e : list) {
            Holder<Enchantment> h = e.enchantment;
            Map<String, Object> m = new HashMap<>();
            m.put("name", h.unwrapKey().map(k -> k.location().toString()).orElse("?"));
            m.put("level", e.level);
            try { m.put("displayName", Enchantment.getFullname(h, e.level).getString()); } catch (Throwable ignored) {}
            out.put(i++, m);
        }
        return out;
    }
}
