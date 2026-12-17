package com.lowdragmc.mbd2.common.trait.item;

import com.lowdragmc.lowdraglib2.misc.ItemStackTransfer;
import com.lowdragmc.mbd2.api.capability.recipe.IO;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.NotNull;

public record ItemHandlerWrapper(ItemStackTransfer storage, IO io, boolean allowSameItems) implements IItemHandler {

    private boolean canCapInput() {
        return io == IO.IN || io == IO.BOTH;
    }

    private boolean canCapOutput() {
        return io == IO.OUT || io == IO.BOTH;
    }

    @Override
    public int getSlots() {
        return storage.getSlots();
    }

    @Override
    public @NotNull ItemStack getStackInSlot(int slot) {
        return storage.getStackInSlot(slot);
    }

    @Override
    public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
        if (canCapInput()) {
            if (allowSameItems) {
                if (storage.getStackInSlot(slot).isEmpty()) {
                    for (int i = 0; i < storage.getSlots(); i++) {
                        if (i != slot && ItemStack.isSameItemSameTags(storage.getStackInSlot(i), stack)) {
                            return stack;
                        }
                    }
                }
            }
            return storage.insertItem(slot, stack, simulate);
        }
        return stack;
    }

    @Override
    public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
        if (canCapOutput()) {
            return storage.extractItem(slot, amount, simulate);
        }
        return ItemStack.EMPTY;
    }

    @Override
    public int getSlotLimit(int slot) {
        return storage.getSlotLimit(slot);
    }

    @Override
    public boolean isItemValid(int slot, @NotNull ItemStack stack) {
        return canCapInput() && storage.isItemValid(slot, stack);
    }

}