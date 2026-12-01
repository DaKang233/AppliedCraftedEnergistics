// Copyright (c) 2026 DaKang233.
// SPDX-License-Identifier: LGPL-3.0-only

package com.appliedcraftedenergistics.mixin;

import java.util.List;

import appeng.api.upgrades.Upgrades;
import appeng.client.gui.implementations.CellWorkbenchScreen;
import appeng.client.gui.implementations.UpgradeableScreen;
import appeng.client.gui.style.ScreenStyle;
import appeng.menu.implementations.CellWorkbenchMenu;
import com.appliedcraftedenergistics.cell.GasStorageCellItem;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = CellWorkbenchScreen.class, remap = false)
abstract class CellWorkbenchScreenMixin extends UpgradeableScreen<CellWorkbenchMenu> {
    protected CellWorkbenchScreenMixin(CellWorkbenchMenu menu, Inventory inventory, Component title, ScreenStyle style) {
        super(menu, inventory, title, style);
    }

    @Inject(method = "getTooltipFromContainerItem", at = @At("HEAD"), cancellable = true)
    private void ace$showCompatibleUpgrades(ItemStack stack, CallbackInfoReturnable<List<Component>> callback) {
        var cell = getMenu().getWorkbenchItem();
        if (cell.getItem() instanceof GasStorageCellItem && Upgrades.getMaxInstallable(stack.getItem(), cell.getItem()) > 0) {
            // AE2 normally checks the partition filter, which only accepts gas and rejects upgrade items.
            callback.setReturnValue(super.getTooltipFromContainerItem(stack));
        }
    }
}
