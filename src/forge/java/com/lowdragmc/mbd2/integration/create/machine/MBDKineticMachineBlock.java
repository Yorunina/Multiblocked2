package com.lowdragmc.mbd2.integration.create.machine;

import com.lowdragmc.mbd2.common.block.MBDMachineBlock;
import com.simibubi.create.content.kinetics.base.IRotate;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class MBDKineticMachineBlock extends MBDMachineBlock implements IRotate {
    private final Direction verticalShaft;

    public MBDKineticMachineBlock(Properties properties, CreateKineticMachineDefinition definition) {
        super(properties, definition);
        verticalShaft = definition.generatedRPM() > 0 ? Direction.UP : definition.bottomShaft ? Direction.DOWN : null;
    }

    @Override
    public Direction.Axis getRotationAxis(BlockState state) {
        return verticalShaft != null ? Direction.Axis.Y : state.getValue(FACING).getClockWise().getAxis();
    }

    @Override
    public boolean hasShaftTowards(LevelReader level, BlockPos pos, BlockState state, Direction face) {
        return verticalShaft != null ? face == verticalShaft : face.getAxis() == getRotationAxis(state);
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState previous, boolean moving) {
        if (level.getBlockEntity(pos) instanceof KineticBlockEntity kinetic) {
            kinetic.preventSpeedUpdate = previous.is(this) && getRotationAxis(previous) == getRotationAxis(state) ? 2 : 0;
        }
    }

    @Override
    public void updateIndirectNeighbourShapes(BlockState state, LevelAccessor level, BlockPos pos, int flags, int recursion) {
        if (level.isClientSide() || !(level.getBlockEntity(pos) instanceof KineticBlockEntity kinetic)
                || kinetic.preventSpeedUpdate > 0) return;
        kinetic.warnOfMovement();
        kinetic.clearKineticInformation();
        kinetic.updateSpeed = true;
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (type != getDefinition().blockEntityType()) return null;
        return (world, pos, current, entity) -> ((MBDKineticMachineBlockEntity) entity).tick();
    }
}
