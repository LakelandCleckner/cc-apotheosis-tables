package io.github.lakelandcleckner.ccapoth;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * The inventory a table peripheral shows to CC and to AP bridges: buffer slots kept by this mod
 * plus the table's own material slots. Each slot has its own rules.
 */
public class TableInventory implements IItemHandler {
    public record SlotDef(String name, Supplier<ItemStack> get, Consumer<ItemStack> set, Predicate<ItemStack> valid, IntSupplier limit) {}

    private final List<SlotDef> slots = new ArrayList<>();
    private final Runnable onChange;

    public TableInventory(Runnable onChange) {
        this.onChange = onChange;
    }

    public TableInventory add(String name, Supplier<ItemStack> get, Consumer<ItemStack> set, Predicate<ItemStack> valid, int limit) {
        slots.add(new SlotDef(name, get, set, valid, () -> limit));
        return this;
    }

    public SlotDef def(int slot) { return slots.get(slot); }

    @Override
    public int getSlots() { return slots.size(); }

    @Override
    public ItemStack getStackInSlot(int slot) { return slots.get(slot).get().get(); }

    public void set(int slot, ItemStack stack) {
        slots.get(slot).set().accept(stack);
        onChange.run();
    }

    @Override
    public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        if (stack.isEmpty()) return ItemStack.EMPTY;
        if (slot < 0 || slot >= slots.size()) return stack;
        SlotDef d = slots.get(slot);
        if (!d.valid().test(stack)) return stack;
        ItemStack cur = d.get().get();
        int limit = Math.min(d.limit().getAsInt(), stack.getMaxStackSize());
        if (!cur.isEmpty()) {
            if (!ItemStack.isSameItemSameComponents(cur, stack)) return stack;
            limit -= cur.getCount();
        }
        if (limit <= 0) return stack;
        int move = Math.min(limit, stack.getCount());
        if (!simulate) {
            if (cur.isEmpty()) d.set().accept(stack.copyWithCount(move));
            else { ItemStack n = cur.copy(); n.grow(move); d.set().accept(n); }
            onChange.run();
        }
        return move == stack.getCount() ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - move);
    }

    @Override
    public ItemStack extractItem(int slot, int amount, boolean simulate) {
        if (amount <= 0 || slot < 0 || slot >= slots.size()) return ItemStack.EMPTY;
        SlotDef d = slots.get(slot);
        ItemStack cur = d.get().get();
        if (cur.isEmpty()) return ItemStack.EMPTY;
        int move = Math.min(amount, cur.getCount());
        ItemStack out = cur.copyWithCount(move);
        if (!simulate) {
            ItemStack rest = cur.copy();
            rest.shrink(move);
            d.set().accept(rest.isEmpty() ? ItemStack.EMPTY : rest);
            onChange.run();
        }
        return out;
    }

    @Override
    public int getSlotLimit(int slot) { return slots.get(slot).limit().getAsInt(); }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) { return slots.get(slot).valid().test(stack); }
}
