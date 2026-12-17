package com.lowdragmc.mbd2.integration.ars;

import com.hollingsworth.arsnouveau.api.item.IWandable;
import com.hollingsworth.arsnouveau.common.block.tile.SourceJarTile;
import com.lowdragmc.mbd2.api.recipe.RecipeLogic;
import com.lowdragmc.mbd2.common.blockentity.MachineBlockEntity;
import com.lowdragmc.mbd2.common.machine.definition.MBDMachineDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class SourceMachine extends MachineBlockEntity implements IWandable {
    private SourceMachine(MBDMachineDefinition definition, BlockPos pos, BlockState state) {
        super(definition.blockEntityType(), pos, state, definition::createMachine);
    }

    public static BlockEntity create(MBDMachineDefinition definition, BlockPos pos, BlockState state) {
        return new SourceMachine(definition, pos, state);
    }

    public static boolean inRange(BlockPos pos, BlockPos from) {
        return from != null && pos.distSqr(from) <= 30 * 30;
    }

    private SourceJarTile jar(BlockPos from) {
        if (!inRange(worldPosition, from)) return null;
        var chunk = level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(from.getX()), SectionPos.blockToSectionCoord(from.getZ()));
        return chunk != null && chunk.getBlockEntity(from) instanceof SourceJarTile tile && !tile.isRemoved() ? tile : null;
    }

    @Override
    public void onFinishedConnectionLast(BlockPos from, LivingEntity entity, Player player) {
        if (level.isClientSide) return;
        if (jar(from) == null) {
            player.displayClientMessage(Component.translatable("mbd2.source.invalid"), true);
            return;
        }
        getMetaMachine().bindSource(from.immutable());
        player.displayClientMessage(Component.translatable("mbd2.source.bound"), true);
    }

    @Override
    public void onWanded(Player player) {
        if (level.isClientSide) return;
        getMetaMachine().bindSource(null);
        player.displayClientMessage(Component.translatable("mbd2.source.clear"), true);
    }

    public static int pull(BlockEntity holder, BlockPos from, int stored) {
        int space = RecipeLogic.SOURCE_CAPACITY - stored;
        if (space <= 0 || !(holder instanceof SourceMachine machine)) return 0;
        return transfer(machine.jar(from), space);
    }

    static int transfer(SourceJarTile jar, int space) {
        if (jar == null) return 0;
        int amount = Math.min(space, jar.getSource());
        if (amount <= 0) return 0;
        jar.removeSource(amount);
        jar.setChanged();
        return amount;
    }
}
