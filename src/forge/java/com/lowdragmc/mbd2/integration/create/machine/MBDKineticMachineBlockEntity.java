package com.lowdragmc.mbd2.integration.create.machine;

import com.lowdragmc.mbd2.api.blockentity.IMachineBlockEntity;
import com.lowdragmc.mbd2.common.machine.MBDMachine;
import com.simibubi.create.content.kinetics.base.GeneratingKineticBlockEntity;
import lombok.Getter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import org.jetbrains.annotations.Nullable;

public class MBDKineticMachineBlockEntity extends GeneratingKineticBlockEntity implements IMachineBlockEntity {
    @Getter private final MBDMachine metaMachine;
    private final int generatedRPM;
    private int torque;

    public MBDKineticMachineBlockEntity(CreateKineticMachineDefinition definition, BlockPos pos, BlockState state) {
        super(definition.blockEntityType(), pos, state);
        generatedRPM = definition.generatedRPM();
        metaMachine = definition.createMachine(this);
    }

    public float availableSpeed() {
        return hasNetwork() && hasSource() ? getSpeed() : 0;
    }

    @Override
    public void tick() {
        super.tick();
        if (level.isClientSide || isRemoved()) return;
        int next = metaMachine.serverTick(availableSpeed());
        if (generatedRPM != 0 && !isRemoved()) setTorque(next);
    }

    void setTorque(int next) {
        if (torque == next && (next == 0 || hasNetwork())) return;
        torque = next;
        setChanged();
        updateGeneratedRotation();
    }

    @Override
    public float getGeneratedSpeed() {
        return torque > 0 ? generatedRPM : 0;
    }

    @Override
    public float calculateAddedStressCapacity() {
        lastCapacityProvided = torque;
        return torque;
    }

    @Override
    protected void write(CompoundTag tag, boolean clientPacket) {
        super.write(tag, clientPacket);
        if (torque > 0) tag.putInt("torque", torque);
        metaMachine.save(tag);
    }

    @Override
    protected void read(CompoundTag tag, boolean clientPacket) {
        torque = generatedRPM > 0 ? tag.getInt("torque") : 0;
        super.read(tag, clientPacket);
        metaMachine.load(tag);
    }

    @Override
    public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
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
}
