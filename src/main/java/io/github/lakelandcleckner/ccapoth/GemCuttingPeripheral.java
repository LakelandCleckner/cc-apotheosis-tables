package io.github.lakelandcleckner.ccapoth;

import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dev.shadowsoffire.apotheosis.Apoth;
import dev.shadowsoffire.apotheosis.socket.gem.cutting.GemCuttingMenu;
import dev.shadowsoffire.apotheosis.socket.gem.cutting.GemCuttingRecipe;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * Peripheral type "apoth_gem_cutting_table". The table has no inventory of its own, so all four slots are kept by this mod:
 * 1 = base gem, 2 = top (gem dust), 3 = left, 4 = right. Mirrors GemCuttingMenu.
 */
public class GemCuttingPeripheral extends TablePeripheral {
    private static final String[] NAMES = { "base", "top", "left", "right" };

    public GemCuttingPeripheral(ServerLevel level, BlockPos pos) {
        super(level, pos);
    }

    @Override
    public String getType() {
        return "apoth_gem_cutting_table";
    }

    @Override
    protected TableInventory inventory() {
        NonNullList<ItemStack> buf = buffer(4);
        GemCuttingRecipe.CuttingRecipeInput in = new GemCuttingRecipe.CuttingRecipeInput(new ItemStackHandler(buf));
        TableInventory inv = new TableInventory(this::bufferChanged);
        for (int i = 0; i < 4; i++) {
            final int slot = i;
            inv.add(NAMES[i], () -> buf.get(slot), s -> buf.set(slot, s), s -> valid(in, slot, s), slot == 0 ? 1 : 64);
        }
        return inv;
    }

    private boolean valid(GemCuttingRecipe.CuttingRecipeInput in, int slot, ItemStack s) {
        for (RecipeHolder<GemCuttingRecipe> h : GemCuttingMenu.getRecipes(level)) {
            GemCuttingRecipe r = h.value();
            boolean ok = switch (slot) {
                case 0 -> r.isValidBaseItem(in, s);
                case 1 -> r.isValidTopItem(in, s);
                case 2 -> r.isValidLeftItem(in, s);
                default -> r.isValidRightItem(in, s);
            };
            if (ok) return true;
        }
        return false;
    }

    private GemCuttingRecipe match(GemCuttingRecipe.CuttingRecipeInput in) {
        for (RecipeHolder<GemCuttingRecipe> h : GemCuttingMenu.getRecipes(level)) {
            if (h.value().matches(in, level)) return h.value();
        }
        return null;
    }

    /** Whether the four slots make a valid cut, and what it would produce. */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> getRecipe() throws LuaException {
        checkValid();
        NonNullList<ItemStack> buf = buffer(4);
        NonNullList<ItemStack> copy = NonNullList.withSize(4, ItemStack.EMPTY);
        for (int i = 0; i < 4; i++) copy.set(i, buf.get(i).copy());
        GemCuttingRecipe.CuttingRecipeInput in = new GemCuttingRecipe.CuttingRecipeInput(new ItemStackHandler(copy));
        Map<String, Object> out = new HashMap<>();
        Map<String, Object> slots = new HashMap<>();
        for (int i = 0; i < 4; i++) {
            Map<String, Object> d = describe(buf.get(i), null);
            if (d != null) slots.put(NAMES[i], d);
        }
        out.put("slots", slots);
        GemCuttingRecipe r = match(in);
        out.put("canCut", r != null);
        if (r != null) out.put("result", describe(r.assemble(in, level.registryAccess()), null));
        return out;
    }

    /** Cut: the result replaces the base gem in slot 1; the other slots are used up as the recipe says. */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> cut(Optional<String> playerName) throws LuaException {
        checkValid();
        ServerPlayer p = playerName.isPresent() ? player(playerName.get()) : null;
        NonNullList<ItemStack> buf = buffer(4);
        GemCuttingRecipe.CuttingRecipeInput in = new GemCuttingRecipe.CuttingRecipeInput(new ItemStackHandler(buf));
        GemCuttingRecipe r = match(in);
        if (r == null) return fail("Those items don't make a valid cut");
        ItemStack out = r.assemble(in, level.registryAccess());
        r.decrementInputs(in, level);
        buf.set(0, out);
        bufferChanged();
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.BLOCKS, 1.0F, 1.5F + 0.35F * (1.0F - 2.0F * level.random.nextFloat()));
        if (p != null) {
            try { Apoth.Triggers.GEM_CUTTING.trigger(p, out); } catch (Throwable ignored) {}
        }
        Map<String, Object> res = new HashMap<>();
        res.put("ok", true);
        res.put("item", describe(out, p));
        return res;
    }
}
