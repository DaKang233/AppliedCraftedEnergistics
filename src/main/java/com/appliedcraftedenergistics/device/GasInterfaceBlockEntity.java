// Copyright (c) 2026 DaKang233.
// SPDX-License-Identifier: LGPL-3.0-only

package com.appliedcraftedenergistics.device;

import java.util.EnumSet;
import java.util.List;

import appeng.api.networking.GridFlags;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.storage.ISubMenuHost;
import appeng.api.upgrades.IUpgradeInventory;
import appeng.api.upgrades.IUpgradeableObject;
import appeng.blockentity.grid.AENetworkedBlockEntity;
import appeng.helpers.IConfigInvHost;
import appeng.menu.ISubMenu;
import appeng.menu.MenuOpener;
import appeng.util.ConfigInventory;
import appeng.util.SettingsFrom;

import com.appliedcraftedenergistics.Config;
import com.appliedcraftedenergistics.device.gasinterface.GasInterfaceLogic;
import com.appliedcraftedenergistics.device.gasinterface.GasInterfaceSettings;
import com.appliedcraftedenergistics.device.gasinterface.GasInterfaceStorageView;
import com.appliedcraftedenergistics.device.gasinterface.GasSafetyValve;
import com.appliedcraftedenergistics.init.ACEBlockEntities;
import com.appliedcraftedenergistics.init.ACEBlocks;
import com.appliedcraftedenergistics.init.ACEMenus;
import com.appliedcraftedenergistics.init.ACEDataComponents;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * The gas ME Interface: an AE2-interface-style machine with nine config slots (target amount + target
 * pressure + mode) and nine cache slots, plus a CCB-facing view of those cache slots as real gas
 * vessels.
 *
 * <p>Stock management lives in {@link GasInterfaceLogic}; the CCB capability is
 * {@link GasInterfaceStorageView}. This class is the block entity glue: node, ticking, NBT and drops.</p>
 */
