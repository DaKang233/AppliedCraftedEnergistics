// Copyright (c) 2026 DaKang233.
// SPDX-License-Identifier: LGPL-3.0-only

package com.appliedcraftedenergistics.gametest;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.GenericStack;
import appeng.api.util.AEColor;
import appeng.blockentity.networking.CableBusBlockEntity;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.core.definitions.AEParts;
import appeng.helpers.InterfaceLogicHost;
import appeng.me.service.P2PService;
import appeng.util.SettingsFrom;

import com.appliedcraftedenergistics.AppliedCraftedEnergistics;
import com.appliedcraftedenergistics.device.GasInterfaceBlockEntity;
import com.appliedcraftedenergistics.gas.GasKey;
import com.appliedcraftedenergistics.init.ACEBlocks;
import com.appliedcraftedenergistics.init.ACEDataComponents;
import com.appliedcraftedenergistics.init.ACEItems;
import com.appliedcraftedenergistics.init.ACEParts;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.ty.createcraftedbeginning.api.gas.GasAction;
import net.ty.createcraftedbeginning.api.gas.GasCapabilities;
import net.ty.createcraftedbeginning.api.gas.handler.GasStorageHandler;
import net.ty.createcraftedbeginning.content.airtights.airtightcheckvalve.AirtightCheckValveBlock;
import net.ty.createcraftedbeginning.content.airtights.airtightpipe.AirtightPipeConnections;
import net.ty.createcraftedbeginning.gas.network.segment.SegmentGasNetworkRuntime;
import net.ty.createcraftedbeginning.registry.CCBBlocks;
import net.ty.createcraftedbeginning.registry.gas.CCBGases;

@GameTestHolder(AppliedCraftedEnergistics.MODID)
@PrefixGameTestTemplate(false)
public final class GasNetworkTests {
    private static final BlockPos SOURCE = new BlockPos(3, 3, 3);

