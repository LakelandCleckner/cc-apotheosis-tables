package io.github.lakelandcleckner.ccapoth;

import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dev.shadowsoffire.apotheosis.AdventureConfig;
import dev.shadowsoffire.apotheosis.Apoth;
import dev.shadowsoffire.apotheosis.affix.Affix;
import dev.shadowsoffire.apotheosis.affix.AffixHelper;
import dev.shadowsoffire.apotheosis.affix.AffixInstance;
import dev.shadowsoffire.apotheosis.affix.AffixRegistry;
import dev.shadowsoffire.apotheosis.affix.ItemAffixes;
import dev.shadowsoffire.apotheosis.affix.augmenting.AugmentingMenu;
import dev.shadowsoffire.apotheosis.affix.augmenting.AugmentingTableTile;
import dev.shadowsoffire.apotheosis.loot.LootController;
import dev.shadowsoffire.apotheosis.tiers.GenContext;
import dev.shadowsoffire.placebo.reload.DynamicHolder;
import dev.shadowsoffire.placebo.util.EnchantmentUtils;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.random.WeightedEntry;
import net.minecraft.util.random.WeightedRandom;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * Peripheral type "apoth_augmenting_table". Slots: 1 = affixed gear (kept by this mod), 2 = sigils of enhancement (the table's own).
 * Mirrors AugmentingMenu: upgrade an affix roll by 0.25, or reroll one affix into another.
 */
public class AugmentingPeripheral extends TablePeripheral {
    public AugmentingPeripheral(ServerLevel level, BlockPos pos) {
        super(level, pos);
    }

    @Override
    public String getType() {
        return "apoth_augmenting_table";
    }

    private AugmentingTableTile tileOrNull() {
        return level.getBlockEntity(pos) instanceof AugmentingTableTile t ? t : null;
    }

    private AugmentingTableTile tile() throws LuaException {
        AugmentingTableTile t = tileOrNull();
        if (t == null) throw new LuaException("Augmenting table has no block entity");
        return t;
    }

    @Override
    protected TableInventory inventory() {
        NonNullList<ItemStack> buf = buffer(1);
        AugmentingTableTile t = tileOrNull();
        TableInventory inv = new TableInventory(() -> { bufferChanged(); if (t != null) t.setChanged(); });
        inv.add("gear", () -> buf.get(0), s -> buf.set(0, s), AffixHelper::hasAffixes, 1);
        if (t != null && t.getInventory() instanceof ItemStackHandler h) {
            inv.add("sigils", () -> h.getStackInSlot(0), s -> h.setStackInSlot(0, s), s -> s.is(Apoth.Items.SIGIL_OF_ENHANCEMENT), 64);
        }
        return inv;
    }

    private ItemStack gear() { return buffer(1).get(0); }

    private int sigils(AugmentingTableTile t) { return t.getInventory().getStackInSlot(0).getCount(); }

    private void useSigils(AugmentingTableTile t, int n) {
        ItemStackHandler h = (ItemStackHandler) t.getInventory();
        ItemStack s = h.getStackInSlot(0).copy();
        s.shrink(n);
        h.setStackInSlot(0, s.isEmpty() ? ItemStack.EMPTY : s);
        t.setChanged();
    }

    private void sounds() {
        level.playSound(null, pos, SoundEvents.EVOKER_CAST_SPELL, SoundSource.PLAYERS, 1.0F, level.random.nextFloat() * 0.25F + 1.0F);
        level.playSound(null, pos, SoundEvents.AMETHYST_CLUSTER_STEP, SoundSource.PLAYERS, 0.34F, level.random.nextFloat() * 0.2F + 0.8F);
        level.playSound(null, pos, SoundEvents.SMITHING_TABLE_USE, SoundSource.PLAYERS, 0.45F, level.random.nextFloat() * 0.75F + 0.5F);
    }

    private static Map<String, Object> costs() {
        Map<String, Object> c = new HashMap<>();
        c.put("upgradeSigils", AdventureConfig.upgradeSigilCost);
        c.put("upgradeLevels", AdventureConfig.upgradeLevelCost);
        c.put("rerollSigils", AdventureConfig.rerollSigilCost);
        c.put("rerollLevels", AdventureConfig.rerollLevelCost);
        return c;
    }

    /** The gear's affixes (in the GUI's order), what each can do, and the costs. */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> getAffixes(String playerName) throws LuaException {
        checkValid();
        ServerPlayer p = player(playerName);
        AugmentingTableTile t = tile();
        ItemStack stack = gear();
        Map<String, Object> out = new HashMap<>();
        out.put("item", describe(stack, p));
        out.put("sigils", sigils(t));
        out.put("playerLevel", p.experienceLevel);
        out.put("creative", p.isCreative());
        out.put("costs", costs());
        boolean creative = p.isCreative();
        out.put("canAffordUpgrade", creative || sigils(t) >= AdventureConfig.upgradeSigilCost && p.experienceLevel >= AdventureConfig.upgradeLevelCost);
        out.put("canAffordReroll", creative || sigils(t) >= AdventureConfig.rerollSigilCost && p.experienceLevel >= AdventureConfig.rerollLevelCost);
        List<AffixInstance> affixes = AugmentingMenu.computeItemAffixes(stack);
        Map<Integer, Object> list = describeAffixes(affixes, p);
        for (int i = 0; i < affixes.size(); i++) {
            @SuppressWarnings("unchecked")
            Map<String, Object> a = (Map<String, Object>) list.get(i + 1);
            AffixInstance inst = affixes.get(i);
            a.put("index", i + 1);
            a.put("canUpgrade", AugmentingMenu.canAugment(inst));
            int alts = 0;
            try { alts = (int) LootController.getAlternativeAffixes(p, stack, inst.getRarity(), inst.affix()).count(); } catch (Throwable ignored) {}
            a.put("alternatives", alts);
        }
        out.put("affixes", list);
        if (stack.isEmpty()) out.put("error", "No gear in the table");
        return out;
    }

    private AffixInstance pick(ItemStack stack, int index) throws LuaException {
        List<AffixInstance> affixes = AugmentingMenu.computeItemAffixes(stack);
        if (index < 1 || index > affixes.size()) throw new LuaException("Affix index out of range (1-" + affixes.size() + ")");
        return affixes.get(index - 1);
    }

    /** Raise affix number `index` by 0.25 roll (max 1.0). */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> upgrade(String playerName, int index) throws LuaException {
        checkValid();
        ServerPlayer p = player(playerName);
        AugmentingTableTile t = tile();
        ItemStack stack = gear();
        if (stack.isEmpty()) return fail("No gear in the table");
        AffixInstance inst = pick(stack, index);
        if (!AugmentingMenu.canAugment(inst)) return fail("That affix can't be upgraded");
        if (!p.isCreative()) {
            if (sigils(t) < AdventureConfig.upgradeSigilCost) return fail("Not enough sigils of enhancement (needs " + AdventureConfig.upgradeSigilCost + ")");
            if (p.experienceLevel < AdventureConfig.upgradeLevelCost) return fail("Not enough levels (needs " + AdventureConfig.upgradeLevelCost + ")");
            useSigils(t, AdventureConfig.upgradeSigilCost);
            EnchantmentUtils.chargeExperience(p, EnchantmentUtils.getTotalExperienceForLevel(AdventureConfig.upgradeLevelCost));
        }
        ItemStack result = stack.copy();
        AffixHelper.applyAffix(result, inst.withNewLevel(Math.min(inst.level() + 0.25F, 1.0F)));
        buffer(1).set(0, result);
        bufferChanged();
        sounds();
        Map<String, Object> out = new HashMap<>();
        out.put("ok", true);
        out.put("item", describe(result, p));
        return out;
    }

    /** Replace affix number `index` with a random other affix (same rules and weights as the GUI). */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> reroll(String playerName, int index) throws LuaException {
        checkValid();
        ServerPlayer p = player(playerName);
        AugmentingTableTile t = tile();
        ItemStack stack = gear();
        if (stack.isEmpty()) return fail("No gear in the table");
        AffixInstance inst = pick(stack, index);
        List<DynamicHolder<Affix>> alternatives = LootController.getAlternativeAffixes(p, stack, inst.getRarity(), inst.affix()).toList();
        if (alternatives.isEmpty()) return fail("No other affix can replace that one");
        if (!p.isCreative()) {
            if (sigils(t) < AdventureConfig.rerollSigilCost) return fail("Not enough sigils of enhancement (needs " + AdventureConfig.rerollSigilCost + ")");
            if (p.experienceLevel < AdventureConfig.rerollLevelCost) return fail("Not enough levels (needs " + AdventureConfig.rerollLevelCost + ")");
            useSigils(t, AdventureConfig.rerollSigilCost);
            EnchantmentUtils.chargeExperience(p, EnchantmentUtils.getTotalExperienceForLevel(AdventureConfig.rerollLevelCost));
        }
        ItemStack result = stack.copy();
        ItemAffixes.Builder builder = result.getOrDefault(Apoth.Components.AFFIXES, ItemAffixes.EMPTY).toBuilder();
        builder.remove(inst.affix());
        GenContext ctx = GenContext.forPlayer(p);
        List<WeightedEntry.Wrapper<Affix>> weighted = alternatives.stream().map(a -> a.get().<Affix>wrap(ctx.tier(), ctx.luck())).toList();
        DynamicHolder<Affix> newAffix = WeightedRandom.getRandomItem(p.getRandom(), weighted)
            .map(WeightedEntry.Wrapper::data)
            .<DynamicHolder<Affix>>map(AffixRegistry.INSTANCE::holder)
            .orElse(null);
        if (newAffix == null) newAffix = alternatives.get(p.getRandom().nextInt(alternatives.size()));
        builder.upgrade(newAffix, p.getRandom().nextFloat());
        AffixHelper.setAffixes(result, builder.build());
        buffer(1).set(0, result);
        bufferChanged();
        t.setChanged();
        sounds();
        Map<String, Object> out = new HashMap<>();
        out.put("ok", true);
        out.put("newAffix", newAffix.getId().toString());
        out.put("item", describe(result, p));
        return out;
    }
}
