// Copyright (c) 2026 DaKang233.
// SPDX-License-Identifier: LGPL-3.0-only

package com.appliedcraftedenergistics.mixin;

import appeng.api.behaviors.GenericInternalInventory;
import appeng.helpers.InterfaceLogic;
import com.appliedcraftedenergistics.integration.AeInterfaceGasCompat;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.ty.createcraftedbeginning.api.gas.handler.GasHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = InterfaceLogic.class, remap = false)
abstract class InterfaceLogicMixin implements AeInterfaceGasCompat.GasViewProvider {
    @Unique
    private AeInterfaceGasCompat.InterfaceGasHandler ace$gasView;

    @Override
    public GasHandler ace$getGasView(BlockEntity owner, GenericInternalInventory inventory) {
        if (ace$gasView == null || !ace$gasView.isBoundTo(owner, inventory)) {
            ace$gasView = new AeInterfaceGasCompat.InterfaceGasHandler(owner, inventory);
        }
        return ace$gasView;
    }

    @Inject(method = "onStorageChanged", at = @At("RETURN"))
    private void ace$onStorageChanged(CallbackInfo ci) {
        if (ace$gasView != null) {
            ace$gasView.onStorageChanged();
        }
    }

    @Inject(method = "onConfigRowChanged", at = @At("RETURN"))
    private void ace$onConfigChanged(CallbackInfo ci) {
        if (ace$gasView != null) {
            ace$gasView.notifyPorts(true);
        }
    }
}
