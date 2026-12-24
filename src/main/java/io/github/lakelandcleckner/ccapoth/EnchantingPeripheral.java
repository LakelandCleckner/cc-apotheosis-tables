package io.github.lakelandcleckner.ccapoth;

import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dev.shadowsoffire.apothic_enchanting.Ench;
import dev.shadowsoffire.apothic_enchanting.table.ApothEnchantmentHelper;
import dev.shadowsoffire.apothic_enchanting.table.ApothEnchantmentMenu;
import dev.shadowsoffire.apothic_enchanting.table.EnchantmentTableItemHandler;
import dev.shadowsoffire.apothic_enchanting.table.EnchantmentTableStats;
import dev.shadowsoffire.apothic_enchanting.table.infusion.InfusionRecipe;
import dev.shadowsoffire.apothic_enchanting.util.MiscUtil;
import dev.shadowsoffire.placebo.util.EnchantmentUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.level.block.entity.EnchantingTableBlockEntity;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * Peripheral type "apoth_enchanting_table". Slots: 1 = item to enchant (kept by this mod), 2 = lapis (the table's own).
 * Mirrors ApothEnchantmentMenu: same costs, same enchantments, same clues, same player enchantment seed.
 */
public class EnchantingPeripheral extends TablePeripheral {
    public EnchantingPeripheral(ServerLevel level, net.minecraft.core.BlockPos pos) {
        super(level, pos);
    }

    @Override
    public String getType() {
        return "apoth_enchanting_table";
    }

    private ItemStackHandler lapisHandler() {
        if (level.getBlockEntity(pos) instanceof EnchantingTableBlockEntity be) return be.getData(EnchantmentTableItemHandler.TYPE);
        return null;
    }

    private void lapisChanged() {
        if (level.getBlockEntity(pos) instanceof EnchantingTableBlockEntity be) be.setChanged();
    }

    @Override
    protected TableInventory inventory() {
        NonNullList<ItemStack> buf = buffer(1);
        ItemStackHandler lapis = lapisHandler();
        TableInventory inv = new TableInventory(() -> { bufferChanged(); lapisChanged(); });
        inv.add("item", () -> buf.get(0), s -> buf.set(0, s), this::canEnchant, 1);
        if (lapis != null) {
            inv.add("lapis", () -> lapis.getStackInSlot(0), s -> lapis.setStackInSlot(0, s), s -> s.is(Tags.Items.ENCHANTING_FUELS), 64);
        }
        return inv;
    }

    private boolean canEnchant(ItemStack s) {
        if (s.is(Tags.Items.ENCHANTING_FUELS)) return false;
        if (InfusionRecipe.findItemMatch(level, s) != null) return true;
        return s.getItem().isEnchantable(s);
    }

    private ItemStack item() { return buffer(1).get(0); }

    private ItemStack lapis() {
        ItemStackHandler h = lapisHandler();
        return h == null ? ItemStack.EMPTY : h.getStackInSlot(0);
    }

    private Map<String, Object> statsMap(EnchantmentTableStats st, ServerPlayer p) {
        Map<String, Object> m = new HashMap<>();
        m.put("eterna", st.tableEterna());
        if (p != null) m.put("playerEterna", st.eterna(p));
        m.put("quanta", st.quanta());
        m.put("arcana", st.arcana());
        m.put("clues", st.clues());
        m.put("stable", st.stable());
        m.put("treasure", st.treasure());
        return m;
    }

    /** Eterna / Quanta / Arcana etc. from the bookshelves around the table. */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> getStats() throws LuaException {
        checkValid();
        return statsMap(EnchantmentTableStats.gatherStats(level, pos), null);
    }

    private record Options(int[] costs, List<List<EnchantmentInstance>> clues, boolean[] allShown, String reason) {}

    private List<EnchantmentInstance> enchantList(RandomSource random, int seed, ItemStack stack, int slot, int cost,
                                                  EnchantmentTableStats st, ServerPlayer p) {
        random.setSeed(seed + slot);
        List<EnchantmentInstance> list = new ArrayList<>(ApothEnchantmentHelper.selectEnchantment(
            random, stack, cost, st, level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)));
        InfusionRecipe match = InfusionRecipe.findMatch(level, stack, st.eterna(p), st.quanta(), st.arcana());
        if (slot == 2 && match != null) {
            list.clear();
            list.add(new EnchantmentInstance(level.holderOrThrow(Ench.Enchantments.INFUSION), 1));
        }
        return list;
    }

    private Options compute(ServerPlayer p, ItemStack stack, EnchantmentTableStats st) {
        int[] costs = new int[3];
        List<List<EnchantmentInstance>> clues = new ArrayList<>();
        boolean[] allShown = new boolean[3];
        for (int i = 0; i < 3; i++) clues.add(new ArrayList<>());
        if (stack.isEmpty()) return new Options(costs, clues, allShown, "No item in the table");
        InfusionRecipe itemMatch = InfusionRecipe.findItemMatch(level, stack);
        if (stack.getCount() != 1 || !(itemMatch != null || stack.getItem().isEnchantable(stack) && ApothEnchantmentMenu.isEnchantableEnough(stack))) {
            return new Options(costs, clues, allShown, "Item can't be enchanted");
        }
        RandomSource random = RandomSource.create();
        int seed = p.getEnchantmentSeed();
        float eterna = st.eterna(p);
        if (eterna < 1.5F) eterna = 1.5F;
        random.setSeed(seed);
        for (int slot = 0; slot < 3; slot++) {
            costs[slot] = ApothEnchantmentHelper.getEnchantmentCost(random, slot, eterna, stack);
            if (costs[slot] < slot + 1) costs[slot]++;
            costs[slot] = EventHooks.onEnchantmentLevelSet(level, pos, slot, Math.round(eterna), stack, costs[slot]);
        }
        InfusionRecipe infusion = InfusionRecipe.findMatch(level, stack, st.eterna(p), st.quanta(), st.arcana());
        if (infusion != null) {
            int recipeLevel = Math.max((int) Math.ceil(infusion.getRequirements().eterna()), 3);
            costs[2] = Math.min(costs[2], recipeLevel);
        }
        for (int slot = 0; slot < 3; slot++) {
            if (costs[slot] <= 0) continue;
            List<EnchantmentInstance> list = enchantList(random, seed, stack, slot, costs[slot], st, p);
            if (list.isEmpty()) continue;
            List<EnchantmentInstance> shown = clues.get(slot);
            EnchantmentInstance first = list.remove(random.nextInt(list.size()));
            int n = st.clues();
            if (n-- > 0) shown.add(first);
            while (n-- > 0 && !list.isEmpty()) shown.add(list.remove(random.nextInt(list.size())));
            allShown[slot] = list.isEmpty();
        }
        return new Options(costs, clues, allShown, null);
    }

    /**
     * What the table offers this player for the item in slot 1, exactly as the GUI would show it
     * (enchantments beyond the table's clue count stay hidden, like in the GUI).
     */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> getOptions(String playerName) throws LuaException {
        checkValid();
        ServerPlayer p = player(playerName);
        EnchantmentTableStats st = EnchantmentTableStats.gatherStats(level, pos);
        ItemStack stack = item();
        Options o = compute(p, stack, st);
        Map<String, Object> out = new HashMap<>();
        out.put("stats", statsMap(st, p));
        out.put("item", describe(stack, p));
        out.put("lapis", lapis().getCount());
        out.put("playerLevel", p.experienceLevel);
        out.put("creative", p.getAbilities().instabuild);
        if (o.reason() != null) out.put("error", o.reason());
        Map<Integer, Object> opts = new HashMap<>();
        for (int slot = 0; slot < 3; slot++) {
            if (o.costs()[slot] <= 0) continue;
            Map<String, Object> m = new HashMap<>();
            m.put("option", slot + 1);
            m.put("level", o.costs()[slot]);
            m.put("lapisCost", slot + 1);
            m.put("xpCost", MiscUtil.getExpCostForSlot(o.costs()[slot], slot));
            m.put("enchantments", describeEnchants(o.clues().get(slot)));
            m.put("allShown", o.allShown()[slot]);
            boolean ok = p.getAbilities().instabuild
                || lapis().getCount() >= slot + 1 && p.experienceLevel >= slot + 1 && p.experienceLevel >= o.costs()[slot];
            m.put("canAfford", ok);
            opts.put(slot + 1, m);
        }
        out.put("options", opts);
        return out;
    }

    /** Enchant the item in slot 1 with option 1-3, charging the player's XP and the table's lapis. */
    @LuaFunction(mainThread = true)
    public final Map<String, Object> enchant(String playerName, int option) throws LuaException {
        checkValid();
        ServerPlayer p = player(playerName);
        if (option < 1 || option > 3) throw new LuaException("Option must be 1-3");
        int id = option - 1;
        EnchantmentTableStats st = EnchantmentTableStats.gatherStats(level, pos);
        ItemStack toEnchant = item();
        Options o = compute(p, toEnchant, st);
        if (o.reason() != null) return fail(o.reason());
        int lvl = o.costs()[id];
        int cost = id + 1;
        ItemStack lapis = lapis();
        boolean creative = p.getAbilities().instabuild;
        if ((lapis.isEmpty() || lapis.getCount() < cost) && !creative) return fail("Not enough lapis (needs " + cost + ")");
        if (lvl <= 0) return fail("Option not available");
        if (!creative && (p.experienceLevel < cost || p.experienceLevel < lvl)) return fail("Not enough levels (needs " + lvl + ")");

        float eterna = st.eterna(p), quanta = st.quanta(), arcana = st.arcana();
        List<EnchantmentInstance> list = enchantList(RandomSource.create(), p.getEnchantmentSeed(), toEnchant, id, lvl, st, p);
        if (list.isEmpty()) return fail("Nothing to apply");

        ItemStack result;
        if (list.get(0).enchantment.is(Ench.Enchantments.INFUSION)) {
            InfusionRecipe match = InfusionRecipe.findMatch(level, toEnchant, eterna, quanta, arcana);
            if (match == null) return fail("Infusion recipe no longer matches");
            EnchantmentUtils.chargeExperience(p, MiscUtil.getExpCostForSlot(lvl, id));
            p.onEnchantmentPerformed(toEnchant, 0);
            result = match.assemble(toEnchant, eterna, quanta, arcana);
        } else {
            EnchantmentUtils.chargeExperience(p, MiscUtil.getExpCostForSlot(lvl, id));
            p.onEnchantmentPerformed(toEnchant, 0);
            result = toEnchant.getItem().applyEnchantments(toEnchant, list);
        }
        buffer(1).set(0, result);
        bufferChanged();
        if (!creative) {
            ItemStackHandler h = lapisHandler();
            if (h != null) {
                ItemStack l = h.getStackInSlot(0).copy();
                l.shrink(cost);
                h.setStackInSlot(0, l.isEmpty() ? ItemStack.EMPTY : l);
                lapisChanged();
            }
        }
        p.awardStat(Stats.ENCHANT_ITEM);
        try { Ench.Triggers.ENCHANTED.trigger(p, result, lvl, eterna, quanta, arcana, st.stable()); } catch (Throwable ignored) {}
        CriteriaTriggers.ENCHANTED_ITEM.trigger(p, result, lvl);
        level.playSound(null, pos, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.BLOCKS, 1.0F, level.random.nextFloat() * 0.1F + 0.9F);

        Map<String, Object> out = new HashMap<>();
        out.put("ok", true);
        out.put("item", describe(result, p));
        out.put("enchantments", describeEnchants(list));
        return out;
    }
}
