// Copyright (c) 2026 DaKang233.
// SPDX-License-Identifier: LGPL-3.0-only

package com.appliedcraftedenergistics.integration;

import appeng.api.behaviors.GenericInternalInventory;
import appeng.api.stacks.GenericStack;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.ty.createcraftedbeginning.gas.network.segment.SegmentGasNetworkRuntime;
import net.ty.createcraftedbeginning.gas.storage.NetworkStorageSlots;
import org.jetbrains.annotations.Nullable;

/**
 * CCB 0.2 binds pipe routes to the exact handler and compartment objects discovered on the
 * block. Keep those bindings alive and wake settled routes when AE changes the inventory.
 */
public abstract class CcbInterfaceStorage implements NetworkStorageSlots {
    protected final BlockEntity owner;
    protected final GenericInternalInventory inventory;
    private final Slot[] ports;
    private final GenericStack[] lastStacks;

    protected CcbInterfaceStorage(BlockEntity owner, GenericInternalInventory inventory) {
        this.owner = owner;
        this.inventory = inventory;
        this.ports = new Slot[inventory.size()];
        this.lastStacks = new GenericStack[ports.length];
    }

    @Override
    public final @Nullable Slot networkSlot(int index) {
        if (index < 0 || index >= ports.length) {
            return null;
        }
        if (ports[index] == null) {
            ports[index] = new Slot(owner, getPressureCompartment(index));
            lastStacks[index] = inventory.getStack(index);
        }
        return ports[index];
    }

    public final boolean isBoundTo(BlockEntity owner, GenericInternalInventory inventory) {
        return this.owner == owner && this.inventory == inventory;
    }

    public final void notifyPorts(boolean settingsChanged) {
        if (!(owner.getLevel() instanceof ServerLevel level) || owner.isRemoved()) {
            return;
        }
        // AE's listener reports the whole inventory. GenericStack is immutable, so a reference
        // comparison is sufficient to skip unchanged slots. Filters and pressure can change alone.
        for (int i = 0; i < ports.length; i++) {
            Slot port = ports[i];
            if (port == null) {
                continue;
            }
            GenericStack current = inventory.getStack(i);
            if (settingsChanged || current != lastStacks[i]) {
                lastStacks[i] = current;
                SegmentGasNetworkRuntime.portStorageChanged(level, owner.getBlockPos(),
                        port.access().getCompartmentIdentity());
            }
        }
    }
}
