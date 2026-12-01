// Copyright (c) 2026 DaKang233.
// SPDX-License-Identifier: LGPL-3.0-only

package com.appliedcraftedenergistics.mixin;

import java.util.function.Predicate;

import appeng.api.components.ExportedUpgrades;
import appeng.api.inventories.InternalInventory;
import appeng.api.upgrades.IUpgradeableObject;
import appeng.items.tools.MemoryCardItem;
import appeng.parts.automation.IOBusPart;
import com.appliedcraftedenergistics.device.GasInterfaceBlockEntity;
import com.appliedcraftedenergistics.init.ACECards;
import com.appliedcraftedenergistics.init.ACEDataComponents;
import com.appliedcraftedenergistics.init.ACEItems;
import com.appliedcraftedenergistics.item.GasPressureCardItem;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MemoryCardItem.class, remap = false)
abstract class MemoryCardItemMixin {
    @Redirect(method = "restoreUpgrades", at = @At(value = "INVOKE",
            target = "Lit/unimi/dsi/fastutil/objects/Reference2IntOpenHashMap;getOrDefault(Ljava/lang/Object;I)I"))
    private static int ace$countDesiredUpgrades(Reference2IntOpenHashMap<?> counts, Object key, int fallback,
            Player player, ExportedUpgrades desired, IUpgradeableObject target) {
        // AE2 19.2.20 looks up an ItemStack in a map keyed by Item.
        if (key instanceof ItemStack stack
                && (target instanceof GasInterfaceBlockEntity || stack.is(ACEItems.GAS_PRESSURE_CARD))) {
            return counts.getOrDefault(stack.getItem(), fallback);
        }
        return counts.getOrDefault(key, fallback);
    }

    @Redirect(method = "restoreUpgrades", at = @At(value = "INVOKE",
            target = "Lappeng/api/inventories/InternalInventory;removeItems(ILnet/minecraft/world/item/ItemStack;Ljava/util/function/Predicate;)Lnet/minecraft/world/item/ItemStack;"))
    private static ItemStack ace$findConfiguredCard(InternalInventory source, int amount, ItemStack filter,
            Predicate<ItemStack> destination) {
        if (filter.is(ACEItems.GAS_PRESSURE_CARD) || filter.is(ACECards.SLOT_CONTROL_CARD)) {
            // These single-install cards can already carry different settings on the player's copy.
            return source.removeItems(amount, ItemStack.EMPTY, stack -> stack.is(filter.getItem())
                    && (destination == null || destination.test(stack)));
        }
        return source.removeItems(amount, filter, destination);
    }

    @Inject(method = "restoreUpgrades", at = @At("RETURN"))
    private static void ace$restoreBusPressure(Player player, ExportedUpgrades desired, IUpgradeableObject target,
            CallbackInfo callback) {
        if (!(target instanceof IOBusPart)) {
            return;
        }

        for (var card : desired.upgrades()) {
            if (!card.is(ACEItems.GAS_PRESSURE_CARD)) {
                continue;
            }
            var upgrades = target.getUpgrades();
            for (int slot = 0; slot < upgrades.size(); slot++) {
                var installed = upgrades.getStackInSlot(slot);
                if (installed.is(ACEItems.GAS_PRESSURE_CARD)
                        && GasPressureCardItem.getAtm(installed) != GasPressureCardItem.getAtm(card)) {
                    var configured = installed.copy();
                    configured.set(ACEDataComponents.BUS_PRESSURE.get(), GasPressureCardItem.getAtm(card));
                    upgrades.setItemDirect(slot, configured);
                    return;
                }
            }
            return;
        }
    }
}
