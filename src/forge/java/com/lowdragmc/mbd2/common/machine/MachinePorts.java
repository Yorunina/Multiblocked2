package com.lowdragmc.mbd2.common.machine;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.EnumMap;

final class MachinePorts {
    static final int AUTO = 6;
    private final MBDMachine machine;
    private final int inputs;
    private final byte[] masks;
    private final EnumMap<Direction, LazyOptional<IItemHandler>> handlers = new EnumMap<>(Direction.class);

    MachinePorts(MBDMachine machine) {
        this.machine = machine;
        inputs = machine.input.getSlots();
        masks = new byte[inputs + machine.output.getSlots()];
        defaults();
    }

    private void defaults() {
        Arrays.fill(masks, 0, inputs, (byte) 0b111110);
        Arrays.fill(masks, inputs, masks.length, (byte) 1);
    }

    void createHandlers() {
        for (var side : Direction.values()) handlers.put(side, LazyOptional.of(() -> new Face(side)));
    }

    LazyOptional<IItemHandler> handler(Direction side) { return handlers.get(side); }
    void invalidate() { handlers.values().forEach(LazyOptional::invalidate); }
    void toggle(int slot, int bit) { masks[slot] ^= (byte) (1 << bit); }
    boolean enabled(int slot, int bit) { return (masks[slot] & (1 << bit)) != 0; }

    void save(CompoundTag tag) { tag.putByteArray("itemSides", masks.clone()); }

    void load(CompoundTag tag) {
        byte[] saved = tag.getByteArray("itemSides");
        if (saved.length == masks.length) System.arraycopy(saved, 0, masks, 0, saved.length);
        else defaults();
    }

    private int face(Direction side) {
        if (side == Direction.DOWN) return 0;
        if (side == Direction.UP) return 1;
        var front = machine.getMachineHolder().getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
        if (side == front) return 2;
        if (side == front.getOpposite()) return 3;
        return side == front.getClockWise() ? 4 : 5;
    }

    private final class Face implements IItemHandler {
        private final Direction side;
        Face(Direction side) { this.side = side; }
        public int getSlots() { return masks.length; }
        public int getSlotLimit(int slot) {
            return slot < inputs ? machine.input.getSlotLimit(slot) : machine.output.getSlotLimit(slot - inputs);
        }
        public @NotNull ItemStack getStackInSlot(int slot) {
            if (!enabled(slot, face(side))) return ItemStack.EMPTY;
            return slot < inputs ? machine.input.getStackInSlot(slot) : machine.output.getStackInSlot(slot - inputs);
        }
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return slot < inputs && enabled(slot, face(side)) && machine.input.isItemValid(slot, stack);
        }
        public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
            return isItemValid(slot, stack) ? machine.input.insertItem(slot, stack, simulate) : stack;
        }
        public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
            return slot >= inputs && enabled(slot, face(side)) ? machine.output.extractItem(slot - inputs, amount, simulate) : ItemStack.EMPTY;
        }
    }

    void transfer() {
        var holder = machine.getMachineHolder();
        var level = holder.getLevel();
        if (level.getGameTime() % 5 != 0) return;
        for (int slot = 0; slot < masks.length; slot++) {
            if (!enabled(slot, AUTO)) continue;
            for (var side : Direction.values()) {
                if (!enabled(slot, face(side))) continue;
                var pos = holder.getBlockPos().relative(side);
                if (!level.hasChunkAt(pos)) continue;
                var other = level.getBlockEntity(pos);
                if (other == null) continue;
                var remote = other.getCapability(ForgeCapabilities.ITEM_HANDLER, side.getOpposite()).resolve().orElse(null);
                if (remote == null) continue;
                if (slot < inputs) pull(remote, slot);
                else push(remote, slot - inputs);
            }
        }
    }

    private void push(IItemHandler remote, int slot) {
        var stack = machine.output.extractItem(slot, 64, true);
        if (stack.isEmpty()) return;
        int amount = stack.getCount() - ItemHandlerHelper.insertItem(remote, stack, true).getCount();
        if (amount <= 0) return;
        var rest = ItemHandlerHelper.insertItem(remote, machine.output.extractItem(slot, amount, false), false);
        if (!rest.isEmpty()) dropRemainder(machine.output.insertItem(slot, rest, false));
    }

    private void dropRemainder(ItemStack rest) {
        if (rest.isEmpty()) return;
        var holder = machine.getMachineHolder();
        var pos = holder.getBlockPos();
        Containers.dropItemStack(holder.getLevel(), pos.getX(), pos.getY(), pos.getZ(), rest);
    }

    private void pull(IItemHandler remote, int slot) {
        for (int i = 0; i < remote.getSlots(); i++) {
            var stack = remote.extractItem(i, 64, true);
            if (stack.isEmpty() || !machine.input.isItemValid(slot, stack)) continue;
            int amount = stack.getCount() - machine.input.insertItem(slot, stack, true).getCount();
            if (amount <= 0) continue;
            var rest = machine.input.insertItem(slot, remote.extractItem(i, amount, false), false);
            dropRemainder(rest);
            break;
        }
    }
}