public class GasInterfaceBlockEntity extends AENetworkedBlockEntity
        implements IUpgradeableObject, IConfigInvHost, ISubMenuHost {

    /** Upgrade slots: speed cards plus the slot-control and safety-valve cards. */
    public static final int UPGRADE_SLOTS = 6;
    /** Hard cap for speed cards, mirrors AE2's own bus convention. */
    public static final int MAX_SPEED_CARDS = 4;
    /** Supply-pressure adjustment granularity used by the GUI, in kPa. */
    public static final int SUPPLY_PRESSURE_STEP_KPA = 100;

    private static final String TAG_LEGACY_MODE = "mode";
    private static final String TAG_LEGACY_SUPPLY_PRESSURE = "supplyPressureKpa";

    private final IActionSource actionSource = IActionSource.ofMachine(this);
    private final GasInterfaceLogic logic;
    private final GasInterfaceStorageView gasView;

    public GasInterfaceBlockEntity(BlockPos pos, BlockState state) {
        super(ACEBlockEntities.ME_GAS_INTERFACE.get(), pos, state);
        this.logic = new GasInterfaceLogic(ACEBlocks.ME_GAS_INTERFACE, this::onGasSettingsChanged,
                this::onGasStorageChanged, this::onUpgradesChanged);
        this.gasView = new GasInterfaceStorageView(this, logic);

        getMainNode()
                .setIdlePowerUsage(Config.COMMON.interfaceIdlePower.get())
                .setFlags(GridFlags.REQUIRE_CHANNEL)
                .setExposedOnSides(EnumSet.allOf(Direction.class));
    }

    // ---------------------------------------------------------------------------------------------
    // Public state
    // ---------------------------------------------------------------------------------------------

    public GasInterfaceLogic getLogic() {
        return logic;
    }

    /** The CCB-facing view of the nine cache slots. */
    public GasInterfaceStorageView getGasView() {
        return gasView;
    }

    public GasInterfaceSettings getSettings() {
        return logic.getSettings();
    }

    @Override
    public ConfigInventory getConfig() {
        return logic.getConfig();
    }

    /** Called whenever the upgrade inventory changes; re-applies modes stored on the control card. */
    private void onUpgradesChanged() {
        if (logic != null) {
            logic.onUpgradesChanged();
        }
        onGasSettingsChanged();
    }

    public void onGasSettingsChanged() {
        setChanged();
        if (gasView != null) {
            gasView.notifyPorts(true);
        }
    }

    private void onGasStorageChanged() {
        setChanged();
        if (gasView != null) {
            gasView.notifyPorts(false);
        }
    }

    @Override
    public IUpgradeInventory getUpgrades() {
        return logic.getUpgrades();
    }

    // ---------------------------------------------------------------------------------------------
    // Submenu host (gateway/slot settings)
    // ---------------------------------------------------------------------------------------------

    @Override
    public void returnToMainMenu(Player player, ISubMenu subMenu) {
        if (player instanceof ServerPlayer serverPlayer) {
            MenuOpener.returnTo(ACEMenus.ME_GAS_INTERFACE.get(), serverPlayer, subMenu.getLocator());
        }
    }

    @Override
    public ItemStack getMainMenuIcon() {
        return new ItemStack(ACEBlocks.ME_GAS_INTERFACE.get());
    }

    // ---------------------------------------------------------------------------------------------
    // Ticking
    // ---------------------------------------------------------------------------------------------

    public void serverTick() {
        Level level = this.level;
        if (level == null || level.isClientSide()) {
            return;
        }
        if (!getMainNode().isActive()) {
            return;
        }
        IGrid grid = getMainNode().getGrid();
        if (grid == null) {
            return;
        }
        logic.tick(grid, actionSource);
        GasSafetyValve.tick(this, level, getBlockPos());
    }

    // ---------------------------------------------------------------------------------------------
    // Persistence / drops
    // ---------------------------------------------------------------------------------------------

    @Override
    public void exportSettings(SettingsFrom mode, DataComponentMap.Builder builder, @Nullable Player player) {
        super.exportSettings(mode, builder, player);
        if (mode == SettingsFrom.MEMORY_CARD) {
            var slots = new CompoundTag();
            getSettings().write(slots);
            builder.set(ACEDataComponents.GAS_INTERFACE_SETTINGS.get(), slots);
        }
    }

    @Override
    public void importSettings(SettingsFrom mode, DataComponentMap input, @Nullable Player player) {
        super.importSettings(mode, input, player);
        if (mode == SettingsFrom.MEMORY_CARD) {
            var slots = input.get(ACEDataComponents.GAS_INTERFACE_SETTINGS.get());
            if (slots != null) {
                // Upgrade installation can restore modes from the card previously in the player's inventory.
                getSettings().read(slots);
                logic.saveModesToCard();
                onGasSettingsChanged();
            }
        }
    }

    @Override
    public void saveAdditional(CompoundTag data, HolderLookup.Provider registries) {
        super.saveAdditional(data, registries);
        logic.save(data, registries);
    }

    @Override
    public void loadTag(CompoundTag data, HolderLookup.Provider registries) {
        super.loadTag(data, registries);
        logic.load(data, registries);
        // A saved slot-control card carries the per-slot modes; re-apply them after loading.
        logic.onUpgradesChanged();
        // Legacy settings are intentionally not migrated: 0.2.0 replaces the single mode/supply
        // pressure pair with per-slot settings, whose defaults are the safe behaviour.
        data.remove(TAG_LEGACY_MODE);
        data.remove(TAG_LEGACY_SUPPLY_PRESSURE);
    }

    @Override
    public void addAdditionalDrops(Level level, BlockPos pos, List<ItemStack> drops) {
        super.addAdditionalDrops(level, pos, drops);
        for (int i = 0; i < logic.getUpgrades().size(); i++) {
            ItemStack stack = logic.getUpgrades().getStackInSlot(i);
            if (!stack.isEmpty()) {
                drops.add(stack.copy());
            }
        }
    }

    @Override
    public void clearContent() {
        super.clearContent();
        logic.getConfig().clear();
        logic.getStorage().clear();
        logic.getUpgrades().clear();
    }
}
