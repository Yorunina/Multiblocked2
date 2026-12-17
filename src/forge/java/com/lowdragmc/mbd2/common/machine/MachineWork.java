package com.lowdragmc.mbd2.common.machine;

import com.lowdragmc.mbd2.api.recipe.MBDRecipe;
import com.lowdragmc.mbd2.common.machine.definition.MBDMachineDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public final class MachineWork {
    private final MBDMachine machine;
    private final MBDMachineDefinition definition;
    private final MBDRecipe recipe;
    private final ItemStack[] inputs, outputs;
    private final CompoundTag data;
    private final FluidStack fluid;
    private int power;
    private boolean skipOutput;
    private boolean aborted;
    private final int remainingTime;

    MachineWork(MBDMachine machine, MBDRecipe recipe, int progress) {
        this.machine = machine;
        this.recipe = recipe;
        this.definition = machine.getDefinition();
        inputs = copy(machine.input);
        outputs = copy(machine.output);
        data = machine.data.copy();
        fluid = machine.tank == null ? FluidStack.EMPTY : machine.tank.getFluid().copy();
        power = machine.getPowerLevel();
        remainingTime = recipe.duration() - progress;
    }

    private static ItemStack[] copy(IItemHandler handler) {
        var stacks = new ItemStack[handler.getSlots()];
        for (int i = 0; i < stacks.length; i++) stacks[i] = handler.getStackInSlot(i).copy();
        return stacks;
    }

    public MachineWork getMachine() { return this; }
    public MachineWork getBlock() { return this; }
    public MachineWork getTile() { return this; }
    public ServerLevel getLevel() { return (ServerLevel) machine.getMachineHolder().getLevel(); }
    public BlockPos getPos() { return machine.getMachineHolder().getBlockPos(); }
    public BlockState getBlockState() { return machine.getMachineHolder().getBlockState(); }
    @Nullable public ServerPlayer getOwner() { return machine.getOwner(); }
    public String getRecipeId() { return recipe.id().toString(); }
    public int getRemainingTime() { return remainingTime; }
    public CompoundTag getData() { return data; }
    public void setPowerLevel(int level) { power = Math.min(15, Math.max(0, level)); }
    public boolean success() { return true; }
    public boolean error() { return false; }
    public boolean error(Object message) { return false; }
    public boolean abortBatch() { aborted = true; return true; }
    public boolean miss() { skipOutput = true; return true; }

    public ItemStack getItemStored(String name) {
        int index = definition.inputs().indexOf(name);
        return index >= 0 ? inputs[index] : outputs[outputIndex(name)];
    }

    private int outputIndex(String name) {
        int index = definition.outputs().indexOf(name);
        if (index < 0) throw new IllegalArgumentException("Unknown slot " + name);
        return index;
    }

    public void setItemStored(String name, ItemStack stack) {
        int index = definition.inputs().indexOf(name);
        if (index >= 0) inputs[index] = stack.copy();
        else outputs[outputIndex(name)] = stack.copy();
    }

    public String getFluidId() { return net.minecraftforge.registries.ForgeRegistries.FLUIDS.getKey(fluid.getFluid()).toString(); }
    public int getFluidAmount() { return fluid.getAmount(); }
    public boolean removeFluidFromTank(String name, int amount, boolean simulate) {
        if (amount <= 0 || fluid.getAmount() < amount) return false;
        if (!simulate) fluid.shrink(amount);
        return true;
    }

    boolean advance() {
        if (recipe.scripted() && remainingTime == recipe.duration() && !WorkHooks.run(recipe.id(), "start", this)) return false;
        // Tick callbacks see only surplus; the current batch remains in the live inventory until settlement.
        for (var port : recipe.inputs()) {
            var stack = inputs[port.slot()];
            if (!port.matches(stack)) return false;
            if (port.consume()) stack.shrink(port.count());
        }
        if (recipe.scripted() && !WorkHooks.run(recipe.id(), "tick", this)) return false;
        if (!aborted && remainingTime == 1) {
            if (recipe.scripted() && !WorkHooks.run(recipe.id(), "finish", this)) return false;
            if (!skipOutput) for (var port : recipe.outputs()) {
                var existing = outputs[port.slot()];
                var result = port.stack();
                if (!existing.isEmpty() && !ItemStack.isSameItemSameTags(existing, result)) return false;
                result.grow(existing.getCount());
                outputs[port.slot()] = result;
            }
        } else if (!aborted) {
            for (var port : recipe.inputs()) {
                if (!port.consume()) continue;
                var reserved = machine.input.getStackInSlot(port.slot());
                var extra = inputs[port.slot()];
                if (!extra.isEmpty() && !ItemStack.isSameItemSameTags(extra, reserved)) return false;
                inputs[port.slot()] = reserved.copyWithCount(port.count() + extra.getCount());
            }
        }
        for (var group : List.of(inputs, outputs)) {
            for (var stack : group) if (!stack.isEmpty() && stack.getCount() > Math.min(64, stack.getMaxStackSize())) return false;
        }
        for (int i = 0; i < inputs.length; i++) machine.input.setStackInSlot(i, inputs[i].isEmpty() ? ItemStack.EMPTY : inputs[i].copy(), false);
        for (int i = 0; i < outputs.length; i++) machine.output.setStackInSlot(i, outputs[i].isEmpty() ? ItemStack.EMPTY : outputs[i].copy(), false);
        machine.data = data.copy();
        if (machine.tank != null && machine.tank.getFluidAmount() != fluid.getAmount()) machine.tank.setFluid(fluid.copy());
        machine.setPowerLevel(power);
        if (aborted) machine.getRecipeLogic().endBatch();
        return true;
    }
}
