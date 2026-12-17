package com.lowdragmc.mbd2.common.block;

import com.lowdragmc.lowdraglib2.gui.factory.BlockUIMenuType;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.mbd2.api.block.RotationState;
import com.lowdragmc.mbd2.api.blockentity.IMachineBlockEntity;
import com.lowdragmc.mbd2.common.machine.definition.MBDMachineDefinition;
import lombok.Getter;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;

@Getter
public class MBDMachineBlock extends Block implements EntityBlock, BlockUIMenuType.BlockUI {
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    protected static final DirectionProperty FACING = RotationState.NON_Y_AXIS.property.orElseThrow();
    private final MBDMachineDefinition definition;

    public MBDMachineBlock(Properties properties, MBDMachineDefinition definition) {
        super(properties);
        this.definition = definition;
        registerDefaultState(defaultBlockState().setValue(FACING, RotationState.NON_Y_AXIS.defaultDirection).setValue(LIT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != definition.blockEntityType()) return null;
        return (world, pos, current, entity) -> {
            if (entity instanceof IMachineBlockEntity holder) holder.getMetaMachine().serverTick(0);
        };
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.LivingEntity placer,
                            net.minecraft.world.item.ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (placer instanceof ServerPlayer owner && level.getBlockEntity(pos) instanceof IMachineBlockEntity holder) {
            holder.getMetaMachine().setOwner(owner.getUUID());
        }
    }

    @Override public boolean isSignalSource(BlockState state) { return definition != null && definition.signal(); }

    @Override
    public int getSignal(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos, net.minecraft.core.Direction side) {
        return definition.signal() && level.getBlockEntity(pos) instanceof IMachineBlockEntity holder
                ? holder.getMetaMachine().getPowerLevel() : 0;
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (definition.source() && net.minecraft.resources.ResourceLocation.parse("ars_nouveau:dominion_wand")
                .equals(net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(player.getItemInHand(hand).getItem()))) {
            return InteractionResult.PASS;
        }
        if (definition.noMenu() || level.isClientSide) return InteractionResult.SUCCESS;
        if (player instanceof ServerPlayer serverPlayer && level.getBlockEntity(pos) instanceof IMachineBlockEntity
                && BlockUIMenuType.openUI(serverPlayer, pos)) return InteractionResult.CONSUME;
        return InteractionResult.PASS;
    }

    @Override
    public MenuProvider getMenuProvider(BlockState state, Level level, BlockPos pos) {
        if (definition.noMenu() || !level.isClientSide || !(level.getBlockEntity(pos) instanceof IMachineBlockEntity)) return null;
        return new SimpleMenuProvider((id, inventory, player) -> player.level() == level
                ? createUIHolder(player, pos, state).createMenu(id, inventory, player) : null, getName());
    }

    @Override
    public BlockUIMenuType.BlockUIHolder createUIHolder(Player player, BlockPos pos, BlockState state) {
        var original = player.level().getBlockEntity(pos);
        return new BlockUIMenuType.BlockUIHolder(this, player, pos, state) {
            @Override
            public boolean isStillValid(Player viewer) {
                return original != null && viewer.level() == original.getLevel() && Container.stillValidBlockEntity(original, viewer);
            }
        };
    }

    @Override
    public ModularUI createUI(BlockUIMenuType.BlockUIHolder holder) {
        if (holder.player.level().getBlockEntity(holder.pos) instanceof IMachineBlockEntity entity) {
            return entity.getMetaMachine().createUI(holder);
        }
        return ModularUI.of(UI.empty(), holder.player);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!state.is(next.getBlock()) && !level.isClientSide && level.getBlockEntity(pos) instanceof IMachineBlockEntity holder) {
            holder.getMetaMachine().onMachineRemoved();
        }
        super.onRemove(state, level, pos, next, moving);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return getDefinition().blockEntityType().create(pos, state);
    }
}
