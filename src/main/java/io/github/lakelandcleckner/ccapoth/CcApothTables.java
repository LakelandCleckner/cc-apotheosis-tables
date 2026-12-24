package io.github.lakelandcleckner.ccapoth;

import dan200.computercraft.api.peripheral.PeripheralCapability;
import dev.shadowsoffire.apotheosis.Apoth;
import dev.shadowsoffire.apothic_enchanting.table.ApothEnchantingTableBlock;
import dev.shadowsoffire.apothic_enchanting.table.RavenEnchantingTableBlock;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * Server-only add-on: ComputerCraft peripherals for the Apotheosis enchanting, reforging,
 * augmenting and gem cutting tables. See API.md for the Lua side.
 */
@Mod(CcApothTables.MODID)
public class CcApothTables {
    public static final String MODID = "cc_apoth_tables";

    public CcApothTables(IEventBus modBus) {
        modBus.addListener(this::registerCaps);
        NeoForge.EVENT_BUS.addListener(this::onBreak);
    }

    private void registerCaps(RegisterCapabilitiesEvent e) {
        e.registerBlock(PeripheralCapability.get(),
            (level, pos, state, be, side) -> level instanceof ServerLevel sl ? new ReforgingPeripheral(sl, pos) : null,
            Apoth.Blocks.REFORGING_TABLE.value(), Apoth.Blocks.SIMPLE_REFORGING_TABLE.value());
        e.registerBlock(PeripheralCapability.get(),
            (level, pos, state, be, side) -> level instanceof ServerLevel sl ? new AugmentingPeripheral(sl, pos) : null,
            Apoth.Blocks.AUGMENTING_TABLE.value());
        e.registerBlock(PeripheralCapability.get(),
            (level, pos, state, be, side) -> level instanceof ServerLevel sl ? new GemCuttingPeripheral(sl, pos) : null,
            Apoth.Blocks.GEM_CUTTING_TABLE.value());

        List<Block> tables = new ArrayList<>();
        for (Block b : BuiltInRegistries.BLOCK) {
            if (b instanceof ApothEnchantingTableBlock && !(b instanceof RavenEnchantingTableBlock)) tables.add(b);
        }
        if (!tables.isEmpty()) {
            e.registerBlock(PeripheralCapability.get(),
                (level, pos, state, be, side) -> level instanceof ServerLevel sl ? new EnchantingPeripheral(sl, pos) : null,
                tables.toArray(new Block[0]));
        }
    }

    private void onBreak(BlockEvent.BreakEvent e) {
        if (e.getLevel() instanceof ServerLevel sl) Buffers.get(sl).dropAndRemove(sl, e.getPos());
    }
}
