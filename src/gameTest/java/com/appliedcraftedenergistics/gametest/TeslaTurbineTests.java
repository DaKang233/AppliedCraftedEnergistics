// Copyright (c) 2026 DaKang233.
// SPDX-License-Identifier: LGPL-3.0-only

package com.appliedcraftedenergistics.gametest;

import java.util.ArrayList;
import java.util.List;

import appeng.api.behaviors.StackExportStrategy;
import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.GenericStack;
import appeng.api.storage.StorageCells;
import appeng.api.util.AEColor;
import appeng.blockentity.networking.CableBusBlockEntity;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.core.definitions.AEParts;
import appeng.parts.automation.IOBusPart;

import com.appliedcraftedenergistics.AppliedCraftedEnergistics;
import com.appliedcraftedenergistics.device.GasInterfaceBlockEntity;
import com.appliedcraftedenergistics.gas.GasKey;
import com.appliedcraftedenergistics.init.ACEBlocks;
import com.appliedcraftedenergistics.init.ACEDataComponents;
import com.appliedcraftedenergistics.init.ACEItems;
import com.appliedcraftedenergistics.integration.GasBusPressureStrategies;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.ty.createcraftedbeginning.api.gas.GasCapabilities;
import net.ty.createcraftedbeginning.api.gas.handler.GasStorageHandler;
import net.ty.createcraftedbeginning.api.gas.pressure.GasPressureCompartment;
import net.ty.createcraftedbeginning.content.airtights.airtightcheckvalve.AirtightCheckValveBlock;
import net.ty.createcraftedbeginning.content.airtights.teslaturbine.TeslaTurbineBlock;
import net.ty.createcraftedbeginning.content.airtights.teslaturbine.TeslaTurbineBlockEntity;
import net.ty.createcraftedbeginning.content.airtights.teslaturbine.TeslaTurbineNozzleBlock;
import net.ty.createcraftedbeginning.registry.CCBBlocks;
import net.ty.createcraftedbeginning.registry.gas.CCBGases;

@GameTestHolder(AppliedCraftedEnergistics.MODID)
@PrefixGameTestTemplate(false)
public final class TeslaTurbineTests {
    private static final BlockPos CENTER = new BlockPos(5, 5, 5);
    private static final List<BlockPos> NOZZLES = List.of(CENTER.offset(2, 1, 0), CENTER.offset(-1, 2, 0),
            CENTER.offset(1, -2, 0), CENTER.offset(-2, -1, 0));
    private static final List<Direction> FACES = List.of(Direction.EAST, Direction.UP, Direction.DOWN, Direction.WEST);

    private static TeslaTurbineBlockEntity assemble(GameTestHelper test) {
        var block = CCBBlocks.TESLA_TURBINE_BLOCK.get();
        var state = block.defaultBlockState().setValue(TeslaTurbineBlock.ROTOR, 8)
                .setValue(BlockStateProperties.AXIS, Direction.Axis.Z);
        test.setBlock(CENTER, state);
        block.tick(state, test.getLevel(), test.absolutePos(CENTER), test.getLevel().random);
        for (int i = 0; i < NOZZLES.size(); i++) {
            test.setBlock(NOZZLES.get(i), CCBBlocks.TESLA_TURBINE_NOZZLE_BLOCK.get().defaultBlockState()
                    .setValue(TeslaTurbineNozzleBlock.FACING, FACES.get(i))
                    .setValue(TeslaTurbineNozzleBlock.CLOCKWISE, true));
        }
        return test.getBlockEntity(CENTER);
    }

    private static GasPressureCompartment chamber(GameTestHelper test, int index) {
        var pos = test.absolutePos(NOZZLES.get(index));
        var handler = test.getLevel().getCapability(GasCapabilities.BLOCK, pos, FACES.get(index));
        test.assertTrue(handler instanceof GasStorageHandler, "Missing gas chamber at " + pos);
        return ((GasStorageHandler) handler).getPressureCompartment(0);
    }

    private static ItemStack pressureCard(int atm) {
        var card = new ItemStack(ACEItems.GAS_PRESSURE_CARD.get());
        card.set(ACEDataComponents.BUS_PRESSURE.get(), atm);
        return card;
    }