    private static CableBusBlockEntity cable(GameTestHelper test, BlockPos pos) {
        test.setBlock(pos, AEBlocks.CABLE_BUS.block());
        CableBusBlockEntity cable = test.getBlockEntity(pos);
        cable.addPart(AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT), null, null);
        return cable;
    }

    private static GasStorageHandler storage(GameTestHelper test, BlockPos pos, Direction side) {
        var handler = test.getLevel().getCapability(GasCapabilities.BLOCK, test.absolutePos(pos), side);
        test.assertTrue(handler instanceof GasStorageHandler, "No gas storage at " + pos + " on " + side);
        return (GasStorageHandler) handler;
    }

    private static void eastwardValve(GameTestHelper test, BlockPos pos) {
        test.setBlock(pos, CCBBlocks.AIRTIGHT_CHECK_VALVE_BLOCK.get().defaultBlockState()
                .setValue(BlockStateProperties.AXIS, Direction.Axis.X).setValue(AirtightCheckValveBlock.INVERTED, true));
    }

    @GameTest(template = "gas_network", timeoutTicks = 200)
    public static void wakeStockInterface(GameTestHelper test) {
        test.setBlock(SOURCE, AEBlocks.INTERFACE.block());
        test.setBlock(SOURCE.east(2), CCBBlocks.AIRTIGHT_TANK_BLOCK.get());
        test.runAtTickTime(5, () -> test.setBlock(SOURCE.east(), AirtightPipeConnections.straight(
                CCBBlocks.AIRTIGHT_PIPE_BLOCK.get().defaultBlockState(), Direction.Axis.X)));
        test.runAtTickTime(60, () -> {
            var host = (InterfaceLogicHost) test.getBlockEntity(SOURCE);
            var air = GasKey.of(CCBGases.NATURAL_AIR.get());
            host.getInterfaceLogic().getStorage().setStack(8, new GenericStack(air, 4_000));
        });
        test.runAtTickTime(175, () -> {
            long left = storage(test, SOURCE, Direction.EAST).getGasInTank(8).getAmount();
            long pipe = SegmentGasNetworkRuntime.readPipeContents(test.getLevel(), test.absolutePos(SOURCE.east()))
                    .orElseThrow().gas().getAmount();
            long received = storage(test, SOURCE.east(2), Direction.WEST).getGasInTank(0).getAmount();
            test.assertTrue(received > 0 && left + pipe + received == 4_000, "Stalled pipe or gas loss");
            test.succeed();
        });
    }

    @GameTest(template = "gas_network")
    public static void rollbackAfterChangingFilter(GameTestHelper test) {
        test.setBlock(SOURCE, AEBlocks.INTERFACE.block());
        var host = (InterfaceLogicHost) test.getBlockEntity(SOURCE);
        var air = GasKey.of(CCBGases.NATURAL_AIR.get());
        var other = GasKey.of(CCBGases.ENERGIZED_ETHEREAL_AIR.get());
        var port = storage(test, SOURCE, Direction.EAST);
        var tank = port.getPressureCompartment(0);
        var inventory = host.getInterfaceLogic().getStorage();
        inventory.setStack(0, new GenericStack(air, 1_000));
        inventory.setStack(1, new GenericStack(other, 800));
        host.getInterfaceLogic().getConfig().setStack(0, new GenericStack(other, 1_000));
        var drained = tank.drain(air.toGasStack(200), GasAction.EXECUTE);
        test.assertTrue(drained.getAmount() == 200 && tank.fill(drained, GasAction.EXECUTE) == 0,
                "The filter must apply to ordinary fills");
        test.assertTrue(tank.restoreDrainedGas(drained, GasAction.SIMULATE) == 200 && inventory.getAmount(0) == 800,
                "Recovery simulation rejected the old gas or changed the slot");
        test.assertTrue(tank.restoreDrainedGas(drained, GasAction.EXECUTE) == 200 && inventory.getAmount(0) == 1_000,
                "Partial transfer could not be rolled back");
        test.assertTrue(port.drain(other.toGasStack(800), GasAction.EXECUTE).getAmount() == 800
                && inventory.getAmount(0) == 1_000 && inventory.getAmount(1) == 0, "Drained the wrong gas");
        test.succeed();
    }

    @GameTest(template = "gas_network", timeoutTicks = 260)
    public static void p2pThroughCheckValvesToPanel(GameTestHelper test) {
        var inputPos = SOURCE.east(2);
        var outputPos = inputPos.east();
        var sink = outputPos.east(2);
        test.setBlock(SOURCE, CCBBlocks.AIRTIGHT_TANK_BLOCK.get());
        var input = cable(test, inputPos).addPart(ACEParts.GAS_P2P_TUNNEL.get(), Direction.WEST, null);
        var output = cable(test, outputPos).addPart(ACEParts.GAS_P2P_TUNNEL.get(), Direction.EAST, null);
        test.setBlock(inputPos.below(), AEBlocks.CREATIVE_ENERGY_CELL.block());
        var panels = cable(test, sink);
        panels.addPart(AEParts.INTERFACE.get(), Direction.WEST, null);
        panels.addPart(AEParts.INTERFACE.get(), Direction.EAST, null);
        eastwardValve(test, SOURCE.east());
        eastwardValve(test, outputPos.east());
        var air = GasKey.of(CCBGases.NATURAL_AIR.get());
        test.runAtTickTime(60, () -> {
            var service = P2PService.get(input.getMainNode().getGrid());
            service.updateFreq(input, service.newFrequency());
            output.importSettings(SettingsFrom.MEMORY_CARD, input.exportSettings(SettingsFrom.MEMORY_CARD), null);
            test.assertTrue(output.getInput() == input, "P2P link failed");
            var source = storage(test, inputPos, Direction.WEST);
            var target = storage(test, outputPos, Direction.EAST).getPressureCompartment(0);
            test.assertTrue(target.fill(air.toGasStack(100), GasAction.EXECUTE) == 0, "Reverse flow at output");
            source.fill(air.toGasStack(600), GasAction.EXECUTE);
            var drained = target.drain(600, GasAction.EXECUTE);
            test.assertTrue(target.supportsExactDrainRecovery() && drained.getAmount() == 600
                    && target.restoreDrainedGas(drained, GasAction.EXECUTE) == 600, "Failed P2P recovery");
            test.assertTrue(source.drain(1, GasAction.EXECUTE).isEmpty(), "Reverse flow at input");
        });
        test.runAtTickTime(100, () -> {
            var tank = storage(test, SOURCE, Direction.EAST);
            test.assertTrue(tank.fill(air.toGasStack(240_000), GasAction.EXECUTE) == 240_000, "Cannot seed tank");
        });
        test.runAtTickTime(230, () -> {
            long left = storage(test, SOURCE, Direction.EAST).getGasInTank(0).getAmount();
            long held = storage(test, inputPos, Direction.WEST).getGasInTank(0).getAmount();
            var panel = storage(test, sink, Direction.WEST);
            long delivered = 0;
            for (int i = 0; i < panel.getTanks(); i++) {
                delivered += panel.getGasInTank(i).getAmount();
            }
            test.assertTrue(delivered > 0 && left + held + delivered == 240_600, "Incorrect P2P gas balance");
            test.assertTrue(storage(test, sink, Direction.EAST).getGasInTank(0).isEmpty(), "Panel inventory leak");
            test.succeed();
        });
    }

    @GameTest(template = "gas_network", timeoutTicks = 600)
    public static void pressureImportSelectsOnlyFilteredGas(GameTestHelper test) {
        test.setBlock(SOURCE, ACEBlocks.ME_GAS_INTERFACE.get());
        GasInterfaceBlockEntity device = test.getBlockEntity(SOURCE);
        var selected = GasKey.of(CCBGases.ENERGIZED_ETHEREAL_AIR.get());
        var air = GasKey.of(CCBGases.NATURAL_AIR.get());
        for (int i = 0; i < 2; i++) {
            var stack = new GenericStack(i == 0 ? air : selected, 64_000);
            device.getConfig().setStack(i, stack);
            device.getSettings().get(i).setTargetPressureAtm(16);
            device.getSettings().get(i).setPressureExplicit(true);
            device.getLogic().getStorage().setStack(i, stack);
        }
        var busPos = SOURCE.east();
        var bus = cable(test, busPos).addPart(AEParts.IMPORT_BUS.get(), Direction.WEST, null);
        var card = new ItemStack(ACEItems.GAS_PRESSURE_CARD.get());
        card.set(ACEDataComponents.BUS_PRESSURE.get(), 8);
        bus.getUpgrades().addItems(AEItems.SPEED_CARD.stack(4));
        bus.getUpgrades().addItems(card);
        bus.getConfig().setStack(0, new GenericStack(selected, 0));
        test.setBlock(busPos.below(), AEBlocks.CREATIVE_ENERGY_CELL.block());
        test.setBlock(busPos.east(), AEBlocks.DRIVE.block());
        DriveBlockEntity drive = test.getBlockEntity(busPos.east());
        drive.getInternalInventory().setItemDirect(0, new ItemStack(ACEItems.GAS_CELL_256K.get()));
        test.runAtTickTime(550, () -> {
            var network = bus.getMainNode().getGrid().getStorageService().getInventory();
            long received = network.extract(selected, 64_000, Actionable.SIMULATE, IActionSource.empty());
            test.assertTrue(received == 32_000 && device.getGasView().getTankPressurePa(1) == 800_000,
                    "Wrong import pressure or gas quantity");
            test.assertTrue(device.getGasView().getGasInTank(0).getAmount() == 64_000, "Unselected gas drained");
            test.succeed();
        });
    }

    @GameTest(template = "gas_network", timeoutTicks = 160)
    public static void keepGasWhenNetworkHasNoStorage(GameTestHelper test) {
        test.setBlock(SOURCE, ACEBlocks.ME_GAS_INTERFACE.get());
        test.setBlock(SOURCE.north(), AEBlocks.CREATIVE_ENERGY_CELL.block());
        GasInterfaceBlockEntity device = test.getBlockEntity(SOURCE);
        test.runAtTickTime(60, () -> {
            var gas = GasKey.of(CCBGases.NATURAL_AIR.get()).toGasStack(4_000);
            test.assertTrue(device.getMainNode().isActive(), "Unpowered interface");
            test.assertTrue(device.getGasView().fill(gas, GasAction.EXECUTE) == 4_000, "Cannot supply interface");
        });
        test.runAtTickTime(120, () -> {
            test.assertTrue(device.getGasView().getGasInTank(0).getAmount() == 4_000, "ME rejection voided gas");
            test.succeed();
        });
    }
}
