package com.lowdragmc.mbd2.common.blockentity;

import com.lowdragmc.mbd2.api.blockentity.IMachineBlockEntity;
import com.lowdragmc.mbd2.api.capability.recipe.IO;
import com.lowdragmc.mbd2.common.machine.MBDMachine;
import lombok.Getter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import org.jetbrains.annotations.Nullable;

import java.util.function.Function;

public class MachineBlockEntity extends BlockEntity implements IMachineBlockEntity {
    @Getter
    private final MBDMachine metaMachine;

    public MachineBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState blockState,
                              Function<MachineBlockEntity, MBDMachine> machineFactory) {
        super(type, pos, blockState);
        this.metaMachine = machineFactory.apply(this);
    }

    public static IO ioForSide(@Nullable Direction side) {
        return side == Direction.DOWN ? IO.OUT : IO.IN;
    }

    @Override
    public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
        if (cap == ForgeCapabilities.FLUID_HANDLER && !isRemoved() && metaMachine != null) return metaMachine.fluidCapability().cast();
        if (cap == ForgeCapabilities.ITEM_HANDLER && !isRemoved() && metaMachine != null) {
            return metaMachine.itemCapability(side).cast();
        }
        return super.getCapability(cap, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        metaMachine.invalidateHandlers();
    }

    @Override
    public void reviveCaps() {
        super.reviveCaps();
        metaMachine.createHandlers();
    }

    // Forge routes both the initial chunk tag and subsequent packets through load().
    @Override
    public CompoundTag getUpdateTag() {
        var tag = new CompoundTag();
        metaMachine.save(tag);
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        metaMachine.save(tag);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        metaMachine.load(tag);
    }
}