    private static IOBusPart placeBus(GameTestHelper test, int index, int atm, boolean powered) {
        var face = FACES.get(index);
        var pos = NOZZLES.get(index).relative(face);
        test.setBlock(pos, AEBlocks.CABLE_BUS.block());
        CableBusBlockEntity cable = test.getBlockEntity(pos);
        cable.addPart(AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT), null, null);
        var bus = cable.addPart(AEParts.EXPORT_BUS.get(), face.getOpposite(), null);
        bus.getUpgrades().addItems(AEItems.SPEED_CARD.stack(4));
        test.assertTrue(bus.getUpgrades().addItems(pressureCard(atm)).isEmpty()
                && bus.getInstalledUpgrades(AEItems.SPEED_CARD) == 4, "Missing bus upgrades");
        if (powered) {
            bus.getConfig().setStack(0, new GenericStack(fuel(), 0));
            stockNetwork(test, pos.south(), pos.relative(face));
        }
        return bus;
    }

    private static GasKey fuel() {
        return GasKey.of(CCBGases.ENERGIZED_ETHEREAL_AIR.get());
    }

    private static void stockNetwork(GameTestHelper test, BlockPos powerPos, BlockPos drivePos) {
        test.setBlock(powerPos, AEBlocks.CREATIVE_ENERGY_CELL.block());
        test.setBlock(drivePos, AEBlocks.DRIVE.block());
        DriveBlockEntity drive = test.getBlockEntity(drivePos);
        var cell = new ItemStack(ACEItems.GAS_CELL_256K.get());
        var storage = StorageCells.getCellInventory(cell, null);
        long amount = 1_000_000;
        test.assertTrue(storage.insert(fuel(), amount, Actionable.MODULATE, IActionSource.empty()) == amount,
                "Could not seed the gas cell");
        storage.persist();
        drive.getInternalInventory().setItemDirect(0, cell);
    }

    @GameTest(template = "gas_network", timeoutTicks = 180)
    public static void nozzlePressureAndContinuousSupply(GameTestHelper test) {
        var turbine = assemble(test);
        var strategies = new ArrayList<StackExportStrategy>();
        for (int i = 0; i < 4; i++) {
            var bus = placeBus(test, i, 8, false);
            var strategy = GasBusPressureStrategies.createExportStrategy(test.getLevel(),
                    test.absolutePos(NOZZLES.get(i)), FACES.get(i));
            strategies.add(strategy);
            var tank = chamber(test, i);
            for (int atm : new int[] {8, 16}) {
                bus.getUpgrades().setItemDirect(4, pressureCard(atm));
                long before = tank.getStoredAmount();
                test.assertTrue(strategy.push(fuel(), 16_000, Actionable.SIMULATE) == 8_000
                        && tank.getStoredAmount() == before, "Simulation changed the chamber or ignored its limit");
                test.assertTrue(strategy.push(fuel(), 16_000, Actionable.MODULATE) == 8_000
                        && tank.getPressurePa() == atm * 100_000L
                        && strategy.push(fuel(), 1, Actionable.MODULATE) == 0, "Incorrect pressure cap at " + atm);
            }
        }
        // Control case. Refill every tick through ACE's push API, independently of AE2 scheduling.
        for (int tick = 1; tick < 140; tick++) {
            test.runAtTickTime(tick, () -> strategies.forEach(s -> s.push(fuel(), 16_000, Actionable.MODULATE)));
        }
        test.runAtTickTime(140, () -> {
            checkOutput(test, turbine, "continuous", 4, 16, 16);
            test.succeed();
        });
    }

    @GameTest(template = "gas_network", timeoutTicks = 800)
    public static void singleExportBusPressureChange(GameTestHelper test) {
        var turbine = assemble(test);
        var bus = placeBus(test, 0, 8, true);
        test.runAtTickTime(550, () -> {
            checkOutput(test, turbine, "export", 1, 8, 4);
            bus.getUpgrades().setItemDirect(4, pressureCard(16));
        });
        test.runAtTickTime(750, () -> {
            checkOutput(test, turbine, "export", 1, 16, 4);
            test.succeed();
        });
    }

    @GameTest(template = "gas_network", timeoutTicks = 600)
    public static void fourExportBuses(GameTestHelper test) {
        var turbine = assemble(test);
        for (int i = 0; i < 4; i++) {
            placeBus(test, i, 16, true);
        }
        // AE2 shortens the interval after each successful export. Allow it to reach steady state.
        test.runAtTickTime(550, () -> {
            checkOutput(test, turbine, "export", 4, 16, 15);
            test.succeed();
        });
    }

    @GameTest(template = "gas_network", timeoutTicks = 600)
    public static void singleInterfaceThroughCheckValve(GameTestHelper test) {
        runInterfaces(test, 1);
    }

    @GameTest(template = "gas_network", timeoutTicks = 600)
    public static void fourInterfacesThroughCheckValves(GameTestHelper test) {
        runInterfaces(test, 4);
    }

    private static void runInterfaces(GameTestHelper test, int count) {
        var turbine = assemble(test);
        int slot = count == 1 ? 8 : 0;
        for (int i = 0; i < count; i++) {
            var face = FACES.get(i);
            var nozzle = NOZZLES.get(i);
            var valve = CCBBlocks.AIRTIGHT_CHECK_VALVE_BLOCK.get().defaultBlockState()
                    .setValue(BlockStateProperties.AXIS, face.getAxis())
                    .setValue(AirtightCheckValveBlock.INVERTED, face.getAxisDirection() == Direction.AxisDirection.NEGATIVE);
            test.assertTrue(AirtightCheckValveBlock.getOutputDirection(valve) == face.getOpposite(), "Reversed valve");
            test.setBlock(nozzle.relative(face), valve);
            var pos = nozzle.relative(face, 2);
            test.setBlock(pos, ACEBlocks.ME_GAS_INTERFACE.get());
            GasInterfaceBlockEntity device = test.getBlockEntity(pos);
            stockNetwork(test, pos.south(), pos.north());
            // The network must wake when the ME interface restocks after an idle period.
            test.runAtTickTime(60, () -> {
                device.getSettings().get(slot).setTargetPressureAtm(16);
                device.getSettings().get(slot).setPressureExplicit(true);
                device.getConfig().setStack(slot, new GenericStack(fuel(), 64_000));
            });
        }
        test.runAtTickTime(550, () -> {
            checkOutput(test, turbine, "check valve", count, 16, count == 1 ? 4 : 15);
            test.succeed();
        });
    }

    private static void checkOutput(GameTestHelper test, TeslaTurbineBlockEntity turbine,
            String source, int count, int atm, int expectedLevel) {
        // Read the same ten-sample averages that CCB syncs to the goggles.
        var core = turbine.getUpdateTag(test.getLevel().registryAccess()).getCompound("Core");
        var levels = core.getCompound("LevelCalculator");
        float flow = core.getCompound("FlowMeter").getFloat("NetFlow");
        float pressureLevel = levels.getFloat("TypeLevel");
        float speed = turbine.getGeneratedSpeed();
        AppliedCraftedEnergistics.LOGGER.info("Turbine {} x{} at {} atm, {} GU/t, pressure level {}, {} RPM",
                source, count, atm, flow, pressureLevel, speed);
        test.assertTrue(levels.getFloat("GasLimit") == 16, "Unexpected gas type or gas limit");
        test.assertTrue(pressureLevel >= (atm == 8 ? 9 : 15) && pressureLevel <= (atm == 8 ? 9.6f : 16),
                "Incorrect pressure level " + pressureLevel);
        test.assertTrue(flow >= expectedLevel * 64 && flow <= count * 256, "Unexpected flow " + flow);
        test.assertTrue(speed == expectedLevel * TeslaTurbineBlock.BASE_ROTATION_SPEED && turbine.getSpeed() == speed,
                "Unexpected generated speed " + speed);
        for (int i = 0; i < count; i++) {
            long pressure = chamber(test, i).getPressurePa();
            test.assertTrue(pressure >= (atm - 2) * 100_000L && pressure <= atm * 100_000L,
                    "Nozzle " + i + " at " + pressure + " Pa");
        }
    }
}
