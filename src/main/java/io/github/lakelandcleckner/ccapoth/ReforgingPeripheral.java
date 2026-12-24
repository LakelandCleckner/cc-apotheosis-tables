package io.github.lakelandcleckner.ccapoth;

import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dev.shadowsoffire.apotheosis.Apoth;
import dev.shadowsoffire.apotheosis.affix.reforging.ReforgingRecipe;
import dev.shadowsoffire.apotheosis.affix.reforging.ReforgingTableTile;
import dev.shadowsoffire.apotheosis.loot.LootCategory;
import dev.shadowsoffire.apotheosis.loot.LootController;
import dev.shadowsoffire.apotheosis.loot.LootRarity;
import dev.shadowsoffire.apotheosis.loot.RarityRegistry;
import dev.shadowsoffire.apotheosis.tiers.GenContext;
import dev.shadowsoffire.apotheosis.util.ApothMiscUtil;
import dev.shadowsoffire.placebo.util.EnchantmentUtils;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * Peripheral type "apoth_reforging_table". Slots: 1 = gear (kept by this mod), 2 = rarity material, 3 = sigils of rebirth
 * (2 and 3 are the table's own slots). Mirrors ReforgingMenu: same three choices the GUI shows this player.
 */
public class ReforgingPeripheral extends TablePeripheral {
    public static final String REFORGE_SEED = "apoth_reforge_seed";

    public ReforgingPeripheral(ServerLevel level, BlockPos pos) {
        super(level, pos);
    }

    @Override
    public String getType() {
        return "apoth_reforging_table";
    }

    private ReforgingTableTile tile() throws LuaException {
        if (level.getBlockEntity(pos) instanceof ReforgingTableTile t) return t;
        throw new LuaException("Reforging table has no block entity");
    }

    private ReforgingTableTile tileOrNull() {
        return level.getBlockEntity(pos) instanceof ReforgingTableTile t ? t : null;
    }

    @Override
    protected TableInventory inventory() {
        NonNullList<ItemStack> buf = buffer(1);
        ReforgingTableTile t = tileOrNull();
        TableInventory inv = new TableInventory(() -> { bufferChanged(); if (t != null) t.setChanged(); });
        inv.add("gear", () -> buf.get(0), s -> buf.set(0, s), s -> !LootCategory.forItem(s).isNone(), 1);
        if (t != null && t.getInventory() instanceof ItemStackHandler h) {
            inv.add("material", () -> h.getStackInSlot(0), s -> h.setStackInSlot(0, s), t::isValidRarityMat, 64);
            inv.add("sigils", () -> h.getStackInSlot(1), s -> h.setStackInSlot(1, s), s -> s.is(Apoth.Items.SIGIL_OF_REBIRTH), 64);
        }
        return inv;
    }

    private ItemStack gear() { return buffer(1).get(0); }

    private ItemStack tileSlot(ReforgingTableTile t, int i) {
        return t.getInventory().getStackInSlot(i);
    }

    private LootRarity rarity(ReforgingTableTile t) {
        ItemStack s = tileSlot(t, 0);
        return s.isEmpty() ? null : RarityRegistry.getMaterialRarity(s.getItem()).getOptional().orElse(null);
    }

    private static int seed(ServerPlayer p) {
        int seed = p.getPersistentData().getInt(REFORGE_SEED);
        if (seed == 0) {
            seed = p.getRandom().nextInt();
            p.getPersistentData().putInt(REFORGE_SEED, seed);
        }
        return seed;
    }

    private ItemStack choice(ServerPlayer p, ItemStack input, LootRarity rarity, int slot) {
        RandomSource rand = new XoroshiroRandomSource(0L);
        rand.setSeed((long) (seed(p) ^ BuiltInRegistries.ITEM.getKey(input.getItem()).hashCode() + slot));
        GenContext ctx = GenContext.forPlayer(rand, p);
        return LootController.createLootItem(input.copy(), rarity, ctx);
    }

    /** The three reforge choices for the gear in slot 1, with each one's cost. */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> getOptions(String playerName) throws LuaException {
        checkValid();
        ServerPlayer p = player(playerName);
        ReforgingTableTile t = tile();
        ItemStack input = gear();
        LootRarity rarity = rarity(t);
        ReforgingRecipe recipe = rarity == null ? null : t.getRecipeFor(rarity);
        Map<String, Object> out = new HashMap<>();
        out.put("item", describe(input, p));
        out.put("materials", tileSlot(t, 0).getCount());
        out.put("sigils", tileSlot(t, 1).getCount());
        out.put("playerLevel", p.experienceLevel);
        out.put("creative", p.isCreative());
        if (rarity != null) out.put("rarity", RarityRegistry.INSTANCE.getKey(rarity).toString());
        Map<Integer, Object> opts = new HashMap<>();
        if (input.isEmpty()) out.put("error", "No gear in the table");
        else if (rarity == null || recipe == null) out.put("error", "No rarity material in the table");
        else {
            for (int slot = 0; slot < 3; slot++) {
                Map<String, Object> m = new HashMap<>();
                int sig = recipe.sigilCost() * (slot + 1), mat = recipe.matCost() * (slot + 1), lv = recipe.levelCost() * (slot + 1);
                m.put("option", slot + 1);
                m.put("sigilCost", sig);
                m.put("materialCost", mat);
                m.put("levelCost", lv);
                m.put("xpCost", ApothMiscUtil.getExpCostForSlot(lv, slot));
                m.put("canAfford", p.isCreative()
                    || tileSlot(t, 1).getCount() >= sig && tileSlot(t, 0).getCount() >= mat && p.experienceLevel >= lv);
                m.put("result", describe(choice(p, input, rarity, slot), p));
                opts.put(slot + 1, m);
            }
        }
        out.put("options", opts);
        return out;
    }

    /** Reforge the gear in slot 1 into choice 1-3. The result replaces it in slot 1. */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> reforge(String playerName, int option) throws LuaException {
        checkValid();
        ServerPlayer p = player(playerName);
        if (option < 1 || option > 3) throw new LuaException("Option must be 1-3");
        int slot = option - 1;
        ReforgingTableTile t = tile();
        ItemStack input = gear();
        LootRarity rarity = rarity(t);
        ReforgingRecipe recipe = rarity == null ? null : t.getRecipeFor(rarity);
        if (input.isEmpty()) return fail("No gear in the table");
        if (recipe == null) return fail("No rarity material in the table");
        int sig = recipe.sigilCost() * (slot + 1), mat = recipe.matCost() * (slot + 1), lv = recipe.levelCost() * (slot + 1);
        if (!p.isCreative()) {
            if (tileSlot(t, 1).getCount() < sig) return fail("Not enough sigils of rebirth (needs " + sig + ")");
            if (tileSlot(t, 0).getCount() < mat) return fail("Not enough rarity material (needs " + mat + ")");
            if (p.experienceLevel < lv) return fail("Not enough levels (needs " + lv + ")");
        }
        ItemStack result = choice(p, input, rarity, slot);
        buffer(1).set(0, result);
        bufferChanged();
        if (!p.isCreative()) {
            ItemStackHandler h = (ItemStackHandler) t.getInventory();
            ItemStack m = h.getStackInSlot(0).copy(); m.shrink(mat); h.setStackInSlot(0, m.isEmpty() ? ItemStack.EMPTY : m);
            ItemStack s = h.getStackInSlot(1).copy(); s.shrink(sig); h.setStackInSlot(1, s.isEmpty() ? ItemStack.EMPTY : s);
            t.setChanged();
            EnchantmentUtils.chargeExperience(p, ApothMiscUtil.getExpCostForSlot(lv, slot));
        }
        p.getPersistentData().putInt(REFORGE_SEED, p.getRandom().nextInt());
        level.playSound(null, pos, Apoth.Sounds.REFORGE_ITEM_REFORGED.value(), SoundSource.BLOCKS, 0.25F, level.random.nextFloat() * 0.15F + 1.0F);
        Map<String, Object> out = new HashMap<>();
        out.put("ok", true);
        out.put("item", describe(result, p));
        return out;
    }
}
